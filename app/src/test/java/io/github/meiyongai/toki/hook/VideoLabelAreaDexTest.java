package io.github.meiyongai.toki.hook;

import java.nio.file.Path;
import java.util.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Locks the complete real-host identity/layout/slot/holder contract; no skips. */
public class VideoLabelAreaDexTest {
    private static final String APK = "../validation/feed/tiktok-global-48.0.2.apk";
    private static final String OWNER = "Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;";
    private static final String BASE = "Lcom/ss/android/ugc/aweme/fcpanchor/access/BaseFeedMultiTagAssem;";
    private static final String SLOT = "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;";
    private static List<Method> methods(ClassDef type) {
        List<Method> result = new ArrayList<>(); type.getMethods().forEach(result::add); return result;
    }
    private static Method method(Map<String, Method> all, String sig) {
        assertNotNull("missing exact host method " + sig, all.get(sig)); return all.get(sig);
    }
    private static Set<String> constFindCasts(Method method, int id) {
        assertNotNull(method.toString(), method.getImplementation());
        List<Instruction> code = new ArrayList<>(); method.getImplementation().getInstructions().forEach(code::add);
        Set<String> found = new HashSet<>();
        for (int at=0; at<code.size(); at++) {
            Instruction first=code.get(at);
            if (!(first instanceof NarrowLiteralInstruction lit) || !(first instanceof OneRegisterInstruction reg)
                || !first.getOpcode().name().startsWith("CONST") || lit.getNarrowLiteral()!=id) continue;
            int valueReg=reg.getRegisterA(); boolean foundView=false;
            for (int n=at+1; n<Math.min(code.size(),at+12); n++) {
                Instruction i=code.get(n); String op=i.getOpcode().name();
                if (op.startsWith("IF_") || op.startsWith("GOTO") || op.startsWith("RETURN") || op.equals("THROW")) break;
                if (i instanceof ReferenceInstruction ref && i instanceof FiveRegisterInstruction invoke
                    && op.startsWith("INVOKE") && ref.getReference().toString().equals("Landroid/view/View;->findViewById(I)Landroid/view/View;")
                    && invoke.getRegisterCount()>1 && invoke.getRegisterD()==valueReg) { foundView=true; continue; }
                if (foundView && op.equals("MOVE_RESULT_OBJECT") && i instanceof OneRegisterInstruction out) { valueReg=out.getRegisterA(); continue; }
                if (foundView && op.equals("CHECK_CAST") && i instanceof OneRegisterInstruction cast
                    && cast.getRegisterA()==valueReg && i instanceof ReferenceInstruction ref) {
                    found.add(ref.getReference().toString()); break;
                }
                if (i.getOpcode().setsRegister() && i instanceof OneRegisterInstruction out && out.getRegisterA()==valueReg) break;
            }
        }
        return found;
    }
    @Test public void sampleIdentityAndFullVideoLabelSlotStructureRemainExact() throws Exception {
        List<String> paths=List.of(Path.of(APK).toString());
        assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a", HostDexIndex.identity(paths));
        Map<String,String> parents=new HashMap<>(); Map<String,Map<String,Method>> methodsByClass=new HashMap<>();
        Map<String,Method> all=new HashMap<>();
        HostDexIndex.visit(paths, type -> {
            parents.put(type.getType(),type.getSuperclass());
            Map<String,Method> bySignature=new HashMap<>();
            for (Method m:methods(type)) { String sig=m.toString(); bySignature.put(sig,sig.equals(OWNER+"->contentLayoutId()I") || sig.equals(OWNER+"->onViewCreated(Landroid/view/View;)V") ? m : m); all.put(sig,m); }
            methodsByClass.put(type.getType(),bySignature);
        });
        assertEquals("Lcom/ss/android/ugc/aweme/fcpanchor/access/BaseFeedMultiTagAssem;",parents.get(OWNER));
        assertEquals("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;",parents.get(BASE));
        assertEquals(SLOT,parents.get("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;"));
        Method layout=method(all,OWNER+"->contentLayoutId()I");
        assertNotNull(layout.getImplementation());
        List<Instruction> instructions=new ArrayList<>(); layout.getImplementation().getInstructions().forEach(instructions::add);
        assertEquals("must directly return the verified layout constant",2,instructions.size());
        assertTrue(instructions.get(0) instanceof NarrowLiteralInstruction);
        assertEquals(0x7f0d143b,((NarrowLiteralInstruction)instructions.get(0)).getNarrowLiteral());
        assertEquals("RETURN",instructions.get(1).getOpcode().name().substring(0,6));
        Method created=method(all,OWNER+"->onViewCreated(Landroid/view/View;)V");
        assertEquals(Set.of("LX/0DTE;"),constFindCasts(created,0x7f0a2cf3));
        assertEquals(Set.of("Landroid/widget/FrameLayout;"),constFindCasts(created,0x7f0a2cf4));
        Method getter=method(all,SLOT+"->getContentView()Landroid/view/View;");
        assertTrue((getter.getAccessFlags() & 1)!=0);
        assertEquals(0,getter.getParameterTypes().size());
        assertEquals("Landroid/view/View;",getter.getReturnType());
        method(all,OWNER+"->U1(Ljava/lang/Object;)V");
        method(all,OWNER+"->Vr(Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;)V");
        method(all,OWNER+"->unBind()V");
        method(all,OWNER+"->onDestroyView()V");
        method(all,OWNER+"->onHostDestroy()V");
        assertFalse("never generalize to Story/other makers",all.keySet().stream().anyMatch(s -> s.startsWith("Lcom/ss/android/ugc/aweme/story/feed/immersive/anchor/StoryFeedMultiTagAssem;")));
    }
}
