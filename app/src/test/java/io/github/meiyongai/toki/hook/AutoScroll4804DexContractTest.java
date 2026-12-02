package io.github.meiyongai.toki.hook;

import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

/** The pinned APK is scanned only in the explicit cloud verification step. */
public class AutoScroll4804DexContractTest {
    private static final String IDENTITY =
        "2873a724c4cb1556e29c4ea6d5377621b8e0be03b18a1f0dcd62d66e954e4ac0";
    private static final String APK_SHA =
        "596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09";

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(path)) {
            byte[] buffer = new byte[1024 * 1024];
            for (int n; (n = in.read(buffer)) >= 0;) digest.update(buffer, 0, n);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) out.append(String.format("%02x", b));
        return out.toString();
    }

    @Test public void exact4804RulesResolveUniqueDexMembers() throws Exception {
        if (!"1".equals(System.getenv("TOKI_VERIFY_4804"))) {
            // Ordinary 712-test runs do not require the large host APK. This method still
            // verifies the immutable identity route; explicit CI runs perform the DEX scan.
            assertEquals(IDENTITY, HostSymbols.HOST_4804_IDENTITY);
            return;
        }
        Path apk = Path.of("../validation/feed/tiktok-global-48.0.4.apk");
        assertTrue("Explicit 48.0.4 verification requires the pinned APK", Files.isRegularFile(apk));
        assertEquals(APK_SHA, sha256(apk));
        List<String> paths = List.of(apk.toAbsolutePath().toString());
        assertEquals(IDENTITY, HostDexIndex.identity(paths));
        String source = Files.readString(Path.of("src/main/resources/toki-host-rules-extended.tsv"));
        String rules = source.lines().filter(line -> line.startsWith("AUTO_SCROLL_CONTEXT\t"))
            .collect(Collectors.joining("\n", "", "\n"));
        Properties found = HostDexIndex.scan(paths, rules);
        assertNull(found.getProperty("error.AUTO_SCROLL_CONTEXT"));
        assertEquals("X.06RL", found.getProperty("AUTO_SCROLL_CONTEXT"));
        assertEquals("LIZIZ(L_obfuscated_;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            found.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"));
        assertEquals("LJI(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.page"));
        assertEquals("LJIIJ(Ljava/lang/String;)Z", found.getProperty("member.AUTO_SCROLL_CONTEXT.search"));
    }
}
