package io.github.meiyongai.toki.hook;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.util.*;

/** Runs the production dexlib2 matcher against the supplied host's five relevant DEX files. */
public class Dm4802DexContractTest {
    @Test public void matchesAllFourOriginalDmContractsIn4802() throws Exception {
        var symbols = Set.of("DM_TRANSLATE", "DM_AUTO_TRANSLATE", "DM_TRANSLATE_BIND", "DM_SELF_CHECK");
        var source = Files.readString(Path.of("src/main/resources/toki-host-rules.tsv"));
        var rules = source.lines().filter(l -> symbols.contains(l.split("\t", -1)[0]))
            .collect(java.util.stream.Collectors.joining("\n"));
        var paths = List.of("src/test/fixtures/tiktok-4802-dm-dex.zip");
        var dependencies = new HashMap<String, Set<String>>();
        HostDexIndex.visit(paths, type -> {
            if (type.getType().equals("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;")) {
                System.out.println("BIND shape=" + HostDexIndex.shape(type) + " literals=" + HostDexIndex.literals(type)
                    + " binding=" + HostDexIndex.matchesBindings(type, "bind=zr(L_obfuscated_;Z)V"));
                dependencies.put(type.getType(), HostDexIndex.dependencies(type));
            }
        });
        System.out.println("BIND dependencies=" + dependencies);
        System.out.println("BIND linked=" + HostDexIndex.linked(paths, dependencies));
        var result = HostDexIndex.scan(paths, rules);
        System.out.println("48.0.2 production DM scan: " + result);
        for (String symbol : symbols) {
            assertNotNull(symbol + ": " + result.getProperty("error." + symbol), result.getProperty(symbol));
        }
        assertEquals("LJJLIIIJJIZ()Z", result.getProperty("member.DM_TRANSLATE.toggle"));
        assertEquals("LJI()Z", result.getProperty("member.DM_AUTO_TRANSLATE.auto"));
        assertEquals("zr(L_obfuscated_;Z)V", result.getProperty("member.DM_TRANSLATE_BIND.bind"));
        assertEquals("LJI(L_obfuscated_;)Z", result.getProperty("member.DM_SELF_CHECK.self"));
    }
}
