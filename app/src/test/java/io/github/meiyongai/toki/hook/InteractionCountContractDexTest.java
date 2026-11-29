package io.github.meiyongai.toki.hook;
import org.junit.*;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
public class InteractionCountContractDexTest {
 private static List<String> refs(Method m) {
  List<String> r=new ArrayList<>();
  Assert.assertNotNull(m.getImplementation());
  for(var i:m.getImplementation().getInstructions()) if(i instanceof ReferenceInstruction x) r.add(x.getReference().toString());
  return r;
 }
 private static Method method(ClassDef c,String name,String parameter) {
  for(var m:c.getMethods()) if(m.getName().equals(name) && m.getParameterTypes().stream().map(Object::toString).toList().toString().equals(parameter)) return m;
  throw new AssertionError(c.getType()+" missing "+name+parameter);
 }
 @Test public void exactProductionSpecsResolveNativeTextAndLifecycleOnRealDex() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  Assume.assumeTrue(Files.isRegularFile(apk));
  var paths=List.of(apk.toString());
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(paths));
  Map<String,ClassDef> types=new HashMap<>();
  HostDexIndex.visit(paths,c->{ if(c.getType().contains("/Video") && c.getType().endsWith("Assem;") || Set.of("LX/0904;","LX/097G;","LX/09Ac;").contains(c.getType())) types.put(c.getType(),c); });
  for(var spec:InteractionCountContract.INSTANCE.getSpecs()) {
   String type="L"+spec.getClassName().replace('.','/')+";";
   ClassDef c=types.get(type); Assert.assertNotNull(type,c);
   var bind=method(c,spec.getBindName(),"[Ljava/lang/Object;]");
   Assert.assertEquals("V",bind.getReturnType());
   Assert.assertTrue(refs(bind).contains("Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"));
   var created=method(c,"onViewCreated","[Landroid/view/View;]");
   var accessor=method(c,spec.getTextAccessor(),"[]");
   var writes=refs(created);
   if(spec.getTextField()==null) {
    Assert.assertEquals("Lcom/bytedance/tux/input/TuxTextView;",accessor.getReturnType());
    Assert.assertTrue(writes.stream().anyMatch(s->s.contains("->LLLFFI:Lcom/bytedance/tux/input/TuxTextView;")));
   } else {
    ClassDef helper=types.get(accessor.getReturnType()); Assert.assertNotNull(helper);
    String field=helper.getType()+"->"+spec.getTextField()+":Lcom/bytedance/tux/input/TuxTextView;";
    Assert.assertTrue(field,writes.contains(field));
    Assert.assertTrue(refs(accessor).stream().anyMatch(s->s.contains(helper.getType())));
   }
  }
  ClassDef comment=types.get("Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;");
  Assert.assertTrue(refs(method(comment,"U1","[Ljava/lang/Object;]")).contains("LX/0AbR;"));
  Assert.assertTrue(refs(method(comment,"os","[I, Ljava/lang/String;]")).contains("Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"));
  ClassDef favorite=types.get("Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;");
  Assert.assertTrue(refs(method(favorite,"es","[LX/08Oq;]")).contains("Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"));
 }
}
