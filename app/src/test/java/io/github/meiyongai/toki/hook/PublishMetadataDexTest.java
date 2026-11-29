package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction;
public class PublishMetadataDexTest {
 @Test public void requiredHostContract() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue(Files.isRegularFile(apk));
  var methods=new HashSet<String>();
  var secondsCallers=new ArrayList<String>();
  String a="Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;";
  var authorFields=new HashSet<String>();
  var authorCreateWrites=new HashSet<String>();
  var authorCreateIds=new HashSet<Integer>();
  HostDexIndex.visit(List.of(apk.toString()),c->{
   if(c.getType().equals(a)) for(var f:c.getFields()) authorFields.add(f.toString());
   for(var m:c.getMethods()) {
    String sig=m.toString();
    if(c.getType().endsWith("/VideoDescAssem;") || c.getType().endsWith("/VideoItemParams;") || c.getType().endsWith("/Aweme;") || c.getType().equals("Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;")) methods.add(sig);
    if(m.getImplementation()==null)continue;
    boolean time=false, thousand=false, multiply=false;
    for(var i:m.getImplementation().getInstructions()) {
     if(c.getType().equals(a) && m.getName().equals("onViewCreated")) {
      if(i instanceof ReferenceInstruction r && i.getOpcode().name().startsWith("IPUT")) authorCreateWrites.add(r.getReference().toString());
      if(i instanceof org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction l) authorCreateIds.add(l.getNarrowLiteral());
     }
     if(i instanceof ReferenceInstruction r && r.getReference().toString().equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getCreateTime()J"))time=true;
     if(i instanceof WideLiteralInstruction l && l.getWideLiteral()==1000)thousand=true;
     if(i.getOpcode().name().startsWith("MUL_LONG"))multiply=true;
    }
    if(time&&thousand&&multiply)secondsCallers.add(sig);
   }
  });
  String d="Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;->";
  for(String signature:List.of("onViewCreated(Landroid/view/View;)V","U1(Ljava/lang/Object;)V","Rr(Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;)V","onDestroyView()V","onHostDestroy()V")) Assert.assertTrue(signature,methods.contains(d+signature));
  Assert.assertTrue(methods.contains("Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;->getAweme()Lcom/ss/android/ugc/aweme/feed/model/Aweme;"));
  Assert.assertTrue(methods.contains("Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getCreateTime()J"));
  Assert.assertTrue(methods.contains("Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getAid()Ljava/lang/String;"));
  Assert.assertTrue(methods.contains("Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getDesc()Ljava/lang/String;"));
  for(String signature:List.of("Rr(Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;)V","U1(Ljava/lang/Object;)V","bo()Landroid/view/View;","onViewCreated(Landroid/view/View;)V")) Assert.assertTrue(signature,methods.contains(a+"->"+signature));
  String authorLabel=a+"->LLJLL:Lcom/bytedance/tux/input/TuxTextView;";
  Assert.assertTrue("author label has exact TextView-compatible type",authorFields.contains(authorLabel));
  Assert.assertTrue("onViewCreated writes the production author label",authorCreateWrites.contains(authorLabel));
  Assert.assertTrue("verified native author resource anchor",authorCreateIds.contains(2131400082));
  Assert.assertFalse("Expected real host seconds-to-milliseconds callers",secondsCallers.isEmpty());
  System.out.println("SECONDS_TO_MILLIS_CALLERS "+secondsCallers);
 }

 @Test public void inspectPublicationContract() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  HostDexIndex.visit(paths,c->{
   String n=c.getType();
   boolean model=n.equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;");
   boolean desc=n.contains("/desc/VideoDescAssem;");
   boolean author=n.equals("Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;");
   boolean loc=n.equals("Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;") || n.equals("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;");
   if(n.contains("/feed/model/")) for(var f:c.getFields()) for(var a:f.getAnnotations()) for(var e:a.getElements()) {
    String label=e.getValue().toString().toLowerCase(Locale.ROOT);
    if(label.matches(".*(ip_location|publish_location|publish_region|ip_country|ip_city|location_info).*")) System.out.println("LOCATION_CANDIDATE "+f+" "+label);
   }
   if(!model&&!desc&&!loc&&!author) {
    for(var m:c.getMethods()) {
     if(m.getImplementation()==null)continue;
     boolean hit=false;
     for(var i:m.getImplementation().getInstructions()) if(i instanceof ReferenceInstruction r) {
      String ref=r.getReference().toString();
      if(ref.equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;->getCreateTime()J"))hit=true;
     }
     if(hit){System.out.println("TIME_CALLER "+m); for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r)System.out.println("  "+i.getOpcode()+" "+r.getReference()); else if(i instanceof WideLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getWideLiteral());
     else if(author && i.getOpcode().name().startsWith("CONST") && i instanceof org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getNarrowLiteral());}
    }
    return;
   }
   System.out.println("TYPE "+n+" SUPER "+c.getSuperclass());
   for(var f:c.getFields()) if(!model||f.getName().toLowerCase(Locale.ROOT).matches(".*(time|region|location|city|poi|ip).*")) {
    System.out.println("FIELD "+f);
    for(var a:f.getAnnotations())for(var e:a.getElements())System.out.println("ANNOTATION "+e.getName()+"="+e.getValue());
   }
   for(var f:c.getFields()) if(author)System.out.println("AUTHOR_FIELD "+f);
   for(var m:c.getMethods()) {
    if(model&&!m.getName().toLowerCase(Locale.ROOT).matches(".*(createtime|region|location|city|poi|ip).*"))continue;
    System.out.println("METHOD "+m);
    if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions()) {
     if(i instanceof ReferenceInstruction r)System.out.println("  "+i.getOpcode()+" "+r.getReference());
     else if(i instanceof WideLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getWideLiteral());
     else if(author && i.getOpcode().name().startsWith("CONST") && i instanceof org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getNarrowLiteral());
    }
   }
  });
 }
}
