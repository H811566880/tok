package io.github.meiyongai.toki.hook;
import org.junit.*;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;

/** Reports the exact native views/layout IDs adjacent to show_play_count in 48.0.2. */
public class PlayCountDexTest {
 @Test public void locateNativePlayCountIn4802() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  HostDexIndex.visit(paths,c->{String n=c.getType();
   if(!n.equals("Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoVM;"))return;
   System.out.println("PLAY_VM "+n+" SUPER "+c.getSuperclass());
   for(var f:c.getFields())System.out.println("PLAY_VM_FIELD "+f+" flags="+f.getAccessFlags());
   for(var m:c.getMethods())if(m.getName().contains("paramSync2StateAccept")&&m.getImplementation()!=null){
    System.out.println("PLAY_VM_BIND "+m);
    var ins=new ArrayList<Instruction>();
    for (Instruction instruction : m.getImplementation().getInstructions()) ins.add(instruction);
    for(int i=0;i<ins.size();i++){var in=ins.get(i);String ref=in instanceof ReferenceInstruction r?r.getReference().toString():"";String lit=in instanceof NarrowLiteralInstruction l?Integer.toString(l.getNarrowLiteral()):"";
     if(ref.contains("getPlayCount")||ref.contains("getStatistics")||ref.contains("View;->")||ref.contains("show_play_count")||ref.contains("setText")||ref.contains("Lcom/bytedance/tux/input/TuxTextView")||lit.equals("31744")){
      System.out.println("PLAY_VM_INS index="+i+" opcode="+in.getOpcode()+" "+ref+" "+lit);
      for(int j=Math.max(0,i-7);j<Math.min(ins.size(),i+9);j++){var x=ins.get(j);if(x instanceof ReferenceInstruction r)System.out.println("  NEAR "+j+" "+x.getOpcode()+" "+r.getReference());else System.out.println("  NEAR "+j+" "+x.getOpcode());}
     }
    }
   }
  });
 }
}
