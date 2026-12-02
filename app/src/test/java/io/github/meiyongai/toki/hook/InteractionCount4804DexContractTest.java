package io.github.meiyongai.toki.hook;

import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

/** Verifies the production 48.0.4 count mappings against the pinned APK, only in explicit CI. */
public class InteractionCount4804DexContractTest {
    private static final String IDENTITY = "2873a724c4cb1556e29c4ea6d5377621b8e0be03b18a1f0dcd62d66e954e4ac0";
    private static final String APK_SHA = "596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09";
    private static final String PARAMS = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;";
    private static final String SLOT = "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;";
    private static final String TEXT = "Lcom/bytedance/tux/input/TuxTextView;";

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[1024 * 1024];
            for (int n; (n = input.read(buffer)) >= 0;) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format("%02x", value));
        return result.toString();
    }

    private static Method declared(ClassDef type, String name, String parameters, String returns) {
        for (Method method : type.getMethods()) {
            String actual = method.getParameterTypes().stream().map(Object::toString).reduce("", String::concat);
            if (method.getName().equals(name) && actual.equals(parameters) && method.getReturnType().equals(returns)) return method;
        }
        throw new AssertionError(type.getType() + " missing " + name + parameters + returns);
    }

    private static ClassDef ownerClass(Map<String, ClassDef> types, String descriptor) {
        ClassDef result = types.get(descriptor);
        assertNotNull("missing exact owner " + descriptor, result);
        assertEquals(SLOT, result.getSuperclass());
        return result;
    }

    private static boolean references(Method method, String expected) {
        assertNotNull("DEX code missing: " + method, method.getImplementation());
        for (var instruction : method.getImplementation().getInstructions()) {
            if (instruction instanceof ReferenceInstruction ref && ref.getReference().toString().equals(expected)) return true;
        }
        return false;
    }

    private static Method inherited(Map<String, ClassDef> types, ClassDef owner, String name, String params, String returns) {
        ClassDef current = owner;
        while (current != null) {
            for (Method method : current.getMethods()) {
                String actual = method.getParameterTypes().stream().map(Object::toString).reduce("", String::concat);
                if (method.getName().equals(name) && actual.equals(params) && method.getReturnType().equals(returns)) return method;
            }
            current = types.get(current.getSuperclass());
        }
        throw new AssertionError("missing inherited method " + owner.getType() + "->" + name);
    }

    @Test public void ordinaryRunsKeepTheProductionMappingShapeAsserted() {
        assertEquals(IDENTITY, HostSymbols.HOST_4804_IDENTITY);
        var specs = InteractionCountContract.INSTANCE.getSpecs4804();
        assertEquals(4, specs.size());
        String[] names = {"like", "comment", "favorite", "share"};
        String[] counters = {"getDiggCount", "getCommentCount", "getCollectCount", "getShareCount"};
        String[] getters = {"Xr", "Xr", "Tr", "ps"};
        String[] fields = {"LJFF", null, "LJIIIZ", "LJI"};
        for (int i = 0; i < specs.size(); i++) {
            var spec = specs.get(i);
            assertEquals(names[i], spec.getName());
            assertEquals(counters[i], spec.getCounter());
            assertEquals("X1", spec.getBindName());
            assertEquals(getters[i], spec.getTextAccessor());
            assertEquals(fields[i], spec.getTextField());
        }
    }

    @Test public void pinned4804DexProvesEveryProductionOwnerGetterLabelAndCounter() throws Exception {
        if (!"1".equals(System.getenv("TOKI_VERIFY_4804"))) return;
        Path apk = Path.of("../validation/feed/tiktok-global-48.0.4.apk");
        assertTrue("explicit cloud verification requires pinned APK", Files.isRegularFile(apk));
        assertEquals(APK_SHA, sha256(apk));
        List<String> paths = List.of(apk.toAbsolutePath().toString());
        assertEquals(IDENTITY, HostDexIndex.identity(paths));

        Map<String, ClassDef> types = new HashMap<>();
        Set<String> wanted = Set.of(
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;",
            "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;",
            "LX/0909;", "LX/097L;", "LX/09Ah;",
            "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
            "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;"
        );
        HostDexIndex.visit(paths, type -> { if (wanted.contains(type.getType())) types.put(type.getType(), type); });
        assertEquals(wanted, types.keySet());
        ClassDef slot = types.get(SLOT);
        assertNotNull(slot);
        assertEquals("Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;", slot.getSuperclass());
        declared(slot, "Or", PARAMS, "V");
        declared(slot, "onViewCreated", "Landroid/view/View;", "V");

        var specs = InteractionCountContract.INSTANCE.getSpecs4804();
        String[] owners = {
            "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
            "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
            "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;"
        };
        String[] helpers = {"LX/0909;", null, "LX/097L;", "LX/09Ah;"};
        String[] helperFields = {"LJFF", null, "LJIIIZ", "LJI"};
        int[] labelIds = {0x7f0a21f8, 0x7f0a18f6, 0x7f0a2c59, 0x7f0a7795};
        String[] ownerLabelFields = {null, "LLLIIIIL", null, null};
        String[] counters = {"getDiggCount", "getCommentCount", "getCollectCount", "getShareCount"};
        String[] statsFields = {"diggCount", "commentCount", "collectCount", "shareCount"};
        String[] getterReturns = {"LX/0909;", TEXT, "LX/097L;", "LX/09Ah;"};
        ClassDef stats = types.get("Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;");
        for (int i = 0; i < specs.size(); i++) {
            var spec = specs.get(i);
            assertEquals(counters[i], spec.getCounter());
            assertEquals("X1", spec.getBindName());
            assertEquals(owners[i], "L" + spec.getClassName().replace('.', '/') + ";");
            ClassDef owner = ownerClass(types, owners[i]);
            Method erased = declared(owner, "X1", "Ljava/lang/Object;", "V");
            assertTrue("erased wrapper casts VideoItemParams", references(erased, PARAMS));
            assertEquals("V", inherited(types, owner, "Or", PARAMS, "V").getReturnType());
            Method root = declared(owner, "Un", "", "Landroid/view/View;");
            assertTrue("root wraps native container", references(root,
                "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;"));

            int expectedLabelId = labelIds[i];
            Method getter = declared(owner, spec.getTextAccessor(), "", getterReturns[i]);
            if (helpers[i] != null) {
                assertTrue(references(getter, helpers[i]));
                ClassDef helper = types.get(helpers[i]);
                assertNotNull(helper);
                String field = helpers[i] + "->" + helperFields[i] + ":" + TEXT;
                assertTrue("exact typed helper count field", java.util.stream.StreamSupport.stream(helper.getFields().spliterator(), false).anyMatch(f -> f.toString().equals(field)));
                Method lifecycle = declared(owner, "onViewCreated", "Landroid/view/View;", "V");
                assertTrue("lifecycle initializes exact helper field", references(lifecycle, field));
                assertTrue("label id is bound through findViewById", java.util.stream.StreamSupport.stream(lifecycle.getImplementation().getInstructions().spliterator(), false)
                    .anyMatch(ins -> ins instanceof NarrowLiteralInstruction literal && literal.getNarrowLiteral() == expectedLabelId));
                assertTrue("label initialization uses native lookup", references(lifecycle,
                    "Landroid/view/View;->findViewById(I)Landroid/view/View;"));
            } else {
                assertTrue("comment getter reads exact count label", references(getter,
                    owners[i] + "->LLLIIIIL:" + TEXT));
                Method lifecycle = declared(owner, "onViewCreated", "Landroid/view/View;", "V");
                assertTrue(references(lifecycle, owners[i] + "->LLLIIIIL:" + TEXT));
                assertTrue(java.util.stream.StreamSupport.stream(lifecycle.getImplementation().getInstructions().spliterator(), false)
                    .anyMatch(ins -> ins instanceof NarrowLiteralInstruction literal && literal.getNarrowLiteral() == expectedLabelId));
                assertEquals("LLLIIIIL", ownerLabelFields[i]);
            }
            Method count = declared(stats, counters[i], "", "J");
            assertTrue("long count reads matching model field", references(count,
                "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;->" + statsFields[i] + ":J"));
        }
        ClassDef aweme = types.get("Lcom/ss/android/ugc/aweme/feed/model/Aweme;");
        assertNotNull(aweme);
        declared(aweme, "getStatistics", "", "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;");
    }
}
