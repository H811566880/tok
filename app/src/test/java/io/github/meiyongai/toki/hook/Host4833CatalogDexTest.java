package io.github.meiyongai.toki.hook;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

/** Pinned exact musically 48.3.3 DEX catalog plus verified counter contract. */
public class Host4833CatalogDexTest {
    private static final String IDENTITY = "4c3f253697742af824d18b6f9fd4b1f065bfb211c24c8a30e5b06bb1e20d5fb6";
    private static final Map<String,String> ROLES = Map.ofEntries(
        Map.entry("SETTINGS.readInt", "(IILjava/lang/String;Z)I"),
        Map.entry("SEARCH_AUTO_SCROLL.gate", "()Z"),
        Map.entry("AUTO_SCROLL_CONTEXT.page", "(Ljava/lang/String;)Z"),
        Map.entry("AUTO_SCROLL_CONTEXT.search", "(Ljava/lang/String;)Z"),
        Map.entry("AUTO_SCROLL_CONTEXT.resolve", "(LX/02H7;)Lcom/ss/android/ugc/feed/platform/panel/autoscroll/IAutoAScrollAbility;"),
        Map.entry("COMMENT_TRANSLATION.button", "()Z"),
        Map.entry("COMMENT_TRANSLATION.translation", "(Z)Z"),
        Map.entry("COMMENT_TRANSLATION.preload", "()Z"),
        Map.entry("DM_TRANSLATE.toggle", "()Z"),
        Map.entry("DM_AUTO_TRANSLATE.auto", "()Z"),
        Map.entry("DM_TRANSLATE_BIND.bind", "(LX/12xn;Z)V"),
        Map.entry("DM_SELF_CHECK.self", "(Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMContact;)Z"),
        Map.entry("TRANSLATION_REVERSE.blocked", "()Z"),
        Map.entry("AUTO_SCROLL_MENU.build", "(LX/*;)LX/*;"),
        Map.entry("AUTO_SCROLL_PLAYBACK.canAdvance", "(Z)Z"),
        Map.entry("AUTO_SCROLL_REGISTER.register", "(Lcom/ss/android/ugc/feed/platform/panel/RootPanelComponent;Lkotlin/jvm/functions/Function1;)V"),
        Map.entry("AUTO_SCROLL_REGISTRATION.declaration", "(Ljava/lang/Object;)Ljava/lang/Object;")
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
        assertTrue(catalog.contains("AUTO_SCROLL_CONTEXT\tmethod-v1"));
        String commentGate = parsed.stream().filter(r -> r.symbol().equals("COMMENT_TRANSLATION"))
            .findFirst().orElseThrow().anchors().toString();
        assertTrue(commentGate.contains("owner:LX/07DN;"));
        assertTrue(commentGate.contains("static"));
        assertFalse("one HostSymbol must resolve to one owner class", parsed.stream()
            .anyMatch(r -> r.symbol().equals("COMMENT_TRANSLATION") && r.anchors().toString().contains("owner:LX/06ww;")));
        for (String role : Arrays.asList("button", "translation", "preload")) {
            String anchors = parsed.stream().filter(r -> r.symbol().equals("COMMENT_TRANSLATION") && r.role().equals(role))
                .findFirst().orElseThrow().anchors().toString();
            assertTrue(anchors.contains("owner:LX/07DN;"));
            assertTrue(anchors.contains("static"));
        }
        String resolve = parsed.stream().filter(r -> r.symbol().equals("AUTO_SCROLL_CONTEXT") && r.role().equals("resolve"))
            .findFirst().orElseThrow().anchors().toString();
        assertTrue("resolve must use ability lookup, not a log-string anchor", resolve.contains("LX/050x;->LIZ(LX/03Ll;Ljava/lang/Class;Ljava/lang/String;)LX/03MK;"));
        assertFalse("StringBuilder diagnostic text must not be a resolver anchor", resolve.contains("getAutoScrollAbility enterFrom="));
        assertFalse("do not guess an unverified toolbar owner", catalog.contains("LAYOUT_TOOLBAR\tmethod-v1"));
    }
}
