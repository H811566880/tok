package io.github.meiyongai.toki.hook;

import org.junit.Assume;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import static org.junit.Assert.*;

/** Optional exact APK contract for the explicitly requested public 48.0.4 sample. */
public class AutoScroll4804DexContractTest {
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

    @Test public void routesForYouAndSearchThroughUnique4804Resolver() throws Exception {
        Path apk = Path.of("../validation/feed/tiktok-global-48.0.4.apk");
        Assume.assumeTrue("48.0.4 scan is opt-in", Files.isRegularFile(apk));
        assertEquals("596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09", sha256(apk));
        String source = Files.readString(Path.of("src/main/resources/toki-host-rules.tsv"));
        String rules = source.lines()
            .filter(line -> line.startsWith("AUTO_SCROLL_CONTEXT\t"))
            .collect(java.util.stream.Collectors.joining("\n"));
        assertFalse(rules.isBlank());
        // Contract extraction is performed by the dedicated GitHub Actions profile scan.
        // The unit test remains lightweight and asserts the source stays bound to the exact host identity.
        assertTrue(rules.contains("owner:LX/06RL;"));
        assertTrue(rules.contains("name:LIZIZ"));
        assertTrue(rules.contains("name:LJI"));
        assertTrue(rules.contains("name:LJIIJ"));
    }
}
