package io.github.meiyongai.toki.hook;

import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.immutable.ImmutableMethodImplementation;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.ImmutableStringReference;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipFile;
import static org.junit.Assert.*;

/** Static APK/ABI contract only; never loads or initializes host classes. */
public class AutoScroll4813DexContractTest {
    private static final String IDENTITY = "ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32";
    private static final String APK_SHA = "4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10";
    private static final long APK_BYTES = 491783073L;
    private static final String SETTINGS = "Lms4/m;", SEARCH = "LX/08Lh;";
    private static final String MENU = "LX/1AJe;", CONTEXT = "LX/05VF;";
    private static final String DECLARATION = "LX/05aQ;", REGISTER = "LX/05Tu;";
    private static final String STRING = "Ljava/lang/String;", OBJECT = "Ljava/lang/Object;";
    private static final String VIEW = "Landroid/view/View;", ARG = "LX/02LF;";
    private static final String FEED = "Lcom/ss/android/ugc/feed/platform/panel/";
    private static final String AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
    private static final String AD_EXT = "Lcom/ss/android/ugc/aweme/feed/model/AwemeExtKt;";
    private static final String PLAYBACK = FEED + "autoscroll/AutoScrollComponent;";
    private static final String ABILITY = FEED + "autoscroll/IAutoAScrollAbility;";
    private static final String ROOT = FEED + "RootPanelComponent;";
    private static final String COMMON = FEED + "CommonPanelConfiguration;";
    private static final String FRAGMENT = "Landroidx/fragment/app/Fragment;";
    private static final String FUNCTION = "Lkotlin/jvm/functions/Function1;";
    private static final String AD_CALL = AD_EXT + "->isAdTraffic(" + AWEME + ")Z";
    private static final Map<String, String> OWNERS = Map.of(
        "SETTINGS", "ms4.m", "SEARCH_AUTO_SCROLL", "X.08Lh",
        "AUTO_SCROLL_MENU", "X.1AJe", "AUTO_SCROLL_PLAYBACK", binary(PLAYBACK),
        "AUTO_SCROLL_CONTEXT", "X.05VF", "AUTO_SCROLL_REGISTRATION", "X.05aQ",
        "AUTO_SCROLL_REGISTER", "X.05Tu");
    private static final Map<String, String> ROLES = Map.of(
        "SETTINGS.readInt", "LJIIJJI(IILjava/lang/String;Z)I",
        "SEARCH_AUTO_SCROLL.gate", "LJJIJL()Z",
        "AUTO_SCROLL_MENU.build", "LJIIIIZZ(L_obfuscated_;)L_obfuscated_;",
        "AUTO_SCROLL_PLAYBACK.canAdvance", "jt(Z)Z",
        "AUTO_SCROLL_CONTEXT.page", "LJI(Ljava/lang/String;)Z",
        "AUTO_SCROLL_CONTEXT.search", "LJIIJ(Ljava/lang/String;)Z",
        "AUTO_SCROLL_CONTEXT.resolve", "LIZIZ(L_obfuscated_;)" + ABILITY,
        "AUTO_SCROLL_REGISTRATION.declaration", "invoke(Ljava/lang/Object;)Ljava/lang/Object;",
        "AUTO_SCROLL_REGISTER.register", "LIZ(" + ROOT + FUNCTION + ")V");
    private static String binary(String type) {
        return type.substring(1, type.length() - 1).replace((char) 47, (char) 46);
    }
    private static String resource(String name) throws Exception {
        try (var input = AutoScroll4813DexContractTest.class.getResourceAsStream(name)) {
            assertNotNull("Missing production rule resource: " + name, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    // Kotlin internal methods are mangled. Match finalRulesForIdentity by its
    // production resources; the sibling Kotlin catalog test verifies that route.
    private static String rules() throws Exception {
        String all = resource("/toki-host-rules-extended.tsv") + resource("/toki-host-rules-4813.tsv");
        return all.lines().filter(line -> OWNERS.containsKey(line.split("\t", -1)[0]))
            .collect(Collectors.joining("\n", "", "\n"));
    }
    private static List<HostMethodRule> parsed(String rules) {
        List<HostMethodRule> parsed = new ArrayList<>();
        for (String line : rules.lines().toList()) {
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            String[] columns = line.split("\t", -1);
            assertEquals("Production catalog rows must have exactly five columns", 5, columns.length);
            if (columns[1].equals("method-v1")) parsed.add(HostMethodRule.parse(columns));
        }
        return parsed;
    }
    @Test public void methodRowsSkipOnlyCommentsAndBlankLinesButRejectTruncation() throws Exception {
        String catalog = resource("/toki-host-rules-4813.tsv");
        var original = parsed(catalog).stream()
            .map(r -> List.of(r.symbol(), r.signature(), r.anchors(), r.role())).toList();
        var decorated = parsed("# one-column comment\n\n" + catalog + "\n  # trailing comment\n").stream()
            .map(r -> List.of(r.symbol(), r.signature(), r.anchors(), r.role())).toList();
        assertEquals(original, decorated);
        assertEquals(3, parsed(catalog).size());
        assertThrows(AssertionError.class, () -> parsed("AUTO_SCROLL_CONTEXT"));
        assertThrows(AssertionError.class, () -> parsed("AUTO_SCROLL_CONTEXT\tmethod-v1\t()Z"));
        assertThrows(IllegalArgumentException.class,
            () -> parsed("AUTO_SCROLL_CONTEXT\tmethod-v1\tinvalid\tstatic\tresolve"));
    }
    @Test public void ordinaryRunsPinExactIdentityAndAllNineProductionRoles() throws Exception {
        assertEquals(IDENTITY, HostSymbols.HOST_4813_IDENTITY);
        assertEquals(7, OWNERS.size()); assertEquals(9, ROLES.size());
        Set<String> roles = parsed(rules()).stream().map(r -> r.symbol() + "." + r.role()).collect(Collectors.toSet());
        assertEquals(ROLES.keySet(), roles);
        List<HostMethodRule> context = parsed(resource("/toki-host-rules-4813.tsv")).stream()
            .filter(r -> r.symbol().equals("AUTO_SCROLL_CONTEXT")).collect(Collectors.toList());
        assertEquals(3, context.size());
        for (HostMethodRule r : context) {
            assertTrue(r.anchors().contains("static"));
            assertTrue(r.anchors().contains("owner:" + CONTEXT));
            assertTrue(r.anchors().contains("name:" + ROLES.get("AUTO_SCROLL_CONTEXT." + r.role()).substring(0, ROLES.get("AUTO_SCROLL_CONTEXT." + r.role()).indexOf((char) 40))));
        }
        HostMethodRule resolve = context.stream().filter(r -> r.role().equals("resolve")).findFirst().orElseThrow();
        assertTrue(resolve.anchors().contains("class:" + ABILITY));
        assertTrue(resolve.anchors().contains("field:" + CONTEXT + "->LIZ:" + ABILITY));
        assertTrue(resolve.anchors().contains("string:getAutoScrollAbility enterFrom="));
    }
    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[1048576];
            for (int n; (n = input.read(buffer)) >= 0;) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format("%02x", value));
        return result.toString();
    }
    @Test public void explicit4813ApkResolvesAllSevenSymbolsAndRuntimeAbi() throws Exception {
        ordinaryRunsPinExactIdentityAndAllNineProductionRoles();
        if (!"1".equals(System.getenv("TOKI_VERIFY_4813"))) return;
        Path apk = Path.of("../validation/feed/tiktok-global-48.1.3.apk");
        assertTrue("Explicit 4813 verification requires the pinned complete APK", Files.isRegularFile(apk));
        assertEquals(APK_BYTES, Files.size(apk));
        assertEquals(APK_SHA, sha256(apk));
        List<String> paths = List.of(apk.toAbsolutePath().toString());
        assertEquals(IDENTITY, HostDexIndex.identity(paths));
        try (ZipFile zip = new ZipFile(apk.toFile())) {
            assertEquals(60L, zip.stream().filter(e -> e.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")).count());
        }
        Properties found = HostDexIndex.scan(paths, rules());
        Properties expected = new Properties();
        OWNERS.forEach(expected::setProperty);
        ROLES.forEach((key, value) -> expected.setProperty("member." + key, value));
        assertEquals("Seven unique owners, nine unique roles, no errors or extra entries", expected, found);
        verifyRuntimeAbi(paths);
    }
    private record Step(Opcode opcode, List<Integer> registers, Long literal, String reference, Integer target) {}
    private record Body(int registers, int tryBlocks, Map<Integer, Step> steps) {}
    private static Body snapshot(MethodImplementation body) {
        assertNotNull("Required concrete method body", body);
        Map<Integer, Step> steps = new LinkedHashMap<>(); int pc = 0;
        for (Instruction i : body.getInstructions()) {
            List<Integer> registers = new ArrayList<>();
            if (i instanceof FiveRegisterInstruction r) {
                int[] all = {r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG()};
                for (int n = 0; n < r.getRegisterCount(); n++) registers.add(all[n]);
            } else if (i instanceof RegisterRangeInstruction r) {
                for (int n = 0; n < r.getRegisterCount(); n++) registers.add(r.getStartRegister() + n);
            } else if (i instanceof ThreeRegisterInstruction r) {
                registers.addAll(List.of(r.getRegisterA(), r.getRegisterB(), r.getRegisterC()));
            } else if (i instanceof TwoRegisterInstruction r) {
                registers.addAll(List.of(r.getRegisterA(), r.getRegisterB()));
            } else if (i instanceof OneRegisterInstruction r) registers.add(r.getRegisterA());
            String ref = null;
            if (i instanceof ReferenceInstruction r) {
                ref = r.getReference() instanceof StringReference s ? s.getString() : r.getReference().toString();
            }
            Long literal = i instanceof WideLiteralInstruction r ? r.getWideLiteral() : null;
            Integer target = i instanceof OffsetInstruction r ? pc + r.getCodeOffset() : null;
            steps.put(pc, new Step(i.getOpcode(), List.copyOf(registers), literal, ref, target));
            pc += i.getCodeUnits();
        }
        assertFalse("Concrete body is not empty", steps.isEmpty());
        for (Step s : steps.values()) if (s.target() != null)
            assertTrue("Branch target must be an instruction boundary", steps.containsKey(s.target()));
        return new Body(body.getRegisterCount(), body.getTryBlocks().size(), steps);
    }
    private static String bodyDigest(Body body) {
        StringBuilder text = new StringBuilder();
        body.steps().forEach((pc, s) -> text.append(pc).append(":").append(s.opcode().name()).append(":")
            .append(s.registers()).append(":").append(s.literal()).append(":").append(s.reference())
            .append(":").append(s.target()).append("\n"));
        return HostDexIndex.digest(text.toString());
    }
    private record Member(String owner, String name, List<String> parameters, String returns, int flags, boolean body) {
        String descriptor() { return name + "(" + String.join("", parameters) + ")" + returns; }
    }
    private record FieldInfo(String owner, String name, String type, int flags) {}
    private record ClassInfo(String parent, List<String> interfaces, int flags, List<Member> methods, List<FieldInfo> fields) {}
    private record Dex(Map<String, ClassInfo> classes, Map<String, Body> bodies) {}
    private static boolean apkType(String type) {
        return type.startsWith("LX/") || type.startsWith("Lcom/") || type.startsWith("Landroidx/")
            || type.startsWith("Lkotlin/") || type.startsWith("Lms4/");
    }
    // Bounded fixed owners plus only their superclass/interfaces and the actual
    // getPanelContext return type. Do not retain ClassDef/Method/Instruction objects.
    private static Dex collect(List<String> paths) throws Exception {
        Map<String, ClassInfo> classes = new HashMap<>();
        Map<String, Body> bodies = new HashMap<>();
        Set<String> required = Set.of(SETTINGS, SEARCH, MENU, PLAYBACK, CONTEXT, DECLARATION,
            REGISTER, ROOT, COMMON, FRAGMENT, FUNCTION, ABILITY, AD_EXT, ARG);
        Set<String> pending = new HashSet<>(required);
        for (int round = 0; !pending.isEmpty(); round++) {
            assertTrue("Bounded APK hierarchy closure", round < 16);
            Set<String> batch = new HashSet<>(pending); pending.clear();
            Set<String> seen = new HashSet<>();
            HostDexIndex.visit(paths, c -> {
                if (!batch.contains(c.getType())) return;
                assertTrue("Duplicate class in complete APK: " + c.getType(), seen.add(c.getType()));
                List<Member> methods = new ArrayList<>(); List<FieldInfo> fields = new ArrayList<>();
                for (Field f : c.getFields()) fields.add(new FieldInfo(c.getType(), f.getName(), f.getType(), f.getAccessFlags()));
                for (Method m : c.getMethods()) {
                    List<String> args = m.getParameterTypes().stream().map(Object::toString).collect(Collectors.toList());
                    Member member = new Member(c.getType(), m.getName(), List.copyOf(args), m.getReturnType(),
                        m.getAccessFlags(), m.getImplementation() != null);
                    methods.add(member);
                    boolean context = c.getType().equals(CONTEXT) && Set.of("LJI", "LJIIJ", "LIZIZ").contains(m.getName());
                    if (context) bodies.put(c.getType() + "->" + member.descriptor(), snapshot(m.getImplementation()));
                    if (m.getName().equals("getPanelContext") && args.isEmpty() && apkType(m.getReturnType()))
                        pending.add(m.getReturnType());
                }
                classes.put(c.getType(), new ClassInfo(c.getSuperclass(), List.copyOf(c.getInterfaces()),
                    c.getAccessFlags(), List.copyOf(methods), List.copyOf(fields)));
                if (c.getType().equals(CONTEXT)) {
                    assertEquals(5, fields.size()); assertEquals(15, methods.size());
                    assertEquals("2e26af9816ca8421204b5ad59140c775e51ec1f86c1a0d46f9ad20dd9ecfee36", HostDexIndex.shape(c));
                    assertEquals("99cad4aac655bb7523ce3aa1756654c7e283d867e77721dce21a08969f647256", HostDexIndex.literals(c));
                }
            });
            assertEquals("Every required APK class must exist; never infer a missing definition", batch, seen);
            for (String type : batch) {
                ClassInfo c = classes.get(type);
                if (c.parent() != null && apkType(c.parent())) pending.add(c.parent());
                for (String iface : c.interfaces()) if (apkType(iface)) pending.add(iface);
            }
            pending.removeAll(classes.keySet());
        }
        assertTrue(classes.keySet().containsAll(required));
        return new Dex(classes, bodies);
    }
    private static ClassInfo type(Dex dex, String owner) {
        ClassInfo c = dex.classes().get(owner);
        assertNotNull("Missing exact APK definition: " + owner, c); return c;
    }
    private static void concrete(Member m, boolean isStatic) {
        assertNotNull(m);
        assertEquals("static/instance: " + m, isStatic, (m.flags() & 8) != 0);
        assertEquals("Not abstract/native: " + m, 0, m.flags() & (0x100 | 0x400));
        assertTrue("Concrete implementation: " + m, m.body());
    }
    private static Member exact(Dex dex, String owner, String name, String returns, boolean isStatic, String... args) {
        List<Member> matches = type(dex, owner).methods().stream().filter(m -> m.name().equals(name)
            && m.parameters().equals(List.of(args)) && m.returns().equals(returns)).collect(Collectors.toList());
        assertEquals("Unique declared exact proto: " + owner + "->" + name, 1, matches.size());
        concrete(matches.get(0), isStatic); return matches.get(0);
    }
    private static Member named(Dex dex, String owner, String name) {
        List<Member> matches = type(dex, owner).methods().stream().filter(m -> m.name().equals(name)).collect(Collectors.toList());
        assertEquals("Production reflection uses declaredMethods.single by name: " + owner + "->" + name, 1, matches.size());
        return matches.get(0);
    }
    private static FieldInfo uniqueField(Dex dex, String owner, String fieldType) {
        List<FieldInfo> matches = type(dex, owner).fields().stream()
            .filter(f -> (f.flags() & 8) == 0 && f.type().equals(fieldType)).collect(Collectors.toList());
        assertEquals("Exactly one declared instance field: " + owner + " : " + fieldType, 1, matches.size());
        return matches.get(0);
    }
    private static boolean assignable(Dex dex, String target, String from) {
        Set<String> seen = new HashSet<>(); Deque<String> queue = new ArrayDeque<>(); queue.add(from);
        while (!queue.isEmpty()) {
            String value = queue.removeFirst(); if (!seen.add(value)) continue;
            if (target.equals(value)) return true;
            ClassInfo c = dex.classes().get(value); if (c == null) continue;
            if (c.parent() != null) queue.add(c.parent()); queue.addAll(c.interfaces());
        }
        return target.equals(OBJECT) && from.startsWith("L");
    }
    private static Member inheritedPublic(Dex dex, String owner, String name, String returns) {
        Set<String> seen = new HashSet<>(); Deque<String> queue = new ArrayDeque<>(); queue.add(owner);
        while (!queue.isEmpty()) {
            String value = queue.removeFirst(); if (!seen.add(value)) continue;
            ClassInfo c = dex.classes().get(value); if (c == null) continue;
            List<Member> matches = c.methods().stream().filter(m -> m.name().equals(name) && m.parameters().isEmpty()
                && (m.flags() & 1) != 0 && (returns == null || returns.equals(m.returns()))).collect(Collectors.toList());
            assertTrue("No ambiguous inherited zero-arg method: " + name, matches.size() <= 1);
            if (!matches.isEmpty()) { concrete(matches.get(0), false); return matches.get(0); }
            if (c.parent() != null) queue.add(c.parent()); queue.addAll(c.interfaces());
        }
        fail("Missing public inherited runtime method: " + owner + "->" + name); return null;
    }
    private static void verifyRuntimeAbi(List<String> paths) throws Exception {
        Dex dex = collect(paths);
        exact(dex, SETTINGS, "LJIIJJI", "I", false, "I", "I", STRING, "Z");
        exact(dex, SEARCH, "LJJIJL", "Z", false);
        Member build = named(dex, MENU, "LJIIIIZZ"); concrete(build, false);
        assertEquals(1, build.parameters().size());
        assertTrue("Actual menu input is a reference type", build.parameters().get(0).startsWith("LX/"));
        assertTrue("Actual menu result is a reference type", build.returns().startsWith("LX/"));
        uniqueField(dex, MENU, AWEME); uniqueField(dex, MENU, FRAGMENT);
        exact(dex, PLAYBACK, "jt", "Z", false, "Z");
        List<Member> current = type(dex, PLAYBACK).methods().stream().filter(m -> (m.flags() & 8) == 0
            && m.parameters().isEmpty() && m.returns().equals(AWEME)).collect(Collectors.toList());
        assertEquals("Exactly one declared current video reader", 1, current.size()); concrete(current.get(0), false);
        exact(dex, AD_EXT, "isAdTraffic", "Z", true, AWEME);
        Member panel = inheritedPublic(dex, PLAYBACK, "getPanelContext", null);
        uniqueField(dex, panel.returns(), FRAGMENT);
        inheritedPublic(dex, FRAGMENT, "getActivity", null);
        for (String name : List.of("isResumed", "isVisible", "getUserVisibleHint"))
            inheritedPublic(dex, FRAGMENT, name, "Z");
        exact(dex, PLAYBACK, "onViewCreated", "V", false, VIEW);
        for (String name : List.of("onResume", "onPause", "onDestroy")) exact(dex, PLAYBACK, name, "V", false);
        for (String name : List.of("onPageResume", "onPagePause")) exact(dex, PLAYBACK, name, "V", false, "I");
        assertTrue("Controller can be returned as native ability", assignable(dex, ABILITY, PLAYBACK));
        Member resolve = named(dex, CONTEXT, "LIZIZ");
        exact(dex, CONTEXT, resolve.name(), ABILITY, true, ARG);
        exact(dex, CONTEXT, "LJI", "Z", true, STRING);
        exact(dex, CONTEXT, "LJIIJ", "Z", true, STRING);
        List<FieldInfo> cache = type(dex, CONTEXT).fields().stream().filter(f -> f.name().equals("LIZ")
            && f.type().equals(ABILITY) && (f.flags() & 8) != 0).collect(Collectors.toList());
        assertEquals(1, cache.size());
        exact(dex, DECLARATION, "<init>", "V", false);
        assertEquals("Instantiable zero-arg declaration class", 0, type(dex, DECLARATION).flags() & (0x200 | 0x400));
        exact(dex, DECLARATION, "invoke", OBJECT, false, OBJECT);
        assertTrue("Register callback accepts actual declaration", assignable(dex, FUNCTION, DECLARATION));
        exact(dex, REGISTER, "LIZ", "V", true, ROOT, FUNCTION);
        List<Member> configure = type(dex, COMMON).methods().stream().filter(m ->
            (m.flags() & (8 | 0x400)) == 0 && m.parameters().size() == 1 && m.returns().equals("V")
            && assignable(dex, m.parameters().get(0), ROOT)).collect(Collectors.toList());
        assertEquals("Unique concrete common-panel configure accepted by AutoScrollPages", 1, configure.size());
        concrete(configure.get(0), false);
        verifyContext(dex);
    }
    private static Step step(Body body, int pc, Opcode opcode, String reference, Integer target, Integer... registers) {
        Step s = body.steps().get(pc); assertNotNull("Missing instruction at " + pc, s);
        assertEquals("opcode at " + pc, opcode, s.opcode());
        assertEquals("reference at " + pc, reference, s.reference());
        assertEquals("branch at " + pc, target, s.target());
        assertEquals("register dataflow at " + pc, List.of(registers), s.registers()); return s;
    }
    private static Body contextBody(Dex dex, String descriptor, int instructions, int registers, String digest) {
        Body body = dex.bodies().get(CONTEXT + "->" + descriptor);
        assertNotNull("Missing exact context body: " + descriptor, body);
        assertEquals(instructions, body.steps().size()); assertEquals(registers, body.registers());
        assertEquals("No unexamined exception edges", 0, body.tryBlocks());
        assertEquals("Full opcode/register/literal/reference/branch body", digest, bodyDigest(body)); return body;
    }
    private static void verifyContext(Dex dex) {
        Body page = contextBody(dex, "LJI(" + STRING + ")Z", 19, 4,
            "8952d20f543b179a6ad316eeadce24a96af23e41de78cb618857adf4ffc0d0ff");
        step(page, 0x0000, Opcode.CONST_STRING, "homepage_hot", null, 0);
        step(page, 0x000f, Opcode.CONST_STRING, "homepage_series", null, 0);
        step(page, 0x0018, Opcode.CONST_STRING, "paid_series_detail_page", null, 0);
        step(page, 0x0009, Opcode.INVOKE_STATIC, CONTEXT + "->LJIIJ(" + STRING + ")Z", null, 3);
        step(page, 0x000c, Opcode.MOVE_RESULT, null, null, 0);
        step(page, 0x000d, Opcode.IF_NEZ, null, 0x0021, 0);
        step(page, 0x0007, Opcode.IF_NEZ, null, 0x0021, 0);
        step(page, 0x0016, Opcode.IF_NEZ, null, 0x0021, 0);
        step(page, 0x001e, Opcode.IF_NEZ, null, 0x0021, 0);
        assertEquals(Long.valueOf(0), step(page, 0x0015, Opcode.CONST_4, null, null, 1).literal());
        assertEquals(Long.valueOf(1), step(page, 0x0006, Opcode.CONST_4, null, null, 2).literal());
        step(page, 0x0020, Opcode.RETURN, null, null, 1); step(page, 0x0021, Opcode.RETURN, null, null, 2);
        verifySearchBody(dex.bodies().get(CONTEXT + "->LJIIJ(" + STRING + ")Z"));
        Body resolve = contextBody(dex, "LIZIZ(" + ARG + ")" + ABILITY, 265, 18,
            "a3a5756f8e2c8454994ca6b0ef038046237b2406f86f0db8f9cd08c4020c3b19");
        step(resolve, 0x0104, Opcode.CONST_STRING, "For You", null, 0);
        step(resolve, 0x01cf, Opcode.CONST_STRING, "getAutoScrollAbility enterFrom=", null, 0);
        step(resolve, 0x005f, Opcode.INVOKE_STATIC, CONTEXT + "->LJIIJ(" + STRING + ")Z", null, 11);
        step(resolve, 0x0062, Opcode.MOVE_RESULT, null, null, 0);
        step(resolve, 0x0063, Opcode.IF_EQZ, null, 0x0077, 0);
        step(resolve, 0x0110, Opcode.INVOKE_STATIC, CONTEXT + "->LJIIJ(" + STRING + ")Z", null, 11);
        step(resolve, 0x0113, Opcode.MOVE_RESULT, null, null, 0);
        step(resolve, 0x0114, Opcode.IF_EQZ, null, 0x0128, 0);
        assertFalse("Do not invent a resolve-to-page call", resolve.steps().values().stream()
            .anyMatch(s -> (CONTEXT + "->LJI(" + STRING + ")Z").equals(s.reference())));
        String cache = CONTEXT + "->LIZ:" + ABILITY;
        step(resolve, 0x016b, Opcode.SGET_OBJECT, cache, null, 7);
        step(resolve, 0x016d, Opcode.IF_EQZ, null, 0x0186, 7);
        step(resolve, 0x0185, Opcode.RETURN_OBJECT, null, null, 7);
        step(resolve, 0x0186, Opcode.INVOKE_STATIC, "LX/059U;->LJ(" + FRAGMENT + ")LX/03hS;", null, 10);
        step(resolve, 0x0189, Opcode.MOVE_RESULT_OBJECT, null, null, 2);
        step(resolve, 0x018c, Opcode.CONST_CLASS, ABILITY, null, 0);
        step(resolve, 0x018e, Opcode.INVOKE_STATIC, "LX/045c;->LIZ(LX/03hS;Ljava/lang/Class;" + STRING + ")LX/03hZ;", null, 2, 0, 8);
        step(resolve, 0x0191, Opcode.MOVE_RESULT_OBJECT, null, null, 3);
        step(resolve, 0x0192, Opcode.CHECK_CAST, ABILITY, null, 3);
        step(resolve, 0x0194, Opcode.SPUT_OBJECT, cache, null, 3);
        step(resolve, 0x01ea, Opcode.RETURN_OBJECT, null, null, 3);
    }
    private static void verifySearchBody(Body body) {
        assertNotNull(body); assertEquals(12, body.steps().size()); assertEquals(2, body.registers());
        assertEquals(0, body.tryBlocks());
        assertEquals("007c7db20541c293fac663b42b6c8ec44cd6ad133cc80756be5e5a97267a7162", bodyDigest(body));
        step(body, 0x0000, Opcode.CONST_STRING, "general_search", null, 0);
        step(body, 0x0008, Opcode.CONST_STRING_JUMBO, "search_result", null, 0);
        step(body, 0x0006, Opcode.IF_NEZ, null, 0x0013, 0);
        step(body, 0x000f, Opcode.IF_NEZ, null, 0x0013, 0);
        assertEquals(Long.valueOf(0), step(body, 0x0011, Opcode.CONST_4, null, null, 0).literal());
        step(body, 0x0012, Opcode.RETURN, null, null, 0);
        assertEquals(Long.valueOf(1), step(body, 0x0013, Opcode.CONST_4, null, null, 0).literal());
        step(body, 0x0014, Opcode.RETURN, null, null, 0);
    }
    @Test public void opcodeSnapshotHandlesJumboAndRejectsWrongBranchTarget() {
        List<Instruction> code = new ArrayList<>(List.of(
            new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, 0, new ImmutableStringReference("search_result")),
            new ImmutableInstruction21t(Opcode.IF_NEZ, 0, 4),
            new ImmutableInstruction11n(Opcode.CONST_4, 0, 0),
            new ImmutableInstruction11x(Opcode.RETURN, 0),
            new ImmutableInstruction11n(Opcode.CONST_4, 0, 1),
            new ImmutableInstruction11x(Opcode.RETURN, 0)));
        Body good = snapshot(new ImmutableMethodImplementation(1, code, List.of(), List.of()));
        step(good, 0, Opcode.CONST_STRING_JUMBO, "search_result", null, 0);
        step(good, 3, Opcode.IF_NEZ, null, 7, 0);
        code.set(1, new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 4));
        Body reversed = snapshot(new ImmutableMethodImplementation(1, code, List.of(), List.of()));
        assertThrows(AssertionError.class, () -> step(reversed, 3, Opcode.IF_NEZ, null, 7, 0));
        code.set(1, new ImmutableInstruction21t(Opcode.IF_NEZ, 0, 5));
        Body wrong = snapshot(new ImmutableMethodImplementation(1, code, List.of(), List.of()));
        assertThrows(AssertionError.class, () -> step(wrong, 3, Opcode.IF_NEZ, null, 7, 0));
        code.set(1, new ImmutableInstruction21t(Opcode.IF_NEZ, 0, 1));
        assertThrows(AssertionError.class, () -> snapshot(new ImmutableMethodImplementation(1, code, List.of(), List.of())));
    }

    // Fixtures exercise the actual shipped HostMethodRule and Index, not a test-only matcher.
    private static org.jf.dexlib2.immutable.reference.ImmutableMethodReference methodRef(String descriptor) {
        int arrow = descriptor.indexOf("->"), open = descriptor.indexOf('('), close = descriptor.indexOf(')');
        return new org.jf.dexlib2.immutable.reference.ImmutableMethodReference(descriptor.substring(0, arrow),
            descriptor.substring(arrow + 2, open), parameterTypes(descriptor.substring(open + 1, close)), descriptor.substring(close + 1));
    }
    private static List<String> parameterTypes(String descriptor) {
        List<String> types = new ArrayList<>();
        for (int i = 0; i < descriptor.length();) {
            int start = i;
            while (descriptor.charAt(i) == '[') i++;
            if (descriptor.charAt(i) == 'L') i = descriptor.indexOf(';', i) + 1; else i++;
            types.add(descriptor.substring(start, i));
        }
        return types;
    }
    private static Method fixture(HostMethodRule rule, String omitted) {
        String signature = rule.signature().replace("LX/*;", "LX/Fixture;");
        int end = signature.indexOf(')');
        List<String> args = parameterTypes(signature.substring(1, end));
        String returns = signature.substring(end + 1), owner = "LX/AutoScrollFixture;", name = "candidate";
        List<Instruction> code = new ArrayList<>();
        for (String anchor : rule.anchors()) {
            if (anchor.equals(omitted)) continue;
            if (anchor.startsWith("owner:")) owner = anchor.substring(6);
            else if (anchor.startsWith("name:")) name = anchor.substring(5);
            else if (anchor.startsWith("string:")) code.add(new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, 0,
                new ImmutableStringReference(anchor.substring(7))));
            else if (anchor.startsWith("class:")) code.add(new ImmutableInstruction21c(Opcode.CONST_CLASS, 0,
                new org.jf.dexlib2.immutable.reference.ImmutableTypeReference(anchor.substring(6))));
            else if (anchor.startsWith("field:")) {
                String field = anchor.substring(6); int arrow = field.indexOf("->"), colon = field.indexOf(':');
                code.add(new ImmutableInstruction21c(Opcode.SGET_OBJECT, 0,
                    new org.jf.dexlib2.immutable.reference.ImmutableFieldReference(field.substring(0, arrow),
                        field.substring(arrow + 2, colon), field.substring(colon + 1))));
            } else if (anchor.startsWith("call:") || anchor.startsWith("invoke:")) {
                Opcode opcode = Opcode.INVOKE_VIRTUAL; String target;
                if (anchor.startsWith("call:")) target = anchor.substring(5);
                else {
                    String invocation = anchor.substring(7); int colon = invocation.indexOf(':');
                    opcode = Opcode.valueOf(invocation.substring(0, colon)); target = invocation.substring(colon + 1);
                    if (target.startsWith("self:")) target = owner + "->dependency" + target.substring(5);
                    else if (target.startsWith("obfuscated:")) target = "LX/Dependency;->dependency" + target.substring(11);
                }
                var reference = methodRef(target);
                int words = reference.getParameterTypes().stream().mapToInt(t -> t.equals("J") || t.equals("D") ? 2 : 1).sum();
                if (opcode != Opcode.INVOKE_STATIC) words++;
                if (words > 5) code.add(new ImmutableInstruction3rc(Opcode.valueOf(opcode.name() + "_RANGE"), 0, words, reference));
                else code.add(new ImmutableInstruction35c(opcode, words, 0, 1, 2, 3, 4, reference));
            } else assertTrue("No silently ignored production anchor: " + anchor,
                anchor.equals("static") || anchor.equals("instance"));
        }
        if (omitted.equals("signature")) returns = returns.equals("Z") ? "I" : "Z";
        if (omitted.equals("extraArg")) args.add("I");
        if (omitted.equals("arrayArg") && !args.isEmpty()) args.set(0, "[" + args.get(0));
        if (omitted.equals("constructor")) name = "<init>";
        int flags = rule.anchors().contains("static") ? 9 : 1;
        if (omitted.equals("staticness")) flags ^= 8;
        if (omitted.equals("body")) flags |= 0x400;
        code.add(returns.equals("V") ? new ImmutableInstruction10x(Opcode.RETURN_VOID)
            : new ImmutableInstruction11x(returns.startsWith("L") ? Opcode.RETURN_OBJECT : Opcode.RETURN, 0));
        List<org.jf.dexlib2.immutable.ImmutableMethodParameter> parameters = args.stream()
            .map(t -> new org.jf.dexlib2.immutable.ImmutableMethodParameter(t, Set.of(), null)).collect(Collectors.toList());
        return new org.jf.dexlib2.immutable.ImmutableMethod(owner, name, parameters, returns, flags, Set.of(), Set.of(),
            omitted.equals("body") ? null : new ImmutableMethodImplementation(16, code, List.of(), List.of()));
    }
    @Test public void ordinaryProductionRulesRejectMissingAnchorsWrongAbiAndMissingBody() throws Exception {
        for (HostMethodRule rule : parsed(rules())) {
            Method good = fixture(rule, "");
            assertTrue(rule.toString(), rule.matches(good));
            assertEquals(List.of(rule), new HostMethodRule.Index(List.of(rule)).match(good));
            List<String> negative = new ArrayList<>(rule.anchors());
            negative.remove("static"); negative.remove("instance");
            negative.addAll(List.of("signature", "extraArg", "staticness", "body", "constructor"));
            if (!good.getParameterTypes().isEmpty()) negative.add("arrayArg");
            for (String mutation : negative) {
                Method bad = fixture(rule, mutation);
                assertFalse(rule + " must reject " + mutation, rule.matches(bad));
                assertTrue(rule + " indexed rejection " + mutation, new HostMethodRule.Index(List.of(rule)).match(bad).isEmpty());
            }
        }
    }

