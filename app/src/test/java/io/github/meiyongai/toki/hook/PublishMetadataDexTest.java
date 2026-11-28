package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction;
public class PublishMetadataDexTest {
 @Test public void inspectPublicationContract() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  HostDexIndex.visit(paths,c->{
   String n=c.getType();
   boolean model=n.equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;");
   boolean desc=n.contains("/desc/VideoDescAssem;");
   boolean loc=n.toLowerCase(Locale.ROOT).matches(".*(iplocation|publishlocation|regioninfo|locationinfo).*;");
   if(!model&&!desc&&!loc)return;
   System.out.println("TYPE "+n+" SUPER "+c.getSuperclass());
   for(var f:c.getFields()) if(!model||f.getName().toLowerCase(Locale.ROOT).matches(".*(time|region|location|city|poi|ip).*")) {
    System.out.println("FIELD "+f);
    for(var a:f.getAnnotations())for(var e:a.getElements())System.out.println("ANNOTATION "+e.getName()+"="+e.getValue());
   }
   for(var m:c.getMethods()) {
    if(model&&!m.getName().toLowerCase(Locale.ROOT).matches(".*(createtime|region|location|city|poi|ip).*"))continue;
    System.out.println("METHOD "+m);
    if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions()) {
     if(i instanceof ReferenceInstruction r)System.out.println("  "+i.getOpcode()+" "+r.getReference());
     else if(i instanceof WideLiteralInstruction l)System.out.println("  "+i.getOpcode()+" "+l.getWideLiteral());
    }
   }
  });
 }
}
