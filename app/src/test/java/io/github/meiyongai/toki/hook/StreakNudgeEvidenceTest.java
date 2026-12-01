package io.github.meiyongai.toki.hook;

import org.junit.Test;
import static org.junit.Assert.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.instruction.formats.ArrayPayload;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.iface.value.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Read-only static nudge query. Never load, instantiate, invoke or send host code. */
public final class StreakNudgeEvidenceTest {
    static final long SAMPLE_BYTES = 490218939L;
    static final String IDENTITY = "b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a";
    static final String SERVICE = "Lcom/ss/android/ugc/aweme/im/sdk/chat/feature/nudge/IMNudgeAndStreakService;";
    static final String SESSION = "Lcom/bytedance/im/core/client/configs/SessionScopeConfig;";
    static final Set<String> CORE = Set.of("LX/1KPb;", "LX/1KEM;", "LX/1KIX;", "LX/1KPZ;", "LX/1KQb;", "LX/1KIY;");
    static final Set<String> CONFIG = Set.of(SESSION, "LX/0BiC;", "LX/0Blf;");
    static final int MAX_REPORT = 2 * 1024 * 1024, MAX_EXACT = 100, MAX_BUILDERS = 8, MAX_CONFIG_DEPS = 8;
    final ByteArrayOutputStream report = new ByteArrayOutputStream();
    final Set<String> inventoried = new TreeSet<>(), serviceCalls = new TreeSet<>(), serviceOwners = new TreeSet<>();
    final Set<String> newOwners = new TreeSet<>(), configDeps = new TreeSet<>(), configFactories = new TreeSet<>();
    final Map<String, Integer> candidates = new TreeMap<>();
    final Map<String, String> reasons = new TreeMap<>();
    final Set<String> wanted = new TreeSet<>(), emitted = new TreeSet<>();
    long classes, metadataFields, metadataMethods, exactInstructions, redactedStrings;

