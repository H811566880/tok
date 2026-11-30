package io.github.meiyongai.toki.diagnostics;

import io.github.meiyongai.toki.hook.HostDexIndex;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.iface.value.IntEncodedValue;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;

/** Runner-only evidence collection. Names are discovery hints, never hook contracts. */
public final class VideoLabelAreaDiagnostics {
    private static final List<String> SEEDS = List.of(
        "VideoInfoGenreTagContainerAssem", "FcpHighTagAssem", "FcpMetaTagAssem",
        "FcpBottomTagContainerAssem", "VideoFeedMultiTagAssem", "UpvoteVideoAssemNew");
    private static final int MAX_TYPES = 224, MAX_SUPPORT = 256, MAX_METHODS = 1600;
    private final Map<String,String> parents = new HashMap<>();
    private final TreeMap<String,String> roots = new TreeMap<>(), selected = new TreeMap<>();
    private final TreeMap<String,Integer> support = new TreeMap<>();
    private final TreeSet<String> resourceIds = new TreeSet<>();
    private final TreeSet<String> criticalResourceIds = new TreeSet<>();
    private final TreeMap<String,Set<String>> resourceFields = new TreeMap<>();
    private final Map<String,List<String>> getters = new HashMap<>();
    private PrintWriter out;
    private int lines, methods, omitted, candidates, bytes;
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final int MAX_LINES = 22000, MAX_LINE = 1800;
    private void emit(JSONObject value) {
        String encoded = value.toString();
        int size = encoded.getBytes(StandardCharsets.UTF_8).length + 1;
        if (lines < MAX_LINES && bytes + size <= MAX_BYTES) {
            out.println(encoded); lines++; bytes += size;
        } else omitted++;
    }
    // No Android org.json stubs: this main executes outside Robolectric.
    private static final class JSONObject extends LinkedHashMap<String,Object> {
        @Override public JSONObject put(String key, Object value) { super.put(key, value); return this; }
        @Override public String toString() { return json(this); }
    }
    private static String json(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        if (value instanceof Map<?,?> map) {
            StringJoiner j = new StringJoiner(",", "{", "}");
            map.forEach((k,v) -> j.add(json(String.valueOf(k)) + ":" + json(v)));
            return j.toString();
        }
        if (value instanceof Iterable<?> list) {
            StringJoiner j = new StringJoiner(",", "[", "]");
            list.forEach(v -> j.add(json(v))); return j.toString();
        }
        String s = String.valueOf(value);
        StringBuilder b = new StringBuilder("\"");
        for (int k=0; k<s.length(); k++) {
            char ch=s.charAt(k);
            if (ch=='"' || ch=='\\') b.append('\\').append(ch);
            else if (ch<32) b.append(String.format(Locale.ROOT,"\\u%04x",(int)ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }
    private static JSONObject row(String kind) { return new JSONObject().put("kind", kind); }
    private static String clip(String s) {
        return s.length() <= MAX_LINE ? s : s.substring(0, MAX_LINE) + "...[value truncated]";
    }
    private static boolean app(String n) {
        return n != null && (n.startsWith("Lcom/ss/") || n.startsWith("Lcom/bytedance/")
            || n.startsWith("LX/") || n.startsWith("Lkotlin/jvm/internal/"));
    }
    private static String discovery(String n) {
        for (String seed : SEEDS) if (n.endsWith("/" + seed + ";")) return "seed:" + seed;
        String s = n.toLowerCase(Locale.ROOT);
        if (s.contains("aboveanchor")) return "shared-boundary:AboveAnchor";
        if ((s.contains("/feed/") || s.contains("/cell/") || s.contains("/anchor/") || s.contains("/multi/"))
            && s.matches(".*(effect|sticker|anchor|multitag|tagcontainer).*(assem|maker|binder|view);"))
            return "name-hint:effect/sticker/anchor/feed-tag";
        return null;
    }
    private static boolean protectedOwner(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.matches(".*(videoauthor|videodesc|caption|music|aboveanchor).*;");
    }
    private void addSupport(String n, int priority) {
        if (!app(n) || selected.containsKey(n)) return;
        Integer old = support.get(n);
        if (old != null) { support.put(n, Math.min(priority, old)); return; }
        if (support.size() < MAX_SUPPORT) support.put(n, priority);
        else {
            var worst = support.entrySet().stream().max(Comparator
                .<Map.Entry<String,Integer>>comparingInt(Map.Entry::getValue)
                .thenComparing(Map.Entry::getKey)).orElseThrow();
            if (priority < worst.getValue()) { support.remove(worst.getKey()); support.put(n, priority); }
            omitted++;
        }
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("apk output-directory");
        Path apk = Path.of(args[0]), dir = Path.of(args[1]);
        if (!Files.isRegularFile(apk)) throw new FileNotFoundException(apk.toString());
        Files.createDirectories(dir);
        new VideoLabelAreaDiagnostics().run(List.of(apk.toString()), dir);
    }
    private void run(List<String> paths, Path dir) throws Exception {
        try (PrintWriter writer = new PrintWriter(Files.newBufferedWriter(dir.resolve("dex-evidence.jsonl"), StandardCharsets.UTF_8))) {
            out = writer;
            String identity = HostDexIndex.identity(paths);
            emit(row("identity").put("expectedVersion", "48.0.2").put("dexIdentity", identity));
            if (!identity.equals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a"))
                throw new IllegalStateException("Not the audited global 48.0.2 DEX collection: " + identity);
            HostDexIndex.visit(paths, c -> {
                parents.put(c.getType(), c.getSuperclass());
                for (var m : c.getMethods()) if (m.getParameterTypes().isEmpty()
                    && m.getName().matches("getContentView|getContainerView|rootView"))
                    getters.computeIfAbsent(c.getType() + ":" + m.getName(), k -> new ArrayList<>())
                        .add(m + " flags=" + m.getAccessFlags() + " body=" + (m.getImplementation() != null));

                String reason = discovery(c.getType());
                if (reason != null) {
                    candidates++;
                    if (roots.size() < MAX_TYPES) roots.put(c.getType(), reason);
                    else {
                        String last = roots.lastKey();
                        if (c.getType().compareTo(last) < 0) { roots.remove(last); roots.put(c.getType(), reason); }
                        omitted++;
                    }
                }
            });
            selected.putAll(roots);
            // Always retain the six explicit candidates and the author/description/music controls.
            for (String n : new TreeSet<>(parents.keySet())) {
                boolean seed = SEEDS.stream().anyMatch(s -> n.endsWith("/" + s + ";")) || n.endsWith("/StickerAnchorMaker;") || n.endsWith("/EffectAnchorMaker;");
                if (seed || n.endsWith("/VideoAuthorInfoRelationAssem;") || n.endsWith("/VideoDescAssem;") || n.contains("AboveAnchor") || protectedOwner(n) && n.endsWith("Assem;") && n.contains("/feed/"))
                    if (seed || n.endsWith("/VideoAuthorInfoRelationAssem;") || n.endsWith("/VideoDescAssem;") || selected.size() < MAX_TYPES + 12) selected.put(n, seed ? "explicit-seed-or-maker" : "protected-control");
            }
            for (String seed : SEEDS) {
                var found = new TreeSet<String>();
                parents.keySet().stream().filter(n -> n.endsWith("/" + seed + ";")).forEach(found::add);
                emit(row("seed-presence").put("seed", seed).put("matches", found));
            }
            // Derived owners are hints only; never infer a labels-only root from inheritance.
            for (String n : new TreeSet<>(parents.keySet())) {
                String p = parents.get(n); int depth = 0;
                while (p != null && depth++ < 8) {
                    if (roots.containsKey(p)) {
                        if (selected.size() < MAX_TYPES + 48) selected.putIfAbsent(n, "derived-from:" + p);
                        else omitted++;
                        break;
                    }
                    p = parents.get(p);
                }
            }
            for (String n : new TreeSet<>(selected.keySet())) {
                String p = parents.get(n); int depth = 0;
                while (p != null && app(p) && depth++ < 12) { addSupport(p, 0); p = parents.get(p); }
            }
            HostDexIndex.visit(paths, c -> {
                if (!selected.containsKey(c.getType())) return;
                for (var f : c.getFields()) addSupport(f.getType(), critical(c.getType()) ? 0 : 2);
                for (var m : c.getMethods()) {
                    if (m.getImplementation() == null) continue;
                    for (var i : m.getImplementation().getInstructions()) if (i instanceof ReferenceInstruction r) {
                        var ref = r.getReference();
                        if (ref instanceof MethodReference call) addSupport(call.getDefiningClass(),
                            critical(c.getType()) ? 0 : call.getName().equals("<init>") ? 2 : 3);
                        else if (ref instanceof FieldReference f) { addSupport(f.getDefiningClass(), 2); addSupport(f.getType(), 2); }
                        else if (ref instanceof TypeReference t) addSupport(t.getType(), 1);
                    }
                }
            });
            // Resolve one further binding/maker hop, without retaining any DexBacked object.
            Set<String> firstSupport = Set.copyOf(support.keySet());
            HostDexIndex.visit(paths, c -> {
                if (!firstSupport.contains(c.getType())) return;
                addSupport(c.getSuperclass(), 0);
                for (var m : c.getMethods()) {
                    if (m.getImplementation() == null) continue;
                    for (var i : m.getImplementation().getInstructions()) if (i instanceof ReferenceInstruction r) {
                        if (r.getReference() instanceof MethodReference call && call.getName().equals("<init>")) addSupport(call.getDefiningClass(), 2);
                    }
                }
            });
            Set<String> resourceOwners = new TreeSet<>();
            HostDexIndex.visit(paths, c -> {
                if (!selected.containsKey(c.getType()) && !support.containsKey(c.getType())) return;
                for (var m : c.getMethods()) if (m.getImplementation() != null)
                    for (var i : m.getImplementation().getInstructions())
                        if (i instanceof ReferenceInstruction r && r.getReference() instanceof FieldReference f
                            && f.getType().equals("I") && resourceFields.size() < 1024) {
                            resourceFields.putIfAbsent(f.toString(), new TreeSet<>());
                            resourceOwners.add(f.getDefiningClass());
                        }
            });
            HostDexIndex.visit(paths, c -> {
                if (!resourceOwners.contains(c.getType())) return;
                for (var f : c.getFields()) if (resourceFields.containsKey(f.toString())
                    && f.getInitialValue() instanceof IntEncodedValue v && resource(v.getValue())) {
                    resourceFields.get(f.toString()).add(id(v.getValue()));
                    resourceIds.add(id(v.getValue()));
                    emit(row("resource-field").put("field", f.toString()).put("resource", id(v.getValue())));
                }
            });
            emit(row("selection").put("owners", selected).put("supportPriorities", support));
            for (String n : selected.keySet()) for (String name : List.of("getContentView", "getContainerView", "rootView")) {
                String p = n; Set<String> seen = new HashSet<>(); List<String> found = List.of();
                while (p != null && seen.add(p)) {
                    found = getters.getOrDefault(p + ":" + name, List.of());
                    if (!found.isEmpty()) break;
                    p = parents.get(p);
                }
                emit(row("getter-resolution").put("owner", n).put("getter", name)
                    .put("declaredBy", String.valueOf(p)).put("matches", found));
            }
            // Preserve exact method/field descriptors (HostDexIndex.memberDescriptor normalizes X/ owners).
            // Export critical tag/maker owners first so broad discovery cannot consume their budget.
            HostDexIndex.visit(paths, c -> { if (critical(c.getType())) dump(c, "critical"); });
            for (int priority = 0; priority <= 3; priority++) {
                final int rank = priority;
                HostDexIndex.visit(paths, c -> {
                    String n = c.getType();
                    if (!selected.containsKey(n) && Objects.equals(support.get(n), rank)) dump(c, "support:" + rank);
                });
            }
            HostDexIndex.visit(paths, c -> {
                String n = c.getType();
                if (!critical(n) && selected.containsKey(n)) dump(c, selected.get(n));
            });
            writer.println(row("summary").put("discovered", candidates).put("selected", selected.size())
                .put("support", support.size()).put("methods", methods).put("omitted", omitted)
                .put("lineLimit", MAX_LINES).put("byteLimit", MAX_BYTES).put("warning", "Static candidates only; no root is proven labels-only. Inspect truncation records."));
        }
        var orderedIds = new LinkedHashSet<String>(criticalResourceIds);
        orderedIds.addAll(resourceIds);
        Files.write(dir.resolve("resource-ids.txt"), orderedIds.stream().limit(2048).toList(), StandardCharsets.UTF_8);
        System.out.println("VIDEO_LABEL_AREA_DIAGNOSTICS methods=" + methods + " ids=" + resourceIds.size()
            + " omitted=" + omitted + " output=" + dir);
    }
    private static boolean critical(String n) {
        return SEEDS.stream().anyMatch(s -> n.endsWith("/" + s + ";"))
            || n.endsWith("/StickerAnchorMaker;") || n.endsWith("/EffectAnchorMaker;")
            || n.contains("AboveAnchor") || n.endsWith("/VideoAuthorInfoRelationAssem;") || n.endsWith("/VideoDescAssem;");
    }
    private static boolean ui(String s) {
        return s.matches(".*(getContentView|getContainerView|findViewById|setText|inflate|rootView|addView|setVisibility|getLayoutId).*" );
    }
    private static String id(long n) { return String.format(Locale.ROOT, "0x%08x", (int)n); }
    private static boolean resource(long n) { return n >= 0x7f000000L && n <= 0x7fffffffL; }
    private static int methodRank(Method m) {
        if (m.getName().matches("getContentView|getContainerView|rootView|onViewCreated|onBind|onUnbind|onDestroyView|<init>|<clinit>")) return 0;
        if (m.getImplementation() != null) for (var i : m.getImplementation().getInstructions())
            if (i instanceof ReferenceInstruction r && ui(r.getReference().toString())) return 1;
        return 2;
    }
    private void dump(ClassDef c, String reason) {
        String n = c.getType();
        emit(row("type").put("owner", n).put("super", String.valueOf(c.getSuperclass()))
            .put("interfaces", c.getInterfaces()).put("reason", reason)
            .put("protectedBoundary", protectedOwner(n)).put("labelsOnlyRootProven", false));
        int fieldCount = 0;
        for (var f : c.getFields()) {
            if (++fieldCount > 96) { omitted++; continue; }
            var value = f.getInitialValue();
            JSONObject r = row("field").put("owner", n).put("ref", f.toString()).put("flags", f.getAccessFlags());
            if (resourceFields.containsKey(f.toString())) r.put("resources", resourceFields.get(f.toString()));
            if (value instanceof IntEncodedValue v && resource(v.getValue())) {
                r.put("resource", id(v.getValue())); resourceIds.add(id(v.getValue()));
            }
            emit(r);
        }
        int perType = 0;
        var orderedMethods = new ArrayList<Method>();
        c.getMethods().forEach(orderedMethods::add);
        orderedMethods.sort(Comparator.comparingInt(VideoLabelAreaDiagnostics::methodRank).thenComparing(Object::toString));
        for (Method m : orderedMethods) {
            if (m.getImplementation() == null) continue;
            boolean hit = critical(n) || m.getName().matches(".*(onViewCreated|getContentView|getContainerView|rootView|onBind|onUnbind|onDestroyView|<init>|<clinit>).*" );
            if (!hit) for (var i : m.getImplementation().getInstructions()) {
                if (i instanceof ReferenceInstruction r && ui(r.getReference().toString())) { hit = true; break; }
                if (i instanceof WideLiteralInstruction l && resource(l.getWideLiteral())) { hit = true; break; }
            }
            if (!hit) continue;
            if (++perType > 28 || methods >= MAX_METHODS || lines >= MAX_LINES) { omitted++; continue; }
            methods++;
            trace(m);
        }
    }
    private static JSONObject insn(Instruction i, int index, int address) {
        JSONObject r = row("instruction").put("index", index).put("address", address).put("op", i.getOpcode().name());
        if (i instanceof OneRegisterInstruction x) r.put("a", x.getRegisterA());
        if (i instanceof TwoRegisterInstruction x) r.put("b", x.getRegisterB());
        if (i instanceof ThreeRegisterInstruction x) r.put("c", x.getRegisterC());
        if (i instanceof FiveRegisterInstruction x) r.put("invokeRegisters", List.of(
            x.getRegisterC(), x.getRegisterD(), x.getRegisterE(), x.getRegisterF(), x.getRegisterG()).subList(0, x.getRegisterCount()));
        if (i instanceof RegisterRangeInstruction x) r.put("invokeStart", x.getStartRegister()).put("invokeCount", x.getRegisterCount());
        if (i instanceof OffsetInstruction x) r.put("branchTarget", address + x.getCodeOffset());
        if (i instanceof WideLiteralInstruction x) {
            long v = x.getWideLiteral(); r.put("literal", v).put("hex", id(v));
            if (resource(v)) r.put("resource", id(v));
        }
        if (i instanceof ReferenceInstruction x) {
            String ref = x.getReference().toString(); r.put("ref", clip(ref));
            if (x.getReference() instanceof StringReference s) r.put("string", clip(s.getString()));
        }
        return r;
    }
    private static int instructionRank(Instruction i) {
        if (i instanceof ReferenceInstruction r && ui(r.getReference().toString())) return 0;
        if (i instanceof WideLiteralInstruction l && resource(l.getWideLiteral())) return 1;
        if (i instanceof ReferenceInstruction r && r.getReference() instanceof StringReference s
            && s.getString().toLowerCase(Locale.ROOT).matches(".*(effect|sticker|anchor|tag|dog star).*")) return 2;
        if (i instanceof ReferenceInstruction r && r.getReference() instanceof FieldReference) return 3;
        return 4;
    }
    private void trace(Method m) {
        var code = new ArrayList<Instruction>();
        m.getImplementation().getInstructions().forEach(code::add);
        boolean[] keep = new boolean[code.size()];
        var ranked = new ArrayList<Integer>();
        for (int k = 0; k < code.size(); k++) {
            var i = code.get(k);
            if (i instanceof WideLiteralInstruction || i instanceof ReferenceInstruction) ranked.add(k);
        }
        ranked.sort(Comparator.<Integer>comparingInt(k -> instructionRank(code.get(k))).thenComparingInt(k -> k));
        int anchors = ranked.size();
        for (int a = 0; a < Math.min(anchors, 20); a++) {
            int k = ranked.get(a);
            boolean find = code.get(k) instanceof ReferenceInstruction r && r.getReference().toString().contains("findViewById");
            for (int j = Math.max(0, k-(find ? 8 : 3)); j < Math.min(code.size(), k+(find ? 18 : 6)); j++) keep[j] = true;
        }
        int address = 0, count = 0;
        emit(row("method").put("ref", m.toString()).put("registers", m.getImplementation().getRegisterCount())
            .put("flags", m.getAccessFlags()).put("instructions", code.size()));
        for (int k = 0; k < code.size(); k++) {
            var i = code.get(k);
            if (i instanceof WideLiteralInstruction l && resource(l.getWideLiteral())) {
                resourceIds.add(id(l.getWideLiteral()));
                if (critical(m.getDefiningClass())) criticalResourceIds.add(id(l.getWideLiteral()));
            }
            if (keep[k] && count++ < 400) {
                JSONObject r = insn(i, k, address).put("method", m.toString());
                if (i instanceof ReferenceInstruction x && resourceFields.containsKey(x.getReference().toString()))
                    r.put("fieldResources", resourceFields.get(x.getReference().toString()));
                emit(r);
            }
            address += i.getCodeUnits();
        }
        if (count > 400 || anchors > 20) { omitted++; emit(row("method-truncated").put("method", m.toString()).put("anchors", anchors)); }
    }
}
