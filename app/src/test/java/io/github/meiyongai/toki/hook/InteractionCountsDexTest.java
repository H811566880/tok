package io.github.meiyongai.toki.hook;
import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction;
public class InteractionCountsDexTest {
 @Test public void inspectCounts() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue(Files.isRegularFile(apk));
  System.out.println("IDENTITY "+HostDexIndex.identity(List.of(apk.toString())));
  HostDexIndex.visit(List.of(apk.toString()),c->{
   String n=c.getType();
   boolean stats=n.equals("Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;");
   boolean control=n.matches(".*(Like|Digg|Comment|Share|Collect|Favorite|PlayCount).*Assem;.*") && (n.contains("/feed/")||n.contains("/cell/"));
   boolean model=n.equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;");
   if(stats||control) { System.out.println("TYPE "+n+" SUPER "+c.getSuperclass()); for(var f:c.getFields()) {System.out.println("FIELD "+f);if(stats)for(var a:f.getAnnotations())System.out.println("ANNOT "+a);} }
   for(var m:c.getMethods()) {
    if(m.getImplementation()==null)continue;
    boolean hit=stats||control||model&&m.getName().equals("getStatistics");
    if(!hit)for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r){String s=r.getReference().toString(); if(s.contains("/AwemeStatistics;->get")&&s.matches(".*(Digg|Comment|Share|Collect|Play)Count.*")&&(n.contains("/feed/")||n.contains("/cell/")))hit=true;}
    if(!hit)continue;
    System.out.println("METHOD "+m);
    for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r)System.out.println("  "+i.getOpcode()+" "+r.getReference());else if(i instanceof WideLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getWideLiteral());
   }
  });
 }
}