    void line(String value) {
        byte[] bytes = (value.replace("\r", "<CR>").replace("\n", "<LF>").replace("\t", "<TAB>") + "\n").getBytes(StandardCharsets.UTF_8);
        if ((long) report.size() + bytes.length > MAX_REPORT) throw new AssertionError("Report exceeds 2 MiB; fail, never truncate/publish partial");
        report.writeBytes(bytes);
    }
    static String signature(MethodReference m) {
        StringBuilder s = new StringBuilder(m.getDefiningClass()).append("->").append(m.getName()).append('(');
        for (CharSequence p : m.getParameterTypes()) s.append(p);
        return s.append(')').append(m.getReturnType()).toString();
    }
    static List<Reference> operands(Instruction i) {
        if (i instanceof DualReferenceInstruction d) return List.of(d.getReference(), d.getReference2());
        if (i instanceof ReferenceInstruction r) return List.of(r.getReference());
        return List.of();
    }
    String text(String s) {
        // Only structural static keys/type labels; no arbitrary identifiers or message text.
        if (s.isEmpty() || s.matches("[a-z][a-z0-9]*(?:_[a-z0-9]+)+") && s.length() <= 256 ||
                Set.of("nudge", "streak", "default", "enableSessionScope", "SessionScopeConfig", "NudgeTemplate", "NudgeContent", "NudgeComponent").contains(s))
            return "\"" + s + "\"";
        redactedStrings++;
        return "<redacted-static-string chars=" + s.length() + " sha256=" + HostDexIndex.digest(s) + ">";
    }
    String value(EncodedValue v) {
        if (v == null) return "-";
        if (v instanceof StringEncodedValue x) return text(x.getValue());
        if (v instanceof TypeEncodedValue x) return x.getValue();
        if (v instanceof BooleanEncodedValue x) return Boolean.toString(x.getValue());
        if (v instanceof IntEncodedValue x) return Integer.toString(x.getValue());
        if (v instanceof LongEncodedValue x) return Long.toString(x.getValue());
        if (v instanceof AnnotationEncodedValue x) {
            StringJoiner j = new StringJoiner(",", x.getType() + "{", "}");
            for (AnnotationElement e : x.getElements()) j.add(e.getName() + "=" + value(e.getValue()));
            return j.toString();
        }
        if (v instanceof ArrayEncodedValue x) {
            StringJoiner j = new StringJoiner(",", "[", "]");
            for (EncodedValue e : x.getValue()) j.add(value(e));
            return j.toString();
        }
        return "<encodedType=" + v.getValueType() + ">";
    }
    void annotations(String owner, Set<? extends Annotation> annotations) {
        for (Annotation a : annotations) {
            line("ANNOTATION " + owner + " type=" + a.getType() + " visibility=" + a.getVisibility());
            for (AnnotationElement e : a.getElements()) line("ANNOTATION_ELEMENT " + e.getName() + "=" + value(e.getValue()));
        }
    }
    void metadata(ClassDef c, String reason) {
        if (!inventoried.add(c.getType())) return;
        line("CLASS " + c.getType() + " super=" + c.getSuperclass() + " flags=" + c.getAccessFlags() + " reason=" + reason);
        for (String i : c.getInterfaces()) line("INTERFACE " + i);
        annotations(c.getType(), c.getAnnotations());
        for (Field f : c.getFields()) {
            metadataFields++;
            line("FIELD " + f.getDefiningClass() + "->" + f.getName() + ":" + f.getType() + " flags=" + f.getAccessFlags());
            annotations(f.getName(), f.getAnnotations());
        }
        for (Method m : c.getMethods()) {
            metadataMethods++;
            line("METHOD " + signature(m) + " flags=" + m.getAccessFlags() + " hasBody=" + (m.getImplementation() != null));
        }
        line("CLASS_END " + c.getType());
    }
    static boolean named(String type) {
        String n = type.toLowerCase(Locale.ROOT);
        return n.contains("/nudge/") || n.matches(".*nudge(?:content|template|component).*" ) ||
            n.contains("/im/message/") && n.contains("streak") && (n.contains("content") || n.contains("template") || n.contains("component"));
    }
    static boolean payload(String type) {
        return type.toLowerCase(Locale.ROOT).matches(".*nudge(?:content|template|component).*" );
    }
    static boolean constructor(Method m) { return m.getName().equals("<init>") || m.getName().equals("<clinit>"); }
    void candidate(Method m, int priority, String reason) {
        String s = signature(m);
        if (priority < candidates.getOrDefault(s, Integer.MAX_VALUE)) {
            candidates.put(s, priority); reasons.put(s, reason);
        }
    }
    void references(Method m, Set<String> calls, Set<String> owners, Set<String> allocations) {
        MethodImplementation body = m.getImplementation();
        if (body == null) return;
        int count = 0;
        for (Instruction i : body.getInstructions()) {
            if (++count > 200_000) throw new AssertionError("Selected method instruction bound");
            for (Reference r : operands(i)) {
                if (r instanceof MethodReference x) { calls.add(signature(x)); owners.add(x.getDefiningClass()); }
                else if (r instanceof FieldReference x) owners.add(x.getDefiningClass());
                else if (r instanceof TypeReference x) {
                    owners.add(x.getType());
                    if (i.getOpcode().name().equals("NEW_INSTANCE")) allocations.add(x.getType());
                }
            }
        }
    }
    static boolean touchesSession(Method m) {
        if (m.getReturnType().equals(SESSION)) return true;
        MethodImplementation b = m.getImplementation();
        if (b == null) return false;
        for (Instruction i : b.getInstructions()) for (Reference r : operands(i)) {
            if (r instanceof TypeReference type && type.getType().equals(SESSION) ||
                r instanceof MethodReference method && (method.getDefiningClass().equals(SESSION) || method.getReturnType().equals(SESSION)) ||
                r instanceof FieldReference field && (field.getDefiningClass().equals(SESSION) || field.getType().equals(SESSION))) return true;
        }
        return false;
    }
    void configAssignmentSeeds(Method m) {
        MethodImplementation b = m.getImplementation();
        if (b == null) return;
        List<Instruction> seen = new ArrayList<>();
        for (Instruction i : b.getInstructions()) {
            if (i.getOpcode().name().equals("IPUT_OBJECT") && i instanceof TwoRegisterInstruction put &&
                    i instanceof ReferenceInstruction ri && ri.getReference() instanceof FieldReference f &&
                    f.getDefiningClass().equals("LX/0BiC;") && f.getName().equals("LIZ")) {
                int register = put.getRegisterA();
                for (int k = seen.size() - 1; k >= Math.max(0, seen.size() - 24); k--) {
                    Instruction previous = seen.get(k);
                    if (!(previous instanceof OneRegisterInstruction one) || one.getRegisterA() != register) continue;
                    String op = previous.getOpcode().name();
                    if (op.startsWith("MOVE_OBJECT") && previous instanceof TwoRegisterInstruction move) { register = move.getRegisterB(); continue; }
                    if ((op.equals("SGET_OBJECT") || op.equals("NEW_INSTANCE")) && previous instanceof ReferenceInstruction ref) {
                        Reference r = ref.getReference();
                        String owner = r instanceof FieldReference field ? field.getDefiningClass() : r instanceof TypeReference type ? type.getType() : "";
                        if (!owner.isEmpty()) {
                            configDeps.add(owner);
                            line("CONFIG_ASSIGNMENT_SEED method=" + signature(m) + " field=LX/0BiC;->LIZ sourceOwner=" + owner + " reason=bounded-backward-register-lead-NOT-validated-dataflow");
                        }
                    }
                    break;
                }
            }
            seen.add(i);
        }
    }
    void scan(List<String> paths) throws Exception {
        // First pass: names/metadata only except the exact service and tiny config seeds.
        HostDexIndex.visit(paths, c -> {
            if (++classes > 500_000) throw new AssertionError("Class bound exceeded");
            String t = c.getType();
            if (named(t) || CONFIG.contains(t)) metadata(c, CONFIG.contains(t) ? "fixed-session-config-seed" : "named-nudge-or-streak-message");
            for (Method m : c.getMethods()) {
                if (t.equals(SERVICE)) {
                    candidate(m, 0, "ALL-service-methods-mandatory");
                    references(m, serviceCalls, serviceOwners, newOwners);
                }
                if (CONFIG.contains(t) && (constructor(m) || t.equals(SESSION))) {
                    candidate(m, constructor(m) ? 0 : 4, "session-config-constructor-or-accessor");
                    configAssignmentSeeds(m);
                }
                if (!t.equals(SESSION) && m.getReturnType().equals(SESSION)) {
                    metadata(c, "typed-SessionScopeConfig-factory");
                    configFactories.add(t); candidate(m, 0, "typed-session-config-factory-mandatory");
                }
            }
        });
        assertTrue("Actual nudge service missing", inventoried.contains(SERVICE));
        assertTrue("Actual SessionScopeConfig missing", inventoried.contains(SESSION));
        line("PRIMARY_SCAN complete=true classes=" + classes + " predicate=case-insensitive-/nudge/-or-NudgeContentTemplateComponent-or-/im/message/-streak-payload; no-wide-instruction-scan");
        Set<String> builders = new TreeSet<>();
        for (String t : newOwners) if (t.startsWith("LX/") && !CORE.contains(t)) builders.add(t);
        Set<String> selectedBuilders = new TreeSet<>();
        for (String t : builders) if (selectedBuilders.size() < MAX_BUILDERS) selectedBuilders.add(t);
        line("DIRECT_SERVICE_ALLOCATIONS candidates=" + builders.size() + " selected=" + selectedBuilders.size() + " exact-class-cap=" + MAX_BUILDERS);
        for (String t : builders) line("DIRECT_ALLOCATION " + t + " selected=" + selectedBuilders.contains(t));
        line("CORE_SEEDS " + new TreeSet<>(CORE) + " require-actual-service-reference=true");
        for (String t : new TreeSet<>(CORE)) line("CORE_REFERENCE " + t + " seen=" + serviceOwners.contains(t));
        Set<String> configSelected = new TreeSet<>();
        for (String t : configDeps) if (!CONFIG.contains(t) && configSelected.size() < MAX_CONFIG_DEPS) configSelected.add(t);
        for (String t : configDeps) line("CONFIG_FACTORY_DEP " + t + " selected=" + configSelected.contains(t) + " max=" + MAX_CONFIG_DEPS);
        // Second pass: exact-named payloads and one-hop definitions, no recursive closure.
        HostDexIndex.visit(paths, c -> {
            String t = c.getType();
            boolean core = CORE.contains(t) && serviceOwners.contains(t);
            boolean builder = selectedBuilders.contains(t);
            boolean config = configSelected.contains(t) || configFactories.contains(t);
            if (core || builder || config) metadata(c, core ? "direct-service-core" : builder ? "bounded-direct-service-allocation" : "bounded-session-config-factory");
            if (serviceOwners.contains(t)) line("DIRECT_SERVICE_REF_CLASS " + t + " metadataIncluded=" + inventoried.contains(t) + " transitiveClosure=false");
            for (Method m : c.getMethods()) {
                String s = signature(m);
                if (core) candidate(m, serviceCalls.contains(s) ? 1 : constructor(m) ? 2 : 5, "direct-core-all-method-candidate");
                else if (payload(t)) candidate(m, serviceCalls.contains(s) ? 1 : constructor(m) ? 2 : 3, "actual-named-nudge-payload");
                else if (builder) candidate(m, serviceCalls.contains(s) ? 2 : constructor(m) ? 3 : 7, "bounded-direct-allocation");
                if (config && (touchesSession(m) || constructor(m))) candidate(m, 2, "bounded-session-factory-dependency");
            }
        });
        List<String> order = new ArrayList<>(candidates.keySet());
        order.sort(Comparator.comparingInt((String s) -> candidates.get(s)).thenComparing(s -> s));
        long mandatory = order.stream().filter(s -> candidates.get(s) == 0).count();
        assertTrue("Mandatory service/config methods exceed 100; fail, never truncate", mandatory <= MAX_EXACT);
        for (String s : order) {
            boolean select = wanted.size() < MAX_EXACT;
            if (select) wanted.add(s);
            line((select ? "EXACT_SELECTED " : "EXACT_OMISSION ") + s + " priority=" + candidates.get(s) + " reason=" + (select ? reasons.get(s) : "100-method-bound; metadata-only-NOT-closed"));
        }
        line("EXACT_SELECTION candidates=" + order.size() + " mandatory=" + mandatory + " selected=" + wanted.size() + " omitted=" + (order.size() - wanted.size()));
        HostDexIndex.visit(paths, c -> {
            for (Method m : c.getMethods()) if (wanted.contains(signature(m))) exact(c, m);
        });
        assertEquals("All selected definitions must be emitted exactly once", wanted, emitted);
    }
    String reference(Reference r) {
        if (r instanceof MethodReference x) return signature(x);
        if (r instanceof FieldReference x) return x.getDefiningClass() + "->" + x.getName() + ":" + x.getType();
        if (r instanceof TypeReference x) return x.getType();
        if (r instanceof StringReference x) return "staticString=" + text(x.getString());
        if (r instanceof MethodProtoReference x) {
            StringJoiner p = new StringJoiner("", "(", ")" + x.getReturnType());
            for (CharSequence t : x.getParameterTypes()) p.add(t.toString());
            return p.toString();
        }
        if (r instanceof MethodHandleReference x) return "handleType=" + x.getMethodHandleType() + " member=" + reference(x.getMemberReference());
        throw new AssertionError("Unsupported reference kind; never pretend exact: " + r.getClass().getSimpleName());
    }
    void exact(ClassDef c, Method m) {
        String sig = signature(m);
        assertTrue("Duplicate selected definition", emitted.add(sig));
        MethodImplementation body = m.getImplementation();
        line("EXACT_BEGIN " + sig + " flags=" + m.getAccessFlags() + " registers=" + (body == null ? 0 : body.getRegisterCount()) + " hasBody=" + (body != null));
        int index = 0, address = 0;
        Map<Integer, List<Integer>> switchBases = new TreeMap<>();
        if (body != null) for (Instruction i : body.getInstructions()) {
            if ((i.getOpcode().name().equals("PACKED_SWITCH") || i.getOpcode().name().equals("SPARSE_SWITCH")) && i instanceof OffsetInstruction offset)
                switchBases.computeIfAbsent(address + offset.getCodeOffset(), key -> new ArrayList<>()).add(address);
            address += i.getCodeUnits();
        }
        address = 0;
        if (body != null) for (Instruction i : body.getInstructions()) {
            if (++exactInstructions > 200_000 || index >= 200_000) throw new AssertionError("Exact instruction bound; fail without truncation");
            StringBuilder d = new StringBuilder();
            if (i instanceof OneRegisterInstruction x) d.append(" A=").append(x.getRegisterA());
            if (i instanceof TwoRegisterInstruction x) d.append(" B=").append(x.getRegisterB());
            if (i instanceof ThreeRegisterInstruction x) d.append(" C=").append(x.getRegisterC());
            if (i instanceof FiveRegisterInstruction x) {
                List<Integer> registers = List.of(x.getRegisterC(), x.getRegisterD(), x.getRegisterE(), x.getRegisterF(), x.getRegisterG());
                d.append(" n=").append(x.getRegisterCount()).append(" registers=").append(registers.subList(0, x.getRegisterCount()));
            }
            if (i instanceof RegisterRangeInstruction x) d.append(" n=").append(x.getRegisterCount()).append(" start=").append(x.getStartRegister());
            if (i instanceof WideLiteralInstruction x) d.append(" literal=").append(x.getWideLiteral());
            if (i instanceof OffsetInstruction x) d.append(" offset=").append(x.getCodeOffset()).append(" target=").append(address + x.getCodeOffset());
            if (i instanceof SwitchPayload x) for (SwitchElement e : x.getSwitchElements()) {
                d.append(" switchKey=").append(e.getKey()).append(" relativeTarget=").append(e.getOffset());
                for (int base : switchBases.getOrDefault(address, List.of())) d.append(" switchBase=").append(base).append(" absoluteTarget=").append(base + e.getOffset());
            }
            if (i instanceof ArrayPayload x) d.append(" elementWidth=").append(x.getElementWidth()).append(" elements=").append(x.getArrayElements());
            if (i instanceof FieldOffsetInstruction x) d.append(" fieldOffset=").append(x.getFieldOffset());
            if (i instanceof InlineIndexInstruction x) d.append(" inlineIndex=").append(x.getInlineIndex());
            if (i instanceof VtableIndexInstruction x) d.append(" vtableIndex=").append(x.getVtableIndex());
            if (i instanceof VerificationErrorInstruction x) d.append(" verificationError=").append(x.getVerificationError());
            for (Reference r : operands(i)) d.append(" ref=").append(reference(r));
            line("EXACT_INSN " + index + " address=" + address + " units=" + i.getCodeUnits() + " opcode=" + i.getOpcode().name() + d);
            index++; address += i.getCodeUnits();
        }
        if (body != null) for (TryBlock<? extends ExceptionHandler> t : body.getTryBlocks()) {
            line("EXACT_TRY start=" + t.getStartCodeAddress() + " units=" + t.getCodeUnitCount());
            for (ExceptionHandler e : t.getExceptionHandlers()) line("EXACT_CATCH type=" + e.getExceptionType() + " address=" + e.getHandlerCodeAddress());
        }
        line("EXACT_END " + sig + " instructions=" + index + " codeUnits=" + address);
    }
    static int verifyArchive(Path sample) throws Exception {
        assertTrue("Exact private sample required; no skip", Files.isRegularFile(sample));
        assertEquals("Wrong sample bytes", SAMPLE_BYTES, Files.size(sample));
        int dex = 0; long total = 0;
        Set<String> names = new HashSet<>();
        try (ZipFile z = new ZipFile(sample.toFile())) {
            var entries = z.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (!e.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")) continue;
                assertTrue("Duplicate DEX", names.add(e.getName()));
                assertTrue("DEX count bound", ++dex <= 59);
                assertTrue("DEX byte bound", e.getSize() >= 112 && e.getSize() <= 256L * 1024 * 1024);
                total += e.getSize(); assertTrue("Aggregate DEX byte bound", total <= 2L * 1024 * 1024 * 1024);
            }
        }
        assertEquals("All 59 DEX required", 59, dex);
        assertEquals("Full HostDexIndex code identity; NOT APK SHA256/certificate", IDENTITY, HostDexIndex.identity(List.of(sample.toString())));
        return dex;
    }
    @Test(timeout = 1_200_000L)
    public void discoverReadOnlyDefaultNudgeEvidence() throws Exception {
        Path dir = Path.of("build/reports/streak-nudge");
        Files.createDirectories(dir);
        Path tmp = dir.resolve("report.partial"), done = dir.resolve("report.txt");
        Files.deleteIfExists(tmp); Files.deleteIfExists(done);
        try {
            Path sample = Path.of("../validation/feed/tiktok-global-48.0.2.apk");
            int dex = verifyArchive(sample);
            line("TOKI DEFAULT NUDGE OFFLINE EVIDENCE v1; CANDIDATES ONLY; ZERO HOST EXECUTION");
            line("sampleBytes=" + SAMPLE_BYTES + " codeIdentity=" + IDENTITY + " dex=" + dex);
            line("Limits: UTF8 report<=2097152 bytes; EXACT<=100 methods; direct allocations<=8 classes; config deps<=8 classes; no recursive closure; fail on byte overflow, never truncate.");
            line("All /nudge/ and actual NudgeContent/Template/Component names are discovered, not assumed. Field/method metadata precedes all EXACT bodies.");
            line("EXACT includes every instruction, code-unit address, register, numeric constant, branch/switch/payload and try/catch; structural snake_case keys are clear; other static strings are SHA256-redacted. Debug info/static field values omitted.");
            line("Config query is limited to SessionScopeConfig, typed-return factories, 0BiC/0Blf constructors and <=8 direct register-source seeds; AB keys only if reached. No flag changes; enabled state UNKNOWN.");
            line("Existing DefaultIMClientProcessor/0pNs client evidence is not repeated; no general caller/inbound or polymorphic resolution. Unselected direct deps and method cap omissions are NOT semantic closure.");
            scan(List.of(sample.toString()));
            line("SUMMARY metadataClasses=" + inventoried.size() + " fields=" + metadataFields + " methods=" + metadataMethods + " exactMethods=" + emitted.size() + " exactInstructions=" + exactInstructions + " nonstructuralStringsRedacted=" + redactedStrings);
            line("END completeQuery=true outputTruncated=false; boundedSelectionOnly=true; no runtime account/message/favorite data, sends, ACK proof or default-nudge behavior claim.");
            assertTrue("Report byte cap", report.size() <= MAX_REPORT);
            Files.write(tmp, report.toByteArray(), StandardOpenOption.CREATE_NEW);
            Files.move(tmp, done, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception | AssertionError e) {
            Files.deleteIfExists(tmp); Files.deleteIfExists(done); throw e;
        }
        System.out.println("Read-only nudge report: build/reports/streak-nudge/report.txt; bytes=" + Files.size(done));
    }
}
