package io.github.meiyongai.toki.hook;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

/** Pinned exact musically 48.3.3 DEX catalog plus verified counter contract. */
public class Host4833CatalogDexTest {
    private static final String IDENTITY = "4c3f253697742af824d18b6f9fd4b1f065bfb211c24c8a30e5b06bb1e20d5fb6";
    private static final Map<String,String> ROLES = Map.of(
        "AUTO_SCROLL_CONTEXT.page", "LJI(Ljava/lang/String;)Z",
        "AUTO_SCROLL_CONTEXT.search", "LJIIJ(Ljava/lang/String;)Z",
        "AUTO_SCROLL_CONTEXT.resolve", "LIZIZ(Landroid/app/Activity;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;",
        "COMMENT_TRANSLATION.preference", "LIZLLL()Z",
        "DM_TRANSLATE.toggle", "LJJZZI()Z",
        "DM_AUTO_TRANSLATE.auto", "LJI()Z",
        "AUTO_SCROLL_MENU.build", "LJIIIIZZ(L_obfuscated_;)L_obfuscated_;",
        "AUTO_SCROLL_PLAYBACK.canAdvance", "Au(Z)Z",
        "AUTO_SCROLL_REGISTER.register", "LIZ(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V",
        "AUTO_SCROLL_REGISTRATION.declaration", "invoke(Ljava/lang/Object;)Ljava/lang/Object;"
    );
    private static String resource(String name) throws Exception {
        try (var in = Host4833CatalogDexTest.class.getResourceAsStream(name)) {
            assertNotNull("Missing 48.3.3 production catalog: "+name,in);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    private static List<HostMethodRule> methods(String text) {
        List<HostMethodRule> out=new ArrayList<>();
        for(String line:text.lines().toList()) {
            if(line.isBlank()||line.startsWith("#")) continue;
            String[] c=line.split("\t",-1); assertEquals(5,c.length);
            if(c[1].equals("method-v1")) out.add(HostMethodRule.parse(c));
        }
        return out;
    }
    @Test public void exactIdentityHasPinnedUniqueFeatureRolesOnly() throws Exception {
        assertEquals(IDENTITY,HostSymbols.HOST_4833_IDENTITY);
        String catalog=resource("/toki-host-rules-4833.tsv");
        List<HostMethodRule> parsed=methods(catalog);
        Map<String,String> roles=parsed.stream().collect(Collectors.toMap(r->r.symbol()+"."+r.role(),HostMethodRule::signature));
        assertEquals(ROLES.keySet(),roles.keySet());
        for(var e:ROLES.entrySet()) assertEquals(e.getKey(),e.getValue(),roles.get(e.getKey()));
        String resolved=HostSymbols.finalRulesForIdentity(IDENTITY);
        assertTrue(resolved.contains("AUTO_SCROLL_CONTEXT\tmethod-v1"));
        assertFalse(HostSymbols.finalRulesForIdentity("unknown").contains("AUTO_SCROLL_CONTEXT\tmethod-v1"));
        assertFalse(HostSymbols.finalRulesForIdentity(HostSymbols.HOST_4823_IDENTITY).contains("owner:LX/07CX;"));
    }
}
