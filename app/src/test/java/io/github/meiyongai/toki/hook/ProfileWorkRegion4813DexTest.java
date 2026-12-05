package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.value.StringEncodedValue;
/** Pinned 48.1.3 only: this.region. LX/03L2 is this APKs obfuscated Gson SerializedName (value/alternate), not an invented unrenamed descriptor. No city or author claim. */
public class ProfileWorkRegion4813DexTest {
 private static final String W="Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
 private static final String F=W+"->region:Ljava/lang/String;";
 private static String sha256(Path p)throws Exception {
  var d=java.security.MessageDigest.getInstance("SHA-256");
  try(var in=Files.newInputStream(p)){byte[] b=new byte[1048576];for(int n;(n=in.read(b))!=-1;)d.update(b,0,n);}
  var s=new StringBuilder();for(byte b:d.digest())s.append(String.format("%02x",b));return s.toString();
 }
 @Test public void exact4813CurrentWorkRegionField()throws Exception {
  if(!"1".equals(System.getenv("TOKI_VERIFY_4813")))return;
  Path p=Path.of("../validation/feed/tiktok-global-48.1.3.apk");
  Assert.assertTrue("pinned complete 4813 APK required",Files.isRegularFile(p));
  Assert.assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10",sha256(p));
  Assert.assertEquals("ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32",HostDexIndex.identity(List.of(p.toString())));
  int[] found={0,0,0,0};
  HostDexIndex.visit(List.of(p.toString()),c->{
   if(!W.equals(c.getType()))return;
   found[0]++;
   for(var f:c.getFields())if(F.equals(f.toString())) {
    found[1]++;Assert.assertEquals("public instance region field",1,f.getAccessFlags());
    for(var a:f.getAnnotations())if("LX/03L2;".equals(a.getType())) {
     Assert.assertEquals(1,a.getVisibility());
     for(var e:a.getElements())if("value".equals(e.getName())) {
      Assert.assertTrue(e.getValue() instanceof StringEncodedValue);
      Assert.assertEquals("region",((StringEncodedValue)e.getValue()).getValue());found[2]++;
     }
    }
   }
   for(var m:c.getMethods())if((W+"->getRegion()Ljava/lang/String;").equals(m.toString())) {
    found[3]++;Assert.assertEquals(1,m.getAccessFlags());
    Assert.assertTrue(m.getParameterTypes().isEmpty());
    var b=m.getImplementation();Assert.assertNotNull(b);
    Assert.assertEquals(2,b.getRegisterCount());Assert.assertTrue(b.getTryBlocks().isEmpty());
    var i=new ArrayList<Instruction>();b.getInstructions().forEach(i::add);
    Assert.assertEquals("complete direct getter",2,i.size());
    Assert.assertEquals("IGET_OBJECT",i.get(0).getOpcode().name());
    Assert.assertEquals("RETURN_OBJECT",i.get(1).getOpcode().name());
    Assert.assertEquals(3,i.get(0).getCodeUnits()+i.get(1).getCodeUnits());
    var g=(TwoRegisterInstruction)i.get(0);var r=(OneRegisterInstruction)i.get(1);
    Assert.assertEquals(F,((ReferenceInstruction)i.get(0)).getReference().toString());
    Assert.assertEquals("receiver is actual this",b.getRegisterCount()-1,g.getRegisterB());
    Assert.assertEquals(0,g.getRegisterA());Assert.assertEquals(g.getRegisterA(),r.getRegisterA());
   }
  });
  Assert.assertArrayEquals("unique exact Aweme, field, JSON region and getter",new int[]{1,1,1,1},found);
 }
}
