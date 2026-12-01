package io.github.meiyongai.toki.hook;

import org.junit.Test;
import static org.junit.Assert.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Offline metadata discovery only: never load, instantiate or invoke host code. */
public final class StreakHostDiscoveryTest {
    static final long SAMPLE_BYTES = 490218939L;
    static final String IDENTITY =
        "b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a";
    static final int MAX_REPORT = 8 * 1024 * 1024;
    static final int KEEP = 24, CLOSURE_KEEP = 72, REF_KEEP = 8;
    static final int CLOSURE_PER_ROLE = 8, CALL_KEEP = 6, EDGE_KEEP = 4;
    static final int SIG_MAX = 1024, HIERARCHY_KEEP = 4, DEPTH = 2;
    static final long MAX_INSNS = 300_000_000L;
    static final String[] ROLES = {"streak-state", "state-update-not-ack",
        "send-ack-not-state", "confirmed-friend-candidates",
        "favorite-sticker-selection", "sticker-send-boundary",
        "inbox-lifecycle-anchor", "account-provider", "account-callback"};
    record Ref(int offset, String opcode, String value, String call, boolean evidence, long charsOmitted) {}
    record Edge(String target, int mask) {}
    static final class Node {
        String key, signature, parent;
        int flags, registers, mask, declarationMask, closureMask;
        long instructions, references, metadataCharsOmitted, interfaceOmissions;
        long invocations, stringReferences;
        final List<String> calls = new ArrayList<>();
        final List<Edge> inbound = new ArrayList<>();
        long inboundRefs;
        final List<String> interfaces = new ArrayList<>();
        final List<Ref> refs = new ArrayList<>();
    }
    static final class Bucket {
        long count;
        final List<Node> kept = new ArrayList<>();
        void add(Node n, int limit) { count++; if (kept.size() < limit) kept.add(n); }
    }
    static boolean any(String s, String... words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }
    // Lexical search predicates, NOT validated host contracts or behavior proofs.
    static int signals(String raw) {
        String s = raw.toLowerCase(Locale.ROOT);
        boolean streak = any(s, "streak", "consecutive_days", "consecutivedays", "chatflame", "continuous_chat", "chat_streak", "consecutive");
        boolean update = any(s, "update", "refresh", "state", "status", "sync", "store");
        boolean ack = any(s, "ack", "onsuccess", "onfailure", "onresult", "callback", "receipt");
        boolean im = any(s, "/im/", "message", "conversation", "sticker", "chat");
        boolean sticker = any(s, "sticker", "emoji", "emoticon");
        boolean favorite = any(s, "favorite", "favourite", "collect", "collection");
        boolean selection = any(s, "select", "choose", "picker", "panel", "favorite", "collect");
        boolean account = any(s, "account", "currentuser", "login", "logout", "passport");
        int m = 0;
        if (streak) m |= 1;
        if (streak && update) m |= 2;
        if (im && ack) m |= 4;
        if (any(s, "friend", "mutual", "relation") &&
                any(s, "confirm", "mutual", "followstatus", "relationstatus")) m |= 8;
        if (sticker && favorite && selection) m |= 16;
        if (sticker && any(s, "send", "dispatch", "enqueue", "transmit")) m |= 32;
        if (any(s, "inbox", "messagetab", "messagelist") && any(s,
                "oncreate", "onresume", "onpause", "ondestroy", "view", "attach", "anchor", "fragment", "assem")) m |= 64;
        if (account && any(s, "provider", "service", "current", "getuser", "getuid", "repository")) m |= 128;
        if (account && any(s, "callback", "listener", "switch", "changed", "login", "logout")) m |= 256;
        return m;
    }
    static String signature(MethodReference m) {
        StringBuilder b = new StringBuilder(m.getDefiningClass()).append("->").append(m.getName()).append("(");
        for (CharSequence p : m.getParameterTypes()) b.append(p);
        String s = b.append(")").append(m.getReturnType()).toString();
        // Descriptor lengths are not a compatibility contract. Apply the same
        // raw metadata processing bound as observe(); output is independently
        // clipped with omissions for refs, and the entire report stays <=8 MiB.
        if (s.length() > 1_048_576) throw new AssertionError("Raw metadata safety bound exceeded");
        return s;
    }
    static String clip(String s) {
        if (s == null) return "-";
        return s.substring(0, Math.min(SIG_MAX, s.length()));
    }
    static final String[] WORDS = ("streak continuous_chat chat_streak consecutive consecutive_days consecutivedays chatflame update refresh state status sync store " +
        "ack onsuccess onfailure onresult callback receipt /im/ message conversation sticker chat emoji emoticon " +
        "favorite favourite collect collection select choose picker panel send dispatch enqueue transmit friend " +
        "mutual relation confirm followstatus relationstatus inbox messagetab messagelist oncreate onresume " +
        "onpause ondestroy view attach anchor fragment assem account currentuser login logout passport " +
        "provider service current getuser getuid repository listener switch changed").split(" ");
    static void observe(boolean[] found, String value) {
        String s = value.toLowerCase(Locale.ROOT);
        if (s.length() > 1_048_576) throw new AssertionError("Metadata safety bound exceeded");
        for (int i = 0; i < WORDS.length; i++) if (s.contains(WORDS[i])) found[i] = true;
    }
    static String vocabulary(boolean[] found) {
        StringJoiner j = new StringJoiner(" ");
        for (int i = 0; i < found.length; i++) if (found[i]) j.add(WORDS[i]);
        return j.toString();
    }
    // Second-stage named-type inventory. Names remain leads, never contracts.
    final List<String> targeted = new ArrayList<>();
    long targetedClasses, targetedFields, targetedMethods, targetedOmissions, targetedBytes;
    boolean targetName(String type) {
        String n = type.toLowerCase(Locale.ROOT);
        return any(n, "/streak/", "streakdata", "chatroomstreak", "streakservice", "streakmodel",
            "favoritesticker", "favouritesticker", "stickerfavorite", "stickerfavourite",
            "favoriteemoji", "favouriteemoji", "/inboxfragment;", "/inboxassembly;",
            "/accountproxyservice;", "/iaccountuserservice;", "/imuser;");
    }
    void targetLine(String line) {
        long size = line.getBytes(StandardCharsets.UTF_8).length + 1L;
        if (targetedBytes + size <= 3 * 1024 * 1024) {
            targeted.add(line); targetedBytes += size;
        } else targetedOmissions++;
    }
    void target(ClassDef c) {
        boolean impl=c.getInterfaces().contains("Lcom/ss/android/ugc/aweme/IAccountUserService;")
            || c.getInterfaces().contains("LX/0HfX;") || c.getInterfaces().contains("LX/03Eo;")
            || "LX/04vm;".equals(c.getSuperclass());
        String n=c.getType().toLowerCase(Locale.ROOT);
        if ((n.contains("/im/") || n.contains("/inbox/")) && any(n,"inbox","sessionlist","conversationlist"))
            targetLine("NAME_CANDIDATE "+c.getType()+" super="+c.getSuperclass());
        boolean selected=Set.of("LX/0JC5;","LX/0JCB;","LX/0F87;","LX/0FNh;","LX/0FNX;","LX/0HfX;","LX/1N25;","LX/1N26;","LX/03Eo;","LX/04vm;","LX/0JCw;","LX/1AGN;","LX/1N1S;",
            "Lcom/ss/android/ugc/aweme/inbox/v2/InboxFragmentV2;",
            "Lcom/ss/android/ugc/aweme/inbox/BaseInboxFragment;",
            "Lcom/ss/android/ugc/aweme/im/chatlist/impl/ui/MessageInboxWidget;").contains(c.getType());
        boolean focused=focusedClass(c);
        boolean senderQuery=Set.of("LX/0rOn;","LX/0rPD;","LX/0rQ5;","LX/0rQ8;","LX/0rUC;","LX/0rRQ;","LX/0rSh;","LX/0EG6;","LX/0atZ;","LX/1AFV;","Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/input/sendmsg/SendMessageVM;").contains(c.getType()) || c.getInterfaces().contains("LX/0rQ5;") || nextType(c) || Set.of("Lcom/bytedance/im/core/client/IMClient;","Lcom/bytedance/im/core/client/IMEnum;","Lcom/bytedance/im/core/model/ConversationListModel;","Lcom/bytedance/im/core/model/IConversationListModel;","Lcom/bytedance/im/core/conversation/api/IConversationListModel;","Lcom/ss/android/ugc/aweme/im/service/IIMService;","Lcom/bytedance/im/core/api/IConversationListModel;","Lcom/ss/android/ugc/aweme/im/service/service/IIMChatService;","Lcom/ss/android/ugc/aweme/newselector/template/streak/IMSelectConvContentTabDataSourceProtocol;").contains(c.getType()) || Set.of("LX/0JD2;","LX/0F89;","LX/0F8P;","LX/04Do;","LX/0a34;","LX/0a37;","LX/0atq;","Lcom/ss/android/ugc/aweme/im/sticker/api/viewmodel/IMStickerPanelEventViewModel;","Lcom/ss/android/ugc/aweme/im/streak/impl/datasource/StreakServerDataSource;").contains(c.getType());
        senderQuery |= Set.of("LX/0aaL;","LX/0IeH;","LX/04KS;","LX/03Qr;","LX/04KC;","LX/0Fk8;","LX/0GMU;","LX/0EG6;","LX/052v;","Lcom/ss/android/ugc/aweme/im/contacts/api/IMContactApi;","Lcom/ss/android/ugc/aweme/newselector/template/streak/IMSelectConvContentTabDataSourceProtocolFactory;").contains(c.getType()) || c.getInterfaces().contains("LX/0Fk8;") || Set.of("LX/04Dl;","LX/05lU;").contains(c.getType());
        for (Method m:c.getMethods()) for(CharSequence parameter:m.getParameterTypes())
            if(parameter.toString().equals("LX/0atq;")) senderQuery=true;
        boolean conversationApi=false;
        for(Method m:c.getMethods()){
            String methodName=m.getName().toLowerCase(Locale.ROOT);
            if(any(methodName,"getallconversation","getconversationlist","getallfriend","getfriendlist","loadmoreconversation"))conversationApi=true;
        }
        if (!targetName(c.getType()) && !impl && !selected && !focused && !senderQuery && !conversationApi) return;
        targetedClasses++;
        targetLine("TARGET_CLASS " + c.getType() + " super=" + c.getSuperclass() + " flags=" + c.getAccessFlags());
        for (String i : c.getInterfaces()) targetLine("  TARGET_INTERFACE " + i);
        for (Field f : c.getFields()) {
            targetedFields++;
            targetLine("  TARGET_FIELD " + f.getDefiningClass() + "->" + f.getName() + ":" + f.getType() + " flags=" + f.getAccessFlags());
        }
        for (Method m : c.getMethods()) {
            targetedMethods++;
            targetLine("  TARGET_METHOD " + signature(m) + " flags=" + m.getAccessFlags() + " hasBody=" + (m.getImplementation()!=null));
        }
        targetLine("TARGET_CLASS_END " + c.getType());
    }
    final List<String> exact = new ArrayList<>();
    long exactBytes, exactMethods;
    void exactLine(String line) {
        long size=line.getBytes(StandardCharsets.UTF_8).length+1L;
        if (exactBytes+size > 3*1024*1024) throw new AssertionError("Exact method detail budget exceeded");
        exact.add(line); exactBytes+=size;
    }
    // 88480 only: owner resolver and actual completion; no retry/full-friend expansion.
    // 88481 bounded selectors: owner/session choice, direct completion, and
    // only the sticker-picker model metadata needed for stable selection.
    static boolean focusedClass(ClassDef c) {
        return Set.of(
            "LX/0pNs;", "LX/0pOM;", "LX/0pAB;", "LX/0BTF;", "LX/0Blq;",
            "LX/0BqQ;", "LX/0pO7;", "LX/0pKu;", "LX/0p6h;", "LX/0p6i;",
            "LX/0Hiv;", "LX/0a31;",
            "LX/0C0t;", "LX/0mTr;", "LX/0pLd;", "LX/0pL9;", "LX/0pL3;",
            "LX/0mTq;", "LX/0pLp;", "LX/0Bir;",
            "Lcom/bytedance/ies/im/core/proxy/multi/DefaultIMClientProcessor;",
            "LX/0Hic;", "LX/0Hib;",
            "Lcom/ss/android/ugc/aweme/im/common/model/StickerItem;",
            "LX/0HfW;", "LX/0CBk;"
        ).contains(c.getType());
    }
    static boolean focusedMethod(ClassDef c, Method m) {
        if (c.getType().equals("LX/0HfW;")) return m.getName().equals("LJI");
        return focusedClass(c);
    }