    private static org.jf.dexlib2.iface.ClassDef fixtureType(String owner, Method... methods) {
        return new org.jf.dexlib2.immutable.ImmutableClassDef(owner, 1, OBJECT, List.of(), null, Set.of(), List.of(), List.of(methods));
    }
    private static String fixtureApk(List<org.jf.dexlib2.iface.ClassDef> classes) throws Exception {
        var pool = new org.jf.dexlib2.writer.pool.DexPool(org.jf.dexlib2.Opcodes.getDefault());
        for (var definition : classes) pool.internClass(definition);
        var store = new org.jf.dexlib2.writer.io.MemoryDataStore();
        Path target = Files.createTempFile("autoscroll-4813-", ".apk");
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(target))) {
            pool.writeTo(store); zip.putNextEntry(new java.util.zip.ZipEntry("classes.dex"));
            zip.write(store.getData()); zip.closeEntry();
        } finally { store.close(); }
        return target.toString();
    }
    private static Properties fixtureScan(List<org.jf.dexlib2.iface.ClassDef> classes, String rules) throws Exception {
        String apk = fixtureApk(classes);
        try { return HostDexIndex.scan(List.of(apk), rules); }
        finally { Files.deleteIfExists(Path.of(apk)); }
    }
    private static Method reowner(Method method, String owner, String name) {
        return new org.jf.dexlib2.immutable.ImmutableMethod(owner, name, method.getParameters(), method.getReturnType(),
            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), method.getImplementation());
    }
    @Test public void ordinaryScannerRejectsMissingRolesSplitOwnersAndDuplicateRoles() throws Exception {
        String contextRules = resource("/toki-host-rules-4813.tsv").lines().filter(l -> l.startsWith("AUTO_SCROLL_CONTEXT\t"))
            .collect(Collectors.joining("\n", "", "\n"));
        List<HostMethodRule> context = parsed(contextRules);
        List<Method> methods = context.stream().map(r -> fixture(r, "")).collect(Collectors.toList());
        Properties good = fixtureScan(List.of(fixtureType(CONTEXT, methods.toArray(new Method[0]))), contextRules);
        assertEquals("X.05VF", good.getProperty("AUTO_SCROLL_CONTEXT"));
        assertEquals(4, good.size());
        for (int omitted = 0; omitted < methods.size(); omitted++) {
            List<Method> incomplete = new ArrayList<>(methods); incomplete.remove(omitted);
            Properties bad = fixtureScan(List.of(fixtureType(CONTEXT, incomplete.toArray(new Method[0]))), contextRules);
            assertEquals("候选数量=0", bad.getProperty("error.AUTO_SCROLL_CONTEXT"));
            assertEquals(1, bad.size());
        }
        Method page = methods.get(0);
        // Same-class overload survives the obfuscated signature pattern but is a second resolve role.
        Method resolve = methods.stream().filter(m -> m.getName().equals("LIZIZ")).findFirst().orElseThrow();
        List<Instruction> overloadCode = new ArrayList<>();
        resolve.getImplementation().getInstructions().forEach(overloadCode::add);
        // HostDexIndex normalizes obfuscated parameters and deduplicates by calls as well.
        overloadCode.add(0, new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
            methodRef("LX/OtherDependency;->differentCall()V")));
        var overload = new org.jf.dexlib2.immutable.ImmutableMethod(CONTEXT, resolve.getName(),
            List.of(new org.jf.dexlib2.immutable.ImmutableMethodParameter("LX/OtherArgument;", Set.of(), null)),
            resolve.getReturnType(), resolve.getAccessFlags(), Set.of(), Set.of(),
            new ImmutableMethodImplementation(16, overloadCode, List.of(), List.of()));
        List<Method> duplicate = new ArrayList<>(methods); duplicate.add(overload);
        Properties ambiguous = fixtureScan(List.of(fixtureType(CONTEXT, duplicate.toArray(new Method[0]))), contextRules);
        assertEquals("候选数量=2", ambiguous.getProperty("error.AUTO_SCROLL_CONTEXT")); assertEquals(1, ambiguous.size());
        // Production context owner anchors must reject moving one role to another class.
        List<Method> partial = new ArrayList<>(methods); partial.remove(page);
        Properties split = fixtureScan(List.of(fixtureType(CONTEXT, partial.toArray(new Method[0])),
            fixtureType("LX/OtherContext;", reowner(page, "LX/OtherContext;", page.getName()))), contextRules);
        assertEquals("候选数量=0", split.getProperty("error.AUTO_SCROLL_CONTEXT")); assertEquals(1, split.size());
        HostMethodRule playback = parsed(rules()).stream().filter(r -> r.symbol().equals("AUTO_SCROLL_PLAYBACK")).findFirst().orElseThrow();
        String playbackRule = rules().lines().filter(l -> l.startsWith("AUTO_SCROLL_PLAYBACK\t")).collect(Collectors.joining("\n"));
        Method first = fixture(playback, "");
        Properties sameOwner = fixtureScan(List.of(fixtureType(first.getDefiningClass(), first,
            reowner(first, first.getDefiningClass(), "duplicate"))), playbackRule);
        assertEquals("候选数量=2", sameOwner.getProperty("error.AUTO_SCROLL_PLAYBACK")); assertEquals(1, sameOwner.size());
        Properties twoOwners = fixtureScan(List.of(fixtureType(first.getDefiningClass(), first),
            fixtureType("LX/OtherPlayback;", reowner(first, "LX/OtherPlayback;", "candidate"))), playbackRule);
        assertEquals("候选数量=2", twoOwners.getProperty("error.AUTO_SCROLL_PLAYBACK")); assertEquals(1, twoOwners.size());
    }
    @Test public void ordinaryAbiHelpersRejectNonConcreteStaticAndAmbiguousMembers() {
        Member valid = new Member(PLAYBACK, "jt", List.of("Z"), "Z", 17, true);
        concrete(valid, false);
        for (Member invalid : List.of(new Member(PLAYBACK, "jt", List.of("Z"), "Z", 25, true),
            new Member(PLAYBACK, "jt", List.of("Z"), "Z", 1025, false),
            new Member(PLAYBACK, "jt", List.of("Z"), "Z", 257, false)))
            assertThrows(AssertionError.class, () -> concrete(invalid, false));
        ClassInfo c = new ClassInfo(OBJECT, List.of(), 1, List.of(valid, valid),
            List.of(new FieldInfo(PLAYBACK, "first", AWEME, 1), new FieldInfo(PLAYBACK, "second", AWEME, 1)));
        Dex ambiguous = new Dex(Map.of(PLAYBACK, c), Map.of());
        assertThrows(AssertionError.class, () -> named(ambiguous, PLAYBACK, "jt"));
        assertThrows(AssertionError.class, () -> exact(ambiguous, PLAYBACK, "jt", "Z", false, "Z"));
        assertThrows(AssertionError.class, () -> uniqueField(ambiguous, PLAYBACK, AWEME));
        assertThrows(AssertionError.class, () -> exact(ambiguous, PLAYBACK, "jt", "I", false, "Z"));
        assertFalse(assignable(ambiguous, ABILITY, PLAYBACK));
    }

    @Test public void ordinaryPinConstantsRequireComplete4813ApkNotOnlyDexIdentity() {
        assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10", APK_SHA);
        assertEquals(491783073L, APK_BYTES);
        assertEquals("ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32", IDENTITY);
    }
    @Test public void ordinaryBodySnapshotRejectsEmptyAndUnresolvedOffsets() {
        assertThrows(AssertionError.class, () -> snapshot(null));
        assertThrows(AssertionError.class, () -> snapshot(new ImmutableMethodImplementation(1, List.of(), List.of(), List.of())));
        assertThrows(AssertionError.class, () -> snapshot(new ImmutableMethodImplementation(1,
            List.of(new ImmutableInstruction10t(Opcode.GOTO, 2), new ImmutableInstruction11x(Opcode.RETURN, 0)), List.of(), List.of())));
    }
    @Test public void ordinaryBranchSnapshotRejectsResultRegisterAndReturnPolarityChanges() {
        List<Instruction> code = new ArrayList<>(List.of(new ImmutableInstruction11n(Opcode.CONST_4, 0, 1),
            new ImmutableInstruction11x(Opcode.RETURN, 0)));
        Body good = snapshot(new ImmutableMethodImplementation(2, code, List.of(), List.of()));
        assertEquals(Long.valueOf(1), step(good, 0, Opcode.CONST_4, null, null, 0).literal());
        step(good, 1, Opcode.RETURN, null, null, 0);
        code.set(1, new ImmutableInstruction11x(Opcode.RETURN, 1));
        Body wrongRegister = snapshot(new ImmutableMethodImplementation(2, code, List.of(), List.of()));
        assertThrows(AssertionError.class, () -> step(wrongRegister, 1, Opcode.RETURN, null, null, 0));
        assertNotEquals(bodyDigest(good), bodyDigest(wrongRegister));
        code.set(1, new ImmutableInstruction11x(Opcode.RETURN, 0)); code.set(0, new ImmutableInstruction11n(Opcode.CONST_4, 0, 0));
        Body wrongValue = snapshot(new ImmutableMethodImplementation(2, code, List.of(), List.of()));
        assertNotEquals(bodyDigest(good), bodyDigest(wrongValue));
    }
    @Test public void ordinaryExactAbiRejectsMissingOwnerMethodFieldAndWrongParameter() {
        Member valid = new Member(PLAYBACK, "jt", List.of("Z"), "Z", 17, true);
        Dex dex = new Dex(Map.of(PLAYBACK, new ClassInfo(OBJECT, List.of(), 1, List.of(valid), List.of())), Map.of());
        exact(dex, PLAYBACK, "jt", "Z", false, "Z");
        assertThrows(AssertionError.class, () -> type(dex, CONTEXT));
        assertThrows(AssertionError.class, () -> named(dex, PLAYBACK, "missing"));
        assertThrows(AssertionError.class, () -> uniqueField(dex, PLAYBACK, AWEME));
        assertThrows(AssertionError.class, () -> exact(dex, PLAYBACK, "jt", "Z", false, "I"));
        assertThrows(AssertionError.class, () -> inheritedPublic(dex, PLAYBACK, "getPanelContext", null));
    }
}
