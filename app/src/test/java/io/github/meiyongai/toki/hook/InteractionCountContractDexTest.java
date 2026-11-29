package io.github.meiyongai.toki.hook;
import org.junit.*;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.*;
public class InteractionCountContractDexTest {
 @Test public void inspectExactInteractionContracts() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  HostDexIndex.visit(paths,c->{
   String n=c.getType();
   boolean control=n.matches("Lcom/ss/android/ugc/aweme/feed/(assem/(digg/VideoDigg|videocomment/VideoComment|share/VideoShare)|favorite/VideoFavorite)Assem;");
   boolean parent=n.equals("Lcom/bytedance/assem/arch/reused/ReusedUIAssem;")||n.equals("Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;");
   boolean helper=Set.of("LX/0904;","LX/097G;","LX/09Ac;","LX/094t;").contains(n);
   if(!control&&!parent&&!helper)return;
   System.out.println("CONTRACT_TYPE "+n+" SUPER "+c.getSuperclass());
   for(var f:c.getFields()) System.out.println("CONTRACT_FIELD "+f+" flags="+f.getAccessFlags());
   for(var m:c.getMethods()){
    if(!helper&&!Set.of("U1","Rr","bo","getContainerView","getContentView","onViewCreated").contains(m.getName()))continue;
    System.out.println("CONTRACT_METHOD "+m+" flags="+m.getAccessFlags());
    if(m.getImplementation()==null)continue;
    for(var i:m.getImplementation().getInstructions()){
     String reg= i instanceof ThreeRegisterInstruction a ? " v"+a.getRegisterA()+",v"+a.getRegisterB()+",v"+a.getRegisterC():i instanceof TwoRegisterInstruction a?" v"+a.getRegisterA()+",v"+a.getRegisterB():i instanceof OneRegisterInstruction a?" v"+a.getRegisterA():"";
     if(i instanceof ReferenceInstruction a)System.out.println("  "+i.getOpcode()+reg+" "+a.getReference());
     else if(i instanceof NarrowLiteralInstruction a)System.out.println("  "+i.getOpcode()+reg+" "+a.getNarrowLiteral());
    }
   }
  });
 }
}
