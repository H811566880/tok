package io.github.meiyongai.toki.hook;

import org.junit.Assume;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Set;
import static org.junit.Assert.*;

/** Optional exact APK contract for the explicitly requested public 48.0.4 sample. */
public class AutoScroll4804DexContractTest {
    private static String sha256(Path path) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        StringBuilder out = new StringBuilder();
        for (byte b : digest) out.append(String.format("%02x", b));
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
        var result = HostDexIndex.scan(java.util.List.of(apk.toString()), rules);
        assertEquals("X.06RL", result.getProperty("AUTO_SCROLL_CONTEXT"));
        assertEquals("LIZIZ(L_obfuscated_;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
            result.getProperty("member.AUTO_SCROLL_CONTEXT.resolve"));
        assertEquals("LJI(Ljava/lang/String;)Z", result.getProperty("member.AUTO_SCROLL_CONTEXT.page"));
        assertEquals("LJIIJ(Ljava/lang/String;)Z", result.getProperty("member.AUTO_SCROLL_CONTEXT.search"));
    }
}
