package io.github.meiyongai.toki.hook;
import org.junit.*;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
public class PlayCountDexTest {
 @Test public void locateNativePlayCountIn4802() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  Set<String> helpers=new TreeSet<>(); Set<Integer> ids=new TreeSet<>();
  HostDexIndex.visit(paths,c->{
   String n=c.getType(); String lower=n.toLowerCase(Locale.ROOT);
   boolean selected=lower.contains("playcount")||lower.contains("videostatistics")||lower.contains("feed/assem/statistics");
   if(selected){System.out.println("PLAY_TYPE "+n+" SUPER "+c.getSuperclass());for(var f:c.getFields()){System.out.println("PLAY_FIELD "+f);if(f.getType().startsWith("LX/"))helpers.add(f.getType());}}
   for(var m:c.getMethods()){
    if(m.getImplementation()==null)continue;
    boolean hit=selected;
    if(!hit && (n.contains("/feed/")||n.contains("/cell/")))for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r && r.getReference().toString().contains(";->getPlayCount()"))hit=true;
    if(!hit)continue;
    System.out.println("PLAY_METHOD "+m+" flags="+m.getAccessFlags());
    for(var i:m.getImplementation().getInstructions()){
     if(i instanceof ReferenceInstruction r) System.out.println("  "+i.getOpcode()+" "+r.getReference());
     else if(i instanceof NarrowLiteralInstruction l){int v=l.getNarrowLiteral();System.out.println("  "+i.getOpcode()+" "+v);if((v>>>24)==0x7f)ids.add(v);}
    }
   }
  });
  HostDexIndex.visit(paths,c->{if(!helpers.contains(c.getType()))return;System.out.println("PLAY_HELPER "+c.getType()+" SUPER "+c.getSuperclass());for(var f:c.getFields())System.out.println("PLAY_HELPER_FIELD "+f);for(var m:c.getMethods()){System.out.println("PLAY_HELPER_METHOD "+m);if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions()){if(i instanceof ReferenceInstruction r)System.out.println("  "+i.getOpcode()+" "+r.getReference());else if(i instanceof NarrowLiteralInstruction l){int v=l.getNarrowLiteral();if((v>>>24)==0x7f)ids.add(v);}}}});
  String sdk=System.getenv("ANDROID_HOME");if(sdk==null)return;
  Path out=Files.createTempFile("play-resources",".txt");
  var p=new ProcessBuilder(sdk+"/build-tools/37.0.0/aapt2","dump","resources",apk.toString()).redirectOutput(out.toFile()).start();Assert.assertEquals(0,p.waitFor());
  boolean print=false;int lines=0;
  for(String line:Files.readAllLines(out)){if(line.contains("resource 0x")){print=false;lines=0;for(int id:ids)if(line.contains(String.format("0x%08x",id)))print=true;}if(print&&lines++<25)System.out.println("PLAY_RESOURCE "+line);}
  Files.deleteIfExists(out);
 }
}
