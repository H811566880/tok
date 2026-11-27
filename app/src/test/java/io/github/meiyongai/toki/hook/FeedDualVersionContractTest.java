package io.github.meiyongai.toki.hook;

import org.junit.Test;
import java.nio.file.*;
import java.util.*;

/** CI-only read-only diagnostics. Does not alter rules or load host classes. */
public class FeedDualVersionContractTest {
    @Test public void scanBothPrivateHostApksAgainstCurrentProductionRules() throws Exception {
        var rules = Files.readString(Path.of("src/main/resources/toki-host-rules.tsv"));
        for (String version : List.of("48.0.2", "48.0.3")) {
            Path apk = Path.of("../validation/feed/tiktok-global-" + version + ".apk").toAbsolutePath().normalize();
            org.junit.Assume.assumeTrue("private host sample not attached to this CI run: " + version, Files.isRegularFile(apk));
            List<String> paths = List.of(apk.toString());
            System.out.println("FEED_HOST_VERSION=" + version);
            String identity = HostDexIndex.identity(paths);
            System.out.println("FEED_HOST_IDENTITY=" + identity);
            if (version.equals("48.0.2")) {
                org.junit.Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a", identity);
            }
            var report = HostDexIndex.scan(paths, rules, (done,total) -> {
                if (done == total || done % 5000 == 0) System.out.println("FEED_SCAN_PROGRESS=" + version + " " + done + "/" + total);
            });
            TreeSet<String> symbols = new TreeSet<>();
            for (String line : rules.split("\\R")) {
                if (!line.isBlank() && !line.startsWith("#")) symbols.add(line.split("\\t", -1)[0]);
            }
            int matched = 0;
            for (String symbol : symbols) {
                String value = report.getProperty(symbol);
                String error = report.getProperty("error." + symbol);
                System.out.println("FEED_SYMBOL=" + version + "\t" + symbol + "\t" + (value == null ? "ERROR:" + error : value));
                if (value != null) matched++;
            }
            System.out.println("FEED_MATCHED=" + version + "\t" + matched + "/" + symbols.size());
            for (String critical : List.of("VIDEO_CELL", "FEED_ADAPTER"))
                org.junit.Assert.assertNotNull(version + " baseline symbol " + critical + " not matched: " + report.getProperty("error." + critical), report.getProperty(critical));
            if (version.equals("48.0.2")) {
                org.junit.Assert.assertTrue("VIDEO_CELL bind contract required", report.containsKey("member.VIDEO_CELL.bind"));
                org.junit.Assert.assertEquals("com.ss.android.ugc.aweme.feed.adapter.VideoViewCell", report.getProperty("VIDEO_CELL"));
                org.junit.Assert.assertEquals("48.0.2 baseline rule regression", symbols.size(), matched);
            }
        }
    }
}
