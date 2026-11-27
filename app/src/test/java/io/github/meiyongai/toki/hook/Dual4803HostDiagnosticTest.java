package io.github.meiyongai.toki.hook;

import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

/** Temporary CI-only, read-only production matcher diagnostic for the user-supplied 48.0.3 APK. */
public class Dual4803HostDiagnosticTest {
    @Test public void scanFull4803DexAgainstEveryExistingHostRule() throws Exception {
        Path apk = Path.of("../validation/4803/tiktok-global-48.0.3.apk").toAbsolutePath().normalize();
        org.junit.Assume.assumeTrue("48.0.3 private sample is only present in diagnostic workflow", Files.isRegularFile(apk));
        var rules = Files.readString(Path.of("src/main/resources/toki-host-rules.tsv"));
        var paths = List.of(apk.toString());
        System.out.println("4803_SAMPLE=TikTok global APKPure 48.0.3");
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(apk)) {
            byte[] buffer = new byte[1024 * 1024];
            int count;
            while ((count = input.read(buffer)) >= 0) digest.update(buffer, 0, count);
        }
        System.out.println("4803_SHA256=" + hex(digest.digest()));
        System.out.println("4803_IDENTITY=" + HostDexIndex.identity(paths));
        var report = HostDexIndex.scan(paths, rules, (done, total) -> {
            if (done == total || done % 5000 == 0) System.out.println("4803_PROGRESS=" + done + "/" + total);
        });
        TreeSet<String> symbols = new TreeSet<>();
        for (String line : rules.split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            symbols.add(line.split("\\t", -1)[0]);
        }
        TreeSet<String> matched = new TreeSet<>(), missing = new TreeSet<>();
        for (String symbol : symbols) {
            String value = report.getProperty(symbol);
            String error = report.getProperty("error." + symbol);
            System.out.println("4803_SYMBOL=" + symbol + "\t" + (value == null ? "ERROR:" + error : value));
            if (value == null) missing.add(symbol); else matched.add(symbol);
        }
        System.out.println("4803_MATCHED=" + matched.size() + "/" + symbols.size());
        System.out.println("4803_MISSING=" + String.join(",", missing));
        String[] critical = {"COMMENT_TRANSLATION", "MENU_CAPTION_ACL", "CAPTION_CONSUMER", "TRANSLATION_REVERSE",
            "DM_TRANSLATE", "DM_AUTO_TRANSLATE", "DM_TRANSLATE_BIND", "DM_SELF_CHECK", "SETTINGS",
            "SEARCH_AUTO_SCROLL", "AUTO_SCROLL_MENU", "AUTO_SCROLL_PLAYBACK", "AUTO_SCROLL_CONTEXT",
            "AUTO_SCROLL_REGISTRATION", "AUTO_SCROLL_REGISTER"};
        for (String symbol : critical) assertTrue(symbol + " has neither match nor explicit error", report.containsKey(symbol) ^ report.containsKey("error." + symbol));
    }
    private static String hex(byte[] value) {
        return java.util.HexFormat.of().formatHex(value);
    }
}