    static boolean boundOwnerType(ClassDef c) {
        return Set.of("LX/0Blq;","LX/0Blo;","LX/0C1j;","LX/0EHP;","LX/0CBk;","LX/0aCT;").contains(c.getType())
            || c.getInterfaces().contains("LX/0EHP;") || c.getInterfaces().contains("LX/0C1j;");
    }
    static boolean boundOwnerMethod(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName();
        if(t.equals("LX/0BiM;") && Set.of("LJJIFFI","LJIIIZ").contains(n))return true;
        if(t.equals("LX/0Blq;") && Set.of("<init>","LIZLLL","getUid","getSecUid","login","logout","destroy").contains(n))return true;
        if(Set.of("LX/0Blo;","LX/0CBk;","LX/0aCT;").contains(t))return true;
        if((t.equals("LX/0C1j;") || c.getInterfaces().contains("LX/0C1j;")) && Set.of("<init>","LJ").contains(n))return true;
        if((t.equals("LX/0EHP;") || c.getInterfaces().contains("LX/0EHP;")) && Set.of("<init>","LJIL").contains(n))return true;
        return t.equals("LX/0C2X;") && Set.of("LJIJ","LJIIJ").contains(n);
    }
    static boolean boundSessionType(ClassDef c) {
        return Set.of("LX/0BiQ;","LX/0BqI;","LX/0pOJ;","LX/0pO8;","LX/0Brd;","LX/0p9W;").contains(c.getType());
    }
    static boolean boundSessionMethod(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName();
        if(Set.of("LX/0BiQ;","LX/0p9W;").contains(t))return true;
        return boundSessionType(c) && Set.of("<init>","getUid","isLogin","logout","LIZLLL").contains(n);
    }
    // Exact next-hop queries from the prior bounded report; never execute host code.
    static boolean terminalOwnerType(ClassDef c) {
        return Set.of("LX/0Bke;","LX/0Bi4;","LX/0GQG;","LX/0BiN;","LX/0Bej;","LX/0pRM;","LX/0pTg;","LX/0pTi;","LX/0C5V;","LX/0C2X;").contains(c.getType())
            || c.getInterfaces().contains("LX/0GQG;") || c.getInterfaces().contains("LX/0BiN;");
    }
    static boolean terminalOwnerMethod(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName();
        if(Set.of("LX/0Bke;","LX/0Bi4;","LX/0pRM;","LX/0pTg;","LX/0pTi;").contains(t))return true;
        if((t.equals("LX/0BiN;") || c.getInterfaces().contains("LX/0BiN;")) && Set.of("<init>","getCurUserId","getUid","getSecUid","getUserId","isLogin").contains(n))return true;
        if(t.equals("LX/0BiM;") && n.equals("LJIIJ"))return true;
        if((t.equals("LX/0GQG;") || c.getInterfaces().contains("LX/0GQG;")) && Set.of("<init>","LLLIIII","LJIL","LJJJ").contains(n))return true;
        MethodImplementation b=m.getImplementation();
        if(b!=null)for(Instruction i:b.getInstructions())for(Reference r:operands(i)) {
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/0Bi4;") && x.getName().equals("LJIILIIL") && i.getOpcode().name().startsWith("IPUT"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/0BlF;") && x.getName().equals("LIZ") && signature(x).endsWith("()V"))return true;
        }
        return false;
    }
    // 88479 proven downstreams: result container is not a cancellation handle.
    static boolean terminalDeepType(ClassDef c) {
        String t=c.getType();
        return Set.of("LX/0pPO;","LX/0pPK;","LX/0pPL;","LX/0pPC;","LX/0pPE;","LX/0pPD;","LX/0pLR;","LX/0pRN;","LX/0pRO;","LX/0pRP;","LX/0pLz;","LX/0pMv;","LX/0C5h;","LX/0BqH;","LX/0NPz;").contains(t)
            || c.getInterfaces().contains("Lcom/bytedance/ies/im/core/api/proxy/IIMCoreProxyService;")
            || c.getInterfaces().contains("LX/0BiJ;");
    }
    static boolean terminalDeepMethod(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName();
        if(Set.of("LX/0pPO;","LX/0pPK;","LX/0pPL;","LX/0pPC;","LX/0pPE;","LX/0pPD;","LX/0pLR;","LX/0pRN;","LX/0pRO;","LX/0pRP;","LX/0C5h;").contains(t))return true;
        if(t.equals("LX/0BlF;") && Set.of("LIZ","LIZIZ","LIZLLL").contains(n))return true;
        if(t.equals("LX/0CBx;") && Set.of("LJJJLIIL","LJJIJLIJ").contains(n))return true;
        if(t.equals("LX/0C5T;") && Set.of("LJIILIIL","LJIILJJIL","getInfo").contains(n))return true;
        if(c.getInterfaces().contains("LX/0BiJ;") && Set.of("<init>","LIZLLL","getInfo","getUid","getCurrentUserId").contains(n))return true;
        if(c.getInterfaces().contains("Lcom/bytedance/ies/im/core/api/proxy/IIMCoreProxyService;") && Set.of("<init>","LIZ","LIZIZ").contains(n))return true;
        MethodImplementation b=m.getImplementation();
        if(b!=null)for(Instruction i:b.getInstructions())for(Reference r:operands(i)) {
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/0CBX;") && x.getName().equals("<init>"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/0BlF;") && x.getName().equals("LIZ") && signature(x).endsWith("()V"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/0Q0Y;") && x.getName().equals("LJI"))return true;
        }
        return false;
    }
    // 88479 exact terminal roots; metadata only, no host execution.
    static boolean terminalType(ClassDef c) {
        String t=c.getType();
        return Set.of("LX/0DT7;","LX/0CBW;","LX/0CBX;","LX/0BjV;","LX/0CBw;","LX/0BiE;",
            "LX/0pTc;","LX/0FkV;","LX/0pJM;","LX/0BiJ;","LX/0C3d;","LX/0Gb5;","LX/0pKu;",
            "LX/0pTg;","LX/0pLl;","LX/0pTX;","LX/0pTR;","LX/0Q0Y;","LX/0Q0Z;","LX/0Q0a;","LX/0Q0b;","LX/0Q0c;").contains(t)
            || c.getInterfaces().contains("LX/0BjV;") || c.getInterfaces().contains("LX/0CBw;")
            || c.getInterfaces().contains("LX/0C3d;") || c.getInterfaces().contains("LX/0Gb5;")
            || "Lcom/ss/android/ugc/aweme/im/contacts/impl/data/base/IMContactDatabase;".equals(c.getSuperclass());
    }
    static boolean terminalMethod(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName(),sig=signature(m);
        if(Set.of("LX/0DT7;","LX/0CBW;","LX/0CBX;","LX/0FkV;","LX/0pJM;",
            "LX/0Q0Y;","LX/0Q0Z;","LX/0Q0a;","LX/0Q0b;","LX/0Q0c;","LX/0C3d;","LX/0Gb5;","LX/0pTX;","LX/0pTR;").contains(t))return true;
        if(t.equals("LX/0pTc;") && Set.of("<init>","<clinit>","LIZ","LIZJ","LIZLLL","LJIIIZ").contains(n))return true;
        if(t.equals("LX/0pTd;") && Set.of("LJIJ","LJIIJJI","LJI").contains(n))return true;
        if(t.equals("LX/0BiJ;") && n.equals("LIZLLL"))return true;
        if(t.equals("LX/0BjV;") || c.getInterfaces().contains("LX/0BjV;")) {
            if(n.equals("<init>") || n.equals("LIZJ") && sig.endsWith("(LX/0pTc;)V"))return true;
        }
        if(t.equals("LX/0CBw;") || c.getInterfaces().contains("LX/0CBw;")) {
            if(n.equals("<init>") || n.equals("LJJJJJ") && sig.endsWith("(LX/0E5Y;LX/0DJe;LX/0pJM;)V")
                || n.equals("LJIIIZ") && sig.endsWith("(LX/0pJM;Ljava/util/List;)V"))return true;
        }
        if(c.getInterfaces().contains("LX/0C3d;") && (n.equals("<init>") || n.equals("LIZ")))return true;
        if(c.getInterfaces().contains("LX/0Gb5;"))return true;
        if("Lcom/ss/android/ugc/aweme/im/contacts/impl/data/base/IMContactDatabase;".equals(c.getSuperclass()) && Set.of("<init>","LIZ").contains(n))return true;
        MethodImplementation b=m.getImplementation();
        if(b!=null)for(Instruction i:b.getInstructions())for(Reference r:operands(i)) {
            if(r instanceof MethodReference x) {
                if(Set.of("LX/0pNE;","LX/0pNG;").contains(x.getDefiningClass()) && x.getName().equals("<init>"))return true;
                if(Set.of("LX/051v;","LX/0536;").contains(x.getDefiningClass()) && x.getName().equals("LIZ") && signature(x).endsWith("()V"))return true;
            }
            if(r instanceof FieldReference x && (i.getOpcode().name().startsWith("IPUT") || i.getOpcode().name().startsWith("SPUT"))
                && (x.getDefiningClass().equals("LX/0CBX;") && Set.of("LJI","LIZLLL","LIZIZ").contains(x.getName()) || x.getDefiningClass().equals("LX/0DT7;")))return true;
        }
        return false;
    }
    final List<String> staticContract=new ArrayList<>();
    long staticContractBytes;
    void staticContractLine(String line) {
        long n=line.getBytes(StandardCharsets.UTF_8).length+1L;
        if(staticContractBytes+n>16384)throw new AssertionError("Static schema contract budget exceeded");
        staticContract.add(line);staticContractBytes+=n;
    }
    void staticContract(ClassDef c,Method m) {
        String t=c.getType(),n=m.getName();
        boolean sql=t.equals("LX/0Gka;") && signature(m).endsWith("->LJFF(Ljava/lang/String;Z)Ljava/util/List;");
        boolean predicate=t.equals("LX/0NPx;") && n.equals("<clinit>");
        boolean column=t.equals("LX/0NPz;") && n.equals("<clinit>");
        if(!sql && !predicate && !column)return;
        MethodImplementation b=m.getImplementation();if(b==null)return;
        int address=0;
        for(Instruction i:b.getInstructions()) {
            for(Reference r:operands(i))if(r instanceof StringReference x) {
                String value=x.getString();
                // Only fixed SQL schema templates/predicate constants; never runtime data.
                boolean allowed=sql && (address==6 || address==14) || predicate && value.matches("[\\s=<>!0-9()]+")
                    || column && value.toLowerCase(Locale.ROOT).contains("follow_status");
                if(allowed) {
                    if(value.length()>4096)throw new AssertionError("Static schema fragment exceeded");
                    staticContractLine("STATIC_SCHEMA "+signature(m)+" address="+address+" value="+value.replace("\r"," ").replace("\n"," "));
                }
            }
            address+=i.getCodeUnits();
        }
    }
    static boolean nextType(ClassDef c) {
        String t=c.getType();
        if(t.equals("LX/0C2s;") || c.getInterfaces().contains("LX/0C2s;") || t.equals("LX/0Esm;") || t.equals("Lcom/bytedance/im/core/conversation/core/model/Conversation;"))return true;
        if(focusedClass(c))return true;
        if(boundSessionType(c) || boundOwnerType(c) || terminalType(c) || terminalDeepType(c) || terminalOwnerType(c))return true;
        if(Set.of("LX/0NYL;","LX/0pwY;","LX/0E6H;","LX/0DNd;","LX/0O3j;","LX/0NVA;","LX/0NVk;","Lcom/ss/android/ugc/aweme/im/contacts/impl/bytesync/IMContactInitTask;").contains(t) || c.getInterfaces().contains("LX/0pwY;") || c.getInterfaces().contains("LX/0DNd;"))return true;
        if(Set.of("LX/0GMl;","LX/0GTc;","LX/0atV;","LX/0E6L;","LX/1SiY;","LX/0DCj;","LX/0DK2;","LX/0NV8;","LX/0NVi;","LX/0a38;","LX/1N1n;","LX/1N1o;","LX/1N1y;").contains(t) || c.getInterfaces().contains("LX/0GTc;") || c.getInterfaces().contains("LX/1SiY;") || c.getInterfaces().contains("Lcom/ss/android/ugc/aweme/im/sticker/api/IMStickerApi;"))return true;
        if(Set.of("LX/051v;","LX/0NPx;","LX/0CCl;","LX/0ata;","LX/1N2N;","LX/0atk;","LX/1N2i;","LX/0Gf7;").contains(t) || c.getInterfaces().contains("LX/051v;") || c.getInterfaces().contains("Lcom/ss/android/ugc/aweme/im/contacts/api/IMContactApi;"))return true;
        if(Set.of("LX/0GbQ;","LX/0Cau;","LX/0DI7;","LX/1AOG;","LX/0Gft;","Lcom/ss/android/ugc/aweme/im/sticker/impl/ui/StickerGridAdapter;","Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMUser;").contains(t))return true;
        return Set.of("Lkotlin/jvm/internal/AwS611S0100000_23_I1;","LX/0DMg;","Lcom/ss/android/ugc/aweme/im/contacts/impl/data/base/IMContactDatabase;","LX/0G9U;","LX/0DOP;","LX/1ANy;","LX/0G9T;","LX/0G9i;","LX/0FkB;","LX/05lU;","LX/04KS;").contains(t) || c.getInterfaces().contains("LX/0DOP;")
            || c.getInterfaces().contains("LX/0G9i;") || c.getInterfaces().contains("LX/04KS;");
    }
    static boolean nextMethod(ClassDef c, Method m) {
        String t=c.getType(),n=m.getName();
        if((t.equals("LX/0C2s;") || c.getInterfaces().contains("LX/0C2s;")) && n.equals("LJJJLZIJ"))return true;
        if(t.equals("LX/0BiM;") && n.equals("LIZIZ"))return true;
        if(t.equals("LX/0Esm;") && n.equals("LJI") && signature(m).endsWith("(Ljava/lang/String;)J"))return true;
        if(t.equals("Lcom/bytedance/im/core/conversation/core/model/Conversation;") && Set.of("getConversationId","isGroupChat","isThread","isTemp","getMemberIds").contains(n))return true;
        if(focusedMethod(c,m))return true;
        if(boundSessionMethod(c,m) || boundOwnerMethod(c,m) || terminalMethod(c,m) || terminalDeepMethod(c,m) || terminalOwnerMethod(c,m))return true;
        // 88478 actual builder/DAO and precise callback invoke sites.
        if(t.equals("LX/0NYL;") && n.equals("LIZ"))return true;
        if((t.equals("LX/0pwY;") || c.getInterfaces().contains("LX/0pwY;")) && Set.of("<init>","<clinit>","LIZIZ","LJIIJ","LIZ").contains(n))return true;
        if(Set.of("LX/0E6H;","LX/0O3j;","LX/0NVA;","LX/0NVk;","Lcom/ss/android/ugc/aweme/im/contacts/impl/bytesync/IMContactInitTask;").contains(t))return true;
        if(t.equals("LX/0GMl;") && n.equals("LIZ"))return true;
        if((t.equals("LX/0DNd;") || c.getInterfaces().contains("LX/0DNd;")) && Set.of("<init>","LJIIIZ").contains(n))return true;
        if(t.equals("LX/0536;") && Set.of("LJI","LJII","LJIJI","LJIJJLI").contains(n))return true;
        MethodImplementation callbackBody=m.getImplementation();
        if(callbackBody!=null)for(Instruction i:callbackBody.getInstructions())for(Reference r:operands(i))
            if(r instanceof MethodReference x && (x.getDefiningClass().equals("LX/0E6L;") && Set.of("LIZ","LIZLLL","LJ","LJFF").contains(x.getName()) || x.getDefiningClass().equals("LX/0E6H;") && Set.of("LIZIZ","LJIIIIZZ").contains(x.getName())))return true;

        // 88478: exact direct providers/callbacks and inbox view construction.
        if(t.equals("LX/0GMl;") && n.equals("LIZIZ"))return true;
        if((t.equals("LX/0GTc;") || c.getInterfaces().contains("LX/0GTc;")) && Set.of("LJFF","<init>","<clinit>").contains(n))return true;
        if(Set.of("LX/0atV;","LX/0E6L;","LX/0DCj;","LX/0DK2;","LX/0NV8;","LX/0NVi;","LX/0a38;","LX/1N1n;","LX/1N1o;","LX/1N1y;").contains(t))return true;
        if((t.equals("LX/1SiY;") || c.getInterfaces().contains("LX/1SiY;")) && Set.of("LJIJI","<init>","<clinit>").contains(n))return true;
        if((t.equals("Lcom/ss/android/ugc/aweme/im/sticker/api/IMStickerApi;") || c.getInterfaces().contains("Lcom/ss/android/ugc/aweme/im/sticker/api/IMStickerApi;")) && n.equals("getImStickerMessageService"))return true;
        if(t.equals("LX/0CCl;") && Set.of("unloadLocked","onDataLoad","onDataUnload").contains(n))return true;
        if(t.equals("Lcom/ss/android/ugc/aweme/im/contacts/impl/IMContactImpl;") && n.equals("<init>"))return true;

        // Exact completeness, independent callback, send consumer, and inbox lifecycle next hops.
        if(t.equals("LX/051v;") || c.getInterfaces().contains("LX/051v;")) {
            if(Set.of("LJFF","<init>","<clinit>").contains(n))return true;
        }
        if(c.getInterfaces().contains("Lcom/ss/android/ugc/aweme/im/contacts/api/IMContactApi;") && n.equals("LIZJ"))return true;
        if(t.equals("LX/0NPx;") && n.equals("<clinit>"))return true;
        if(t.equals("LX/0CCl;") && Set.of("getUserScopeObject","<init>").contains(n))return true;
        if(Set.of("LX/0ata;","LX/0atk;","LX/1N2i;","LX/0Gf7;").contains(t))return true;
        if(t.equals("LX/1N2N;") && Set.of("LLLI","<init>","LLLIIII").contains(n))return true;
        if(Set.of("Lcom/ss/android/ugc/aweme/inbox/v2/InboxFragmentV2;","Lcom/ss/android/ugc/aweme/inbox/BaseInboxFragment;","Lcom/ss/android/ugc/aweme/im/chatlist/impl/ui/MessageInboxWidget;").contains(t)
            && Set.of("onCreateView","onViewCreated","onResume","onPause","onDestroyView","onHiddenChanged","getView").contains(n))return true;
        // 88477 bounded next hops: completeness/relationship, replacement selection callback,
        // account reset, and exact queued-send flow readers. Never run host methods.
        if(Set.of("LX/0GbQ;","LX/0Cau;","LX/0DI7;").contains(t) &&
                Set.of("getAllFriends","getData","LJIJJLI").contains(n))return true;
        if(t.equals("Lcom/ss/android/ugc/aweme/im/contacts/api/model/IMUser;") && n.equals("getRelationship"))return true;
        if(t.equals("Lcom/ss/android/ugc/aweme/im/sticker/impl/ui/StickerGridAdapter;"))return true;
        if(t.equals("LX/1AOG;"))return true;
        if(t.equals("LX/0Gft;") && n.equals("C0"))return true;
        if(t.equals("LX/0a2v;") && n.equals("LIZIZ"))return true;
        if(t.equals("LX/0DMg;") && Set.of("LIZ","LIZJ","LIZIZ").contains(n))return true;
        if(Set.of("LX/1LeH;","LX/0rOn;","LX/0rPD;","LX/0rQ5;","LX/0rQ8;","LX/0rUC;","LX/0rRQ;","LX/0rSh;","LX/0EG6;","LX/0atZ;","LX/1AFV;").contains(t))return true;
        if(t.equals("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/input/sendmsg/SendMessageVM;") && Set.of("n41","<init>").contains(n))return true;
        if(t.equals("Lcom/ss/android/ugc/aweme/im/contacts/impl/data/base/IMContactDatabase;") && n.equals("LJFF"))return true;
        if(t.equals("Lkotlin/jvm/internal/AwS611S0100000_23_I1;")){
            if(n.equals("invoke$23") || n.equals("invoke") || n.equals("<init>") && signature(m).contains("Lcom/ss/android/ugc/aweme/im/quickchat/ui/assem/IMQuickMessagePanelContainerAssem;"))return true;
            MethodImplementation body=m.getImplementation();
            if(body!=null)for(Instruction i:body.getInstructions())for(Reference r:operands(i)){
                if(r instanceof MethodReference x && x.getDefiningClass().equals("Lcom/ss/android/ugc/aweme/im/quickchat/ui/assem/IMQuickMessagePanelContainerAssem;"))return true;
                if(r instanceof FieldReference x && x.getDefiningClass().equals("Lcom/ss/android/ugc/aweme/im/quickchat/ui/assem/IMQuickMessagePanelContainerAssem;"))return true;
            }
        }

        if(Set.of("LX/0G9U;","LX/0DOP;","LX/1ANy;","LX/0G9T;","LX/0G9i;").contains(t))return true;
        if(c.getInterfaces().contains("LX/0DOP;") && n.equals("LIZLLL") && signature(m).endsWith("(IILjava/util/List;)Ljava/util/List;"))return true;
        if(c.getInterfaces().contains("LX/0G9i;") && Set.of("<init>","<clinit>","LIZLLL").contains(n))return true;
        if(c.getInterfaces().contains("LX/04KS;") && (n.equals("<init>") || n.toLowerCase(Locale.ROOT).contains("user") || m.getReturnType().toString().equals("Ljava/lang/String;")))return true;
        if(t.equals("LX/05lU;") && Set.of("<clinit>","LJ").contains(n))return true;
        MethodImplementation b=m.getImplementation();
        if(b==null)return false;
        for(Instruction i:b.getInstructions())for(Reference r:operands(i)){
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/1AOG;") && x.getName().equals("Ut"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/input/sendmsg/SendMessageVM;") && x.getName().equals("LLJJL") && x.getType().equals("LX/03dG;"))return true;
            if(r instanceof FieldReference x && (i.getOpcode().name().startsWith("SPUT") || i.getOpcode().name().startsWith("IPUT"))){
                if(x.getDefiningClass().equals("LX/0G9T;") && x.getName().equals("LIZ"))return true;
                if(x.getDefiningClass().equals("Lcom/ss/android/ugc/aweme/im/contacts/impl/data/base/IMContactDatabase;") && Set.of("LLJJIJI","LLJJIJIIJIL").contains(x.getName()))return true;
            }

            if(r instanceof TypeReference x && x.getType().equals("LX/1ANy;"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/1ANy;"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/1ANy;"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/03Qr;") && x.getName().equals("LIZIZ"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/0IeH;") && Set.of("LLJJJIL","LLJJJJ").contains(x.getName()))return true;
            if(r instanceof TypeReference x && Set.of("LX/1LeH;","LX/1AFV;").contains(x.getType()))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/1AFV;"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/1AFV;"))return true;
            if(r instanceof MethodReference x && x.getDefiningClass().equals("LX/1LeH;"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/1LeH;"))return true;
            if(r instanceof FieldReference x && x.getDefiningClass().equals("LX/05lU;") && Set.of("LLJJJJ","LLJJJ","LLJJL").contains(x.getName()) && (i.getOpcode().name().startsWith("SPUT") || i.getOpcode().name().startsWith("IPUT")))return true;
        }
        return false;
    }
    boolean hot(ClassDef c, Method m) {
        if(nextMethod(c,m))return true;
        String type=c.getType(), name=m.getName();
        if (Set.of("LX/0aaL;","LX/0IeH;","LX/04KS;","LX/03Qr;","LX/04KC;","LX/0Fk8;","LX/0GMU;","LX/0EG6;","LX/052v;","Lcom/ss/android/ugc/aweme/im/contacts/api/IMContactApi;","Lcom/ss/android/ugc/aweme/newselector/template/streak/IMSelectConvContentTabDataSourceProtocolFactory;").contains(type)) return true;
        if(type.equals("LX/04Dl;") && name.equals("LIZ")) return true;
        if(type.equals("LX/05lU;") && Set.of("LIZJ","LIZLLL","LJII").contains(name)) return true;
        if(c.getInterfaces().contains("LX/0Fk8;") && name.equals("LIZLLL")) return true;
        for(CharSequence p:m.getParameterTypes()) if(p.toString().equals("LX/0IeH;")) return true;
        MethodImplementation body=m.getImplementation();
        if(body!=null) for(Instruction i:body.getInstructions()) for(Reference r:operands(i))
            if(r instanceof MethodReference ref && ref.getDefiningClass().equals("LX/03Eo;") && ref.getName().equals("C0")) return true;
        if (Set.of("LX/0JD2;","LX/0F89;","LX/0F8P;","LX/04Do;","LX/0a34;","LX/0a37;","LX/0atq;","Lcom/ss/android/ugc/aweme/im/sticker/api/viewmodel/IMStickerPanelEventViewModel;","Lcom/ss/android/ugc/aweme/im/streak/impl/datasource/StreakServerDataSource;").contains(type)) return true;
        for (CharSequence parameter:m.getParameterTypes()) if (parameter.toString().equals("LX/0atq;")) return true;
        if (type.equals("Lcom/ss/android/ugc/aweme/im/streak/impl/StreakService;"))
            return Set.of("K3","L3","S2","T2","I3","P2","A3","LIZLLL","j3","d3").contains(name);
        if (type.equals("Lcom/ss/android/ugc/aweme/im/streak/impl/psp/StreakPSPContextProvider;"))
            return Set.of("LIZ","LIZJ","LJFF","LIZIZ").contains(name);
        if (Set.of("LX/0JC5;","LX/0F87;","LX/0FNh;","LX/0JCw;","LX/1AGN;","LX/1N1S;").contains(type)) return true;
        if(type.equals("LX/0a2v;") && Set.of("<init>","loadMoreFavouriteStickers","refreshFavouriteStickers").contains(name)) return true;
        if (Set.of("LX/0HfY;","LX/0HiW;","LX/0a2v;","Lcom/ss/android/ugc/aweme/AccountUserService;").contains(type))
            return Set.of("getFavouriteStickersFlow","getFavouriteSticker","getCurUserId","isLogin","LJIIZILJ","LJJIII").contains(name);
        if (Set.of("LX/0HfX;","LX/1N25;","LX/1N26;","LX/0FNX;","LX/03Eo;","LX/04vm;").contains(type))
            return !name.equals("<clinit>");
        return type.equals("Lcom/ss/android/ugc/aweme/im/sticker/basic/panel/BasicFavouriteStickerPageCell;");
    }
    void exactMethod(ClassDef c, Method m) {
        if (!hot(c,m)) return;
        exactMethods++;
        String sig=signature(m);
        MethodImplementation b=m.getImplementation();
        exactLine("EXACT_BEGIN "+sig+" flags="+m.getAccessFlags()+" registers="+(b==null?0:b.getRegisterCount()));
        int index=0,address=0;
        if (b!=null) for (Instruction i:b.getInstructions()) {
            StringBuilder d=new StringBuilder();
            if(i instanceof OneRegisterInstruction x)d.append(" A=").append(x.getRegisterA());
            if(i instanceof TwoRegisterInstruction x)d.append(" B=").append(x.getRegisterB());
            if(i instanceof ThreeRegisterInstruction x)d.append(" C=").append(x.getRegisterC());
            if(i instanceof FiveRegisterInstruction x)d.append(" n=").append(x.getRegisterCount()).append(" CDEFG=").append(List.of(x.getRegisterC(),x.getRegisterD(),x.getRegisterE(),x.getRegisterF(),x.getRegisterG()));
            if(i instanceof RegisterRangeInstruction x)d.append(" n=").append(x.getRegisterCount()).append(" start=").append(x.getStartRegister());
            if(i instanceof WideLiteralInstruction x)d.append(" literal=").append(x.getWideLiteral());
            if(i instanceof OffsetInstruction x)d.append(" offset=").append(x.getCodeOffset()).append(" target=").append(address+x.getCodeOffset());
            if(i instanceof SwitchPayload x)for(SwitchElement e:x.getSwitchElements())d.append(" switchKey=").append(e.getKey()).append(" relativeTarget=").append(e.getOffset());
            for(Reference r:operands(i)) {
                if(r instanceof StringReference x){
                    String value=x.getString();
                    boolean dao=c.getInterfaces().contains("LX/0DOP;") && m.getName().equals("LIZLLL") && sig.endsWith("(IILjava/util/List;)Ljava/util/List;");
                    if((dao || c.getType().equals("LX/0DMg;") && m.getName().equals("LIZIZ")) && value.length()<=4096)d.append(" staticSql=").append(value.replace("\r"," ").replace("\n"," "));
                    else d.append(" string=<redacted>");
                }
                else if(r instanceof MethodReference x)d.append(" ref=").append(signature(x));
                else if(r instanceof FieldReference x)d.append(" ref=").append(x.getDefiningClass()).append("->").append(x.getName()).append(":").append(x.getType());
                else if(r instanceof TypeReference x)d.append(" ref=").append(x.getType());
                else d.append(" ref=<other>");
            }
            exactLine("EXACT_INSN "+index+" address="+address+" units="+i.getCodeUnits()+" opcode="+i.getOpcode().name()+d);
            index++; address+=i.getCodeUnits();
        }
        if(b!=null)for(TryBlock<? extends ExceptionHandler> t:b.getTryBlocks()) {
            exactLine("EXACT_TRY start="+t.getStartCodeAddress()+" units="+t.getCodeUnitCount());
            for(ExceptionHandler e:t.getExceptionHandlers())exactLine("EXACT_CATCH type="+e.getExceptionType()+" address="+e.getHandlerCodeAddress());
        }
        exactLine("EXACT_END "+sig+" instructions="+index+" codeUnits="+address);
    }
    long methods, classes, instructions, references, stringReferences, fields;
    final Bucket[] buckets = new Bucket[ROLES.length];
    final Bucket closure = new Bucket();
    final Bucket[] closureRoles = new Bucket[ROLES.length];
    final Set<String> retained = new HashSet<>();
    final List<String> rounds = new ArrayList<>();
    static Node inspect(ClassDef c, Method m, boolean classify, Map<String, Integer> callersOf) {
        Node n = new Node();
        // A descriptor is an exact selector, not display metadata. Long generated
        // host signatures must not be clipped or reject unrelated scan entries.
        // signature() still enforces its independent 4096-character safety cap.
        n.key = signature(m); n.signature = n.key;
        n.flags = m.getAccessFlags(); n.parent = clip(c.getSuperclass());
        if (c.getSuperclass() != null) n.metadataCharsOmitted += Math.max(0, c.getSuperclass().length() - SIG_MAX);
        for (String s : c.getInterfaces()) {
            if (n.interfaces.size() < HIERARCHY_KEEP) {
                n.interfaces.add(clip(s)); n.metadataCharsOmitted += Math.max(0, s.length() - SIG_MAX);
            } else n.interfaceOmissions++;
        }
        boolean[] words = new boolean[WORDS.length];
        if (classify) { observe(words, n.key); observe(words, String.valueOf(c.getSuperclass()));
            for (String s : c.getInterfaces()) observe(words, s);
            for (Field f : c.getFields()) {
                observe(words, f.getName()); observe(words, f.getType());
            }
            n.declarationMask = signals(vocabulary(words));
        }
        MethodImplementation body = m.getImplementation();
        if (body == null) { n.mask = n.declarationMask; return n; }
        n.registers = body.getRegisterCount();
        int offset = 0;
        for (Instruction instruction : body.getInstructions()) {
            if (++n.instructions > 2_000_000) throw new AssertionError("Per-method instruction bound");
            for (Reference ref : operands(instruction)) {
                n.references++;
                if (classify) {
                    if (ref instanceof StringReference s) observe(words, s.getString());
                    else if (ref instanceof MethodReference r) observe(words, signature(r));
                    else if (ref instanceof FieldReference r) observe(words, r.getDefiningClass() + "->" + r.getName() + ":" + r.getType());
                    else if (ref instanceof TypeReference r) observe(words, r.getType());
                }
                if (ref instanceof MethodReference r && instruction.getOpcode().name().startsWith("INVOKE_") && callersOf != null && callersOf.containsKey(signature(r))) {
                    int mask = callersOf.get(signature(r)); n.closureMask |= mask; n.inboundRefs++;
                    if (n.inbound.size() < EDGE_KEEP) n.inbound.add(new Edge(signature(r), mask));
                }
            }
            offset += instruction.getCodeUnits();
        }
        if (classify) n.mask = signals(vocabulary(words));
        return n;
    }
    static void details(Node n, Method m) {
        MethodImplementation body = m.getImplementation();
        if (body == null) return;
        int offset = 0;
        for (Instruction i : body.getInstructions()) {
            for (Reference r : operands(i)) {
                String value, call = null;
                if (r instanceof MethodReference x) {
                    value = signature(x);
                    if (i.getOpcode().name().startsWith("INVOKE_")) {
                        call = value; n.invocations++;
                        if (n.calls.size() < CALL_KEEP) { n.calls.add(call); n.metadataCharsOmitted += Math.max(0, call.length()-SIG_MAX); }
                    }
                } else if (r instanceof FieldReference x) {
                    value = x.getDefiningClass() + "->" + x.getName() + ":" + x.getType();
                } else if (r instanceof TypeReference x) value = x.getType();
                else if (r instanceof StringReference x) {
                    n.stringReferences++; // Never retain/output literal text, even SDK strings.
                    value = "<string-redacted>";
                } else value = "<non-member-reference-redacted>";
                boolean evidence = signals(value) != 0;
                if (r instanceof StringReference x) evidence = signals(x.getString()) != 0;
                if (n.refs.size() == REF_KEEP && evidence) {
                    for (int j = n.refs.size()-1; j >= 0; j--) if (!n.refs.get(j).evidence()) { n.refs.remove(j); break; }
                }
                if (n.refs.size() < REF_KEEP) {
                    n.refs.add(new Ref(offset, i.getOpcode().name(), clip(value), call == null ? null : clip(call), evidence, Math.max(0, value.length()-SIG_MAX)));
                }
            }
            offset += i.getCodeUnits();
        }
    }
    static List<Reference> operands(Instruction i) {
        if (i instanceof DualReferenceInstruction d) return List.of(d.getReference(), d.getReference2());
        if (i instanceof ReferenceInstruction r) return List.of(r.getReference());
        return List.of();
    }
    void scan(List<String> paths) throws Exception {
        for (int i = 0; i < buckets.length; i++) { buckets[i] = new Bucket(); closureRoles[i] = new Bucket(); }
        HostDexIndex.visit(paths, c -> {
            if (++classes > 500_000) throw new AssertionError("Class bound exceeded; no complete report");
            target(c);
            for (Method m : c.getMethods()) { staticContract(c,m); exactMethod(c,m); }
            for (Field ignored : c.getFields()) fields++;
            for (Method m : c.getMethods()) {
                if (++methods > 5_000_000) throw new AssertionError("Method bound exceeded; no complete report");
                Node n = inspect(c, m, true, null);
                if ((n.mask & 1) != 0) n.mask |= 4; // Review all streak methods for ACK-vs-state ambiguity.
                instructions += n.instructions; references += n.references;
                if (instructions > MAX_INSNS) throw new AssertionError("Instruction bound exceeded; no complete report");
                boolean keep = false;
                for (int i = 0; i < buckets.length; i++) {
                    if ((n.mask & (1 << i)) != 0 && buckets[i].kept.size() < KEEP) keep = true;
                }
                if (keep) { details(n, m); retained.add(n.key); }
                for (int i = 0; i < buckets.length; i++)
                    if ((n.mask & (1 << i)) != 0) buckets[i].add(n, KEEP);
            }
        });
        System.out.println("Primary static scan complete: classes=" + classes + " methods=" + methods);
        for (int depth = 1; depth <= DEPTH; depth++) {
            System.out.println("Starting closure depth " + depth); expand(paths, depth);
        }
    }
    List<Node> allKept() {
        Map<String, Node> result = new LinkedHashMap<>();
        for (Bucket b : buckets) for (Node n : b.kept) result.put(n.key, n);
        for (Node n : closure.kept) result.put(n.key, n);
        return new ArrayList<>(result.values());
    }
    void expand(List<String> paths, int depth) throws Exception {
        Set<String> frozen = Set.copyOf(retained);
        Map<String, Integer> roles = new HashMap<>(), targets = new TreeMap<>();
        long callRefs = 0, keptCalls = 0;
        for (Node n : allKept()) {
            int mask = n.mask | n.closureMask;
            roles.merge(n.key, mask, (a, b) -> a | b);
            for (String call : n.calls) targets.merge(call, mask, (a, b) -> a | b);
            callRefs += n.invocations; keptCalls += n.calls.size();
        }
        Set<String> defined = new HashSet<>();
        long[] count = {0, 0, 0, 0, 0};
        HostDexIndex.visit(paths, c -> {
            for (Method m : c.getMethods()) {
                String key = signature(m);
                if (targets.containsKey(key)) { defined.add(key); count[2]++; }
                Node n = inspect(c, m, false, roles);
                count[4] += n.instructions;
                if (count[4] > MAX_INSNS) throw new AssertionError("Closure instruction bound exceeded");
                if (n.closureMask != 0) count[1]++;
                n.closureMask |= targets.getOrDefault(key, 0);
                if (n.closureMask == 0 || frozen.contains(key)) continue;
                count[0]++; closure.count++;
                boolean keep = false;
                for (int i = 0; i < ROLES.length; i++)
                    if ((n.closureMask & (1 << i)) != 0 && closureRoles[i].kept.size() < CLOSURE_PER_ROLE) keep = true;
                if (keep) {
                    details(n, m); closure.kept.add(n); retained.add(key); count[3]++;
                }
                for (int i = 0; i < ROLES.length; i++)
                    if ((n.closureMask & (1 << i)) != 0) closureRoles[i].add(n, CLOSURE_PER_ROLE);
            }
        });
        if (closure.kept.size() > CLOSURE_KEEP) throw new AssertionError("Closure retention bound");
        rounds.add("depth=" + depth + " unionNewCandidates=" + count[0] + " callerMethods=" + count[1] +
            " referencedDefinitions=" + count[2] + " retained=" + count[3] + " omitted=" + (count[0]-count[3]) +
            " selectedCallRefs=" + keptCalls + " omittedCallRefs=" + (callRefs-keptCalls) +
            " distinctCallTargets=" + targets.size() + " unresolvedOrExternalTargets=" + (targets.size()-defined.size()) +
            " visitedInstructions=" + count[4]);
    }
    static int verifyArchive(Path sample) throws Exception {
        assertTrue("Exact sample required; never skipped", Files.isRegularFile(sample));
        assertEquals("Wrong sample size", SAMPLE_BYTES, Files.size(sample));
        int dex = 0; long total = 0;
        Set<String> names = new HashSet<>();
        try (ZipFile z = new ZipFile(sample.toFile())) {
            var entries = z.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (!e.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex")) continue;
                assertTrue("Duplicate DEX", names.add(e.getName()));
                assertTrue("DEX count bound", ++dex <= 128);
                assertTrue("DEX byte bound", e.getSize() >= 112 && e.getSize() <= 256L * 1024 * 1024);
                total += e.getSize(); assertTrue("Aggregate DEX byte bound", total <= 2L * 1024 * 1024 * 1024);
            }
        }
        assertTrue("No DEX", dex > 0);
        assertEquals("Wrong HostDexIndex code identity (not APK SHA256)", IDENTITY,
            HostDexIndex.identity(List.of(sample.toString())));
        return dex;
    }
    static final class Report implements AutoCloseable {
        final OutputStream out;
        long bytes;
        Report(Path path) throws Exception {
            Files.createDirectories(path.getParent());
            out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW);
        }
        void line(String s) throws Exception {
            String safe = s.replace("\r", "<CR>").replace("\n", "<LF>").replace("\t", "<TAB>");
            byte[] b = (safe + "\n").getBytes(StandardCharsets.UTF_8);
            if (bytes + b.length > MAX_REPORT) throw new AssertionError("Report exceeds 8 MiB; incomplete report not published");
            out.write(b); bytes += b.length;
        }
        public void close() throws IOException { out.close(); }
    }
    static void emitNode(Report r, Node n) throws Exception {
        r.line("METHOD " + n.signature + " flags=" + n.flags + " declarationMask=" + n.declarationMask +
            " evidenceMask=" + n.mask + " closureRoleMask=" + n.closureMask + " registers=" + n.registers + " instructions=" + n.instructions +
            " instructionRefs=" + n.references + " refsShown=" + n.refs.size() +
            " refsOmitted=" + (n.references-n.refs.size()) + " stringRefsRedacted=" + n.stringReferences +
            " invokeRefs=" + n.invocations + " closureCallsKept=" + n.calls.size() +
            " closureCallRefsOmitted=" + (n.invocations-n.calls.size()));
        r.line("  SUPER " + n.parent + " INTERFACES " + n.interfaces + " interfacesOmitted=" + n.interfaceOmissions +
            " displayedMetadataCharsOmitted=" + (n.metadataCharsOmitted + n.refs.stream().mapToLong(Ref::charsOmitted).sum()));
        List<Ref> ordered = new ArrayList<>(n.refs); ordered.sort(Comparator.comparingInt(Ref::offset));
        for (Ref ref : ordered) r.line("  REF codeUnitOffset=" + ref.offset() + " opcode=" + ref.opcode() + " " + ref.value());
        for (String call : n.calls) r.line("  CLOSURE_INVOKE_TARGET " + clip(call));
        r.line("  CALLER_EVIDENCE refs=" + n.inboundRefs + " shown=" + n.inbound.size() + " omitted=" + (n.inboundRefs-n.inbound.size()));
        for (Edge e : n.inbound) r.line("  REFERENCES_RETAINED_METHOD roles=" + e.mask() + " target=" + clip(e.target()) + " charsOmitted=" + Math.max(0,e.target().length()-SIG_MAX));
    }
    void report(Path path, int dexCount) throws Exception {
        try (Report r = new Report(path)) {
            r.line("TOKI STREAK OFFLINE DISCOVERY v1 -- CANDIDATES ONLY; ZERO HOST EXECUTION");
            r.line("sampleBytes=" + SAMPLE_BYTES + " codeIdentity=" + IDENTITY + " dex=" + dexCount);
            r.line("completePrimaryScan=true classes=" + classes + " fields=" + fields + " methods=" + methods +
                " instructions=" + instructions + " instructionRefs=" + references);
            r.line("Limits: report<=8388608 bytes; roleKeep=24; closureKeep=72 (8 per role); depth=2; refsPerMethod=8; callRefsPerMethod=6; inboundEdgesPerMethod=4");
            r.line("Mask legend: 1 streak; 2 state-update; 4 ACK; 8 friend; 16 sticker-selection; 32 sticker-send; 64 inbox; 128 account-provider; 256 account-callback.");
            r.line("Counts are method-definition matches across ALL sample DEX, not first N hits. Roles overlap; counts are not summed as unique.");
            r.line("Role predicates combine declaration/field-type/instruction member vocabulary and redacted literal vocabulary. No annotation/static field values read.");
            r.line("Names/strings/refs suggest candidates only; NEVER prove behavior. Obfuscated-only or other vocabularies may be missed; semantic coverage unknown.");
            r.line("Instruction refs prioritize lexical hints within the cap, then show code-unit offsets/opcodes only, NOT register/data-flow proof. Non-reference instructions not dumped. Literal strings redacted except <=4096-char static SQL schema fragments in exact 0DOP DAO query.");
            r.line("No APK/DEX/source artifacts, account/friend/message values, runtime inspection, reflection, network calls, hooks or sends produced by this test.");
            r.line("streak-state/state-update-not-ack/send-ack-not-state are separate search buckets (ACK also includes every streak candidate), NOT mutually exclusive or confirmed state-vs-ACK contracts.");
            r.line("confirmed-friend-candidates does NOT prove mutual/confirmed friendship, exclude groups or ordinary friends; requires relation flag and recipient-filter data flow review.");
            r.line("favorite-sticker-selection vs sticker-send-boundary requires selection persistence/payload and explicit-user-click call-chain review; no auto-send implemented.");
            r.line("inbox-lifecycle-anchor requires attach/detach/visibility and anchor ownership review; account-provider/account-callback requires stable ID/switch callback ordering review.");
            r.line("Closure: every method scanned per round for callers of retained signatures; outgoing targets limited to stored first 6 invoke refs. Polymorphic dispatch not resolved.");
            r.line("TARGET_INVENTORY namedClasses=" + targetedClasses + " fields=" + targetedFields + " methods=" + targetedMethods + " retainedLines=" + targeted.size() + " omittedLines=" + targetedOmissions + " bytes=" + targetedBytes);
            for (String line : targeted) r.line(line);
            r.line("TARGET_INVENTORY_END");
            r.line("FOCUSED_SELECTOR owner=0pNs+0pOM+DefaultIMClientProcessor+0Blq+0BTF; completion=0pAB+0CBk+existing-0aCT; sticker=0Hic+0Hib+StickerItem+0HfW.LJI; priorExactPreserved=true hostExecution=false");
            r.line("EXACT_INVENTORY methods="+exactMethods+" lines="+exact.size()+" bytes="+exactBytes+" omitted=0");
            for(String line:exact)r.line(line);
            r.line("EXACT_INVENTORY_END");
            r.line("STATIC_CONTRACT_BEGIN bytes="+staticContractBytes+"; fixed schema fragments only; incomplete predicates remain unknown");
            for(String line:staticContract)r.line(line);
            r.line("STATIC_CONTRACT_END");
            for (int i = 0; i < buckets.length; i++) {
                Bucket b = buckets[i];
                r.line("ROLE " + ROLES[i] + " fullCandidates=" + b.count + " retained=" + b.kept.size() +
                    " omitted=" + (b.count-b.kept.size()) + " signaturesTruncated=" +
                    b.kept.stream().filter(n -> !n.key.equals(n.signature)).count());
                for (Node n : b.kept) emitNode(r, n);
            }
            r.line("CLOSURE unionCandidateOccurrences=" + closure.count + " retained=" + closure.kept.size() +
                " omittedOccurrences=" + (closure.count-closure.kept.size()) + " rounds=" + DEPTH +
                " deeperCandidatesNotScanned=unknown (depth bound; not zero)");
            for (int i = 0; i < ROLES.length; i++) r.line("CLOSURE_ROLE " + ROLES[i] +
                " candidateOccurrences=" + closureRoles[i].count + " retained=" + closureRoles[i].kept.size() +
                " omittedOccurrences=" + (closureRoles[i].count-closureRoles[i].kept.size()));
            for (String round : rounds) r.line("ROUND " + round);
            for (Node n : closure.kept) emitNode(r, n);
            r.line("END complete=true reportWideOmittedLines=0; per-bucket/per-method omissions above; no claim of complete semantic closure.");
        }
    }
    @Test(timeout = 1_200_000L)
    public void discoverReadOnlyStreakHostCandidates() throws Exception {
        Path dir = Path.of("build/reports/streak-discovery");
        Files.createDirectories(dir);
        Path tmp = dir.resolve("report.partial"), done = dir.resolve("report.txt");
        Files.deleteIfExists(tmp); Files.deleteIfExists(done);
        Path sample = Path.of(System.getProperty("toki.streak.sample",
            "../validation/feed/tiktok-global-48.0.2.apk"));
        int dex = verifyArchive(sample);
        scan(List.of(sample.toString()));
        try {
            report(tmp, dex);
            assertTrue("Report byte cap", Files.size(tmp) <= MAX_REPORT);
            Files.move(tmp, done, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception | AssertionError e) {
            Files.deleteIfExists(tmp); Files.deleteIfExists(done); throw e;
        }
        System.out.println("Read-only candidate report: build/reports/streak-discovery/report.txt; bytes=" + Files.size(done));
    }
}
