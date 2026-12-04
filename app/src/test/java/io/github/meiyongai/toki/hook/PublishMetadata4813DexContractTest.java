package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
public class PublishMetadata4813DexContractTest {
 // Snapshot only primitives/Strings: retaining a DexBackedMethod keeps its entire
 // DexBackedDexFile byte buffer alive across HostDexIndex.visit's multi-DEX scan.
 private static int invokeRegister(org.jf.dexlib2.iface.instruction.Instruction i,int index) {
  if(i instanceof org.jf.dexlib2.iface.instruction.FiveRegisterInstruction r && r.getRegisterCount()>index)
   return index==0?r.getRegisterC():index==1?r.getRegisterD():-1;
  if(i instanceof org.jf.dexlib2.iface.instruction.RegisterRangeInstruction r && r.getRegisterCount()>index)
   return r.getStartRegister()+index;
  return -1;
 }

 // Follow only a bounded straight-line const/find/result/cast/store chain, including register moves.
 private static Map<Integer,Set<String>> viewBindings(org.jf.dexlib2.iface.Method method,Set<Integer> ids) {
  var bindings=new HashMap<Integer,Set<String>>();
  var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();
  Assert.assertNotNull(method.toString(),method.getImplementation());
  method.getImplementation().getInstructions().forEach(code::add);
  var thisRegs=new HashSet<Integer>();
  var viewRegs=new HashSet<Integer>();
  int registers=method.getImplementation().getRegisterCount();
  thisRegs.add(registers-2); viewRegs.add(registers-1);
  for(int start=0;start<code.size();start++) {
   var leading=code.get(start);
   if(leading.getOpcode().name().startsWith("MOVE_OBJECT") && leading instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction move) {
    boolean self=thisRegs.contains(move.getRegisterB()), view=viewRegs.contains(move.getRegisterB());
    thisRegs.remove(move.getRegisterA()); viewRegs.remove(move.getRegisterA());
    if(self)thisRegs.add(move.getRegisterA()); if(view)viewRegs.add(move.getRegisterA());
   }
   var first=code.get(start);
   if(!(first instanceof org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction literal)
    || !(first instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction reg)
    || !first.getOpcode().name().startsWith("CONST") || !ids.contains(literal.getNarrowLiteral()))continue;
   var values=new HashMap<Integer,Integer>();
   values.put(reg.getRegisterA(),1); // 1=id, 2=findViewById result, 3=TuxTextView cast
   int pending=0;
   for(int at=start+1;at<Math.min(code.size(),start+17);at++) {
    var i=code.get(at); String op=i.getOpcode().name();
    if(op.startsWith("IF_") || op.startsWith("GOTO") || op.endsWith("SWITCH")
     || op.startsWith("RETURN") || op.equals("THROW"))break;
    if(op.startsWith("INVOKE")) {
     pending=i instanceof ReferenceInstruction r
      && r.getReference().toString().equals("Landroid/view/View;->findViewById(I)Landroid/view/View;")
      && viewRegs.contains(invokeRegister(i,0))
      && Objects.equals(values.get(invokeRegister(i,1)),1)?2:0;
     continue;
    }
    Integer value=null;
    if(op.equals("MOVE_RESULT_OBJECT") && pending==2)value=2;
    else if(op.startsWith("MOVE") && !op.startsWith("MOVE_RESULT")
     && i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction r)value=values.get(r.getRegisterB());
    else if(op.equals("CHECK_CAST") && i instanceof ReferenceInstruction r
     && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction cast
     && Objects.equals(values.get(cast.getRegisterA()),2)
     && r.getReference().toString().equals("Lcom/bytedance/tux/input/TuxTextView;"))value=3;
    pending=0;
    if(op.equals("IPUT_OBJECT") && i instanceof ReferenceInstruction r
     && i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction put
     && thisRegs.contains(put.getRegisterB())
     && (Objects.equals(values.get(put.getRegisterA()),3) || (literal.getNarrowLiteral()==2131390476 && Objects.equals(values.get(put.getRegisterA()),2))))
     bindings.computeIfAbsent(literal.getNarrowLiteral(),key->new HashSet<>()).add(r.getReference().toString());
    if(i.getOpcode().setsRegister() && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction out) {
     values.remove(out.getRegisterA());
     if(i.getOpcode().setsWideRegister())values.remove(out.getRegisterA()+1);
     if(value!=null)values.put(out.getRegisterA(),value);
    }
   }
  }
  return bindings;
 }


 private static final String A="Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;";
 private static final String D="Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;";
 private static final String P="Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;";
 private static final String W="Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
 private static final String U="Lcom/ss/android/ugc/aweme/profile/model/User;";
 private static final String B="Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;";
 private static final String S="Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;";
 private static final String UI="Lcom/bytedance/assem/arch/reused/ReusedUIAssem;";
 private static final String V="Landroid/view/View;";
 private static final String T="Lcom/bytedance/tux/input/TuxTextView;";
 private record Member(int flags, boolean body) {}
 private static String sha256(Path apk) throws Exception {
  var digest=java.security.MessageDigest.getInstance("SHA-256");
  try(var in=Files.newInputStream(apk)) {
   byte[] bytes=new byte[1024*1024]; for(int n;(n=in.read(bytes))>=0;)digest.update(bytes,0,n);
  }
  var out=new StringBuilder(); for(byte b:digest.digest())out.append(String.format("%02x",b)); return out.toString();
 }
 private static void concrete(String sig,Map<String,Member> methods) {
  Member m=methods.get(sig); Assert.assertNotNull("Missing exact member: "+sig,m);
  Assert.assertTrue("public "+sig,(m.flags()&1)!=0);
  Assert.assertEquals("concrete instance "+sig,0,m.flags()&(8|0x100|0x400));
  Assert.assertTrue("implementation "+sig,m.body());
 }
 private static void field(String sig,Map<String,Integer> fields) {
  Assert.assertTrue("Missing typed field: "+sig,fields.containsKey(sig));
  int flags=fields.get(sig); Assert.assertTrue("public "+sig,(flags&1)!=0);
  Assert.assertEquals("instance "+sig,0,flags&8);
 }
 private static String inherited(String owner,String name,Map<String,String> parents,Map<String,Member> methods) {
  var seen=new HashSet<String>();
  for(String c=owner;c!=null&&seen.add(c);c=parents.get(c)) {
   String sig=c+"->"+name+"()"+V;
   if(methods.containsKey(sig)) { concrete(sig,methods); return sig; }
  }
  Assert.fail("Unresolved inherited "+name+" from "+owner);return null;
 }

 private static void directRoot(org.jf.dexlib2.iface.Method m) {
  var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();
  var body=m.getImplementation(); Assert.assertNotNull(body); body.getInstructions().forEach(code::add);
  Assert.assertEquals("root is an exact direct delegate, not slot content",3,code.size());
  Assert.assertTrue(code.get(0).getOpcode().name().startsWith("INVOKE_VIRTUAL"));
  Assert.assertEquals(UI+"->getContainerView()"+V,((ReferenceInstruction)code.get(0)).getReference().toString());
  Assert.assertEquals("delegate receiver is this",body.getRegisterCount()-1,invokeRegister(code.get(0),0));
  Assert.assertEquals("MOVE_RESULT_OBJECT",code.get(1).getOpcode().name());
  Assert.assertEquals("RETURN_OBJECT",code.get(2).getOpcode().name());
  Assert.assertEquals(((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(1)).getRegisterA(),
   ((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(2)).getRegisterA());
 }
 private static void directModelGetter(org.jf.dexlib2.iface.Method method,String field,boolean wide) {
  var body=method.getImplementation();Assert.assertNotNull(method.toString(),body);
  Assert.assertTrue("no hidden model getter exception path",body.getTryBlocks().isEmpty());
  var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();body.getInstructions().forEach(code::add);
  Assert.assertEquals("complete direct field getter",2,code.size());
  Assert.assertEquals(wide?"IGET_WIDE":"IGET_OBJECT",code.get(0).getOpcode().name());
  Assert.assertEquals(field,((ReferenceInstruction)code.get(0)).getReference().toString());
  var get=(org.jf.dexlib2.iface.instruction.TwoRegisterInstruction)code.get(0);
  Assert.assertEquals("model receiver is the callback model",body.getRegisterCount()-1,get.getRegisterB());
  Assert.assertEquals(wide?"RETURN_WIDE":"RETURN_OBJECT",code.get(1).getOpcode().name());
  Assert.assertEquals(get.getRegisterA(),((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(1)).getRegisterA());
 }
 @Test public void ordinaryRunsPin4813MetadataAbiAndRejectDotAsStrip() {
  var abi=PublishMetadataContract.exact4813Abi;
  Assert.assertEquals("LLJLL",abi.getNativeTime());
  Assert.assertEquals("LLJLILLLLZIIL",abi.getNickname());
  Assert.assertEquals("LLL",abi.getStrip());
  Assert.assertNotEquals("LLJZIJLIL",abi.getStrip());
  Assert.assertEquals("Ws",abi.getTypedBind());
  Assert.assertEquals("Y1",abi.getUpdate());
  Assert.assertEquals("Yn",abi.getRoot());
 }
 @Test public void exact4813CompleteApkMetadataContract() throws Exception {
  if(!"1".equals(System.getenv("TOKI_VERIFY_4813")))return;
  Path apk=Path.of("../validation/feed/tiktok-global-48.1.3.apk");
  Assert.assertTrue("Explicit 4813 verification requires complete pinned APK",Files.isRegularFile(apk));
  Assert.assertEquals("4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10",sha256(apk));
  Assert.assertEquals("ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32",HostDexIndex.identity(List.of(apk.toString())));
  verify(apk);
 }
 private static void verify(Path apk) throws Exception {
  var abi=PublishMetadataContract.exact4813Abi;
  String nativeName=abi.getNativeTime(),nickName=abi.getNickname(),stripName=abi.getStrip();
  String bind=abi.getTypedBind(),update=abi.getUpdate(),root=abi.getRoot();
  var parents=new HashMap<String,String>(); var methods=new HashMap<String,Member>();
  var fields=new HashMap<String,Integer>(); var bindings=new HashMap<Integer,Set<String>>();
  var roots=new HashSet<String>(); var contentCalls=new HashSet<String>();
  var inputCasts=new HashSet<String>(); var modelInputCalls=new HashSet<String>();
  var lifecycleCleanup=new HashSet<String>();
  var modelGetters=Map.of(P+"->getAweme()"+W,P+"->mAweme:"+W,
   W+"->getAid()Ljava/lang/String;",W+"->aid:Ljava/lang/String;",
   W+"->getDesc()Ljava/lang/String;",W+"->desc:Ljava/lang/String;",
   W+"->getCreateTime()J",W+"->createTime:J",W+"->getAuthor()"+U,W+"->author:"+U,
   U+"->getRegion()Ljava/lang/String;",U+"->region:Ljava/lang/String;");
  var checkedModelGetters=new HashSet<String>();
  Set<String> relevant=Set.of(A,D,P,W,U,B,S,UI,T,
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractConstraintLayout;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractLinearLayout;");
  HostDexIndex.visit(List.of(apk.toString()),c->{
   parents.put(c.getType(),c.getSuperclass());
   if(!relevant.contains(c.getType()))return;
   for(var f:c.getFields())fields.put(f.toString(),f.getAccessFlags());
   for(var m:c.getMethods()) {
    methods.put(m.toString(),new Member(m.getAccessFlags(),m.getImplementation()!=null));
    if(modelGetters.containsKey(m.toString())) {
     directModelGetter(m,modelGetters.get(m.toString()),m.getReturnType().equals("J"));
     checkedModelGetters.add(m.toString());
    }
    if((c.getType().equals(A)||c.getType().equals(D))&&m.getName().equals(root)) {
     directRoot(m); roots.add(c.getType());
    }
    if(c.getType().equals(A)&&m.toString().equals(A+"->onViewCreated("+V+")V"))
     viewBindings(m,Set.of(2131399854,2131396846,2131390476)).forEach((id,bound)->
      bindings.computeIfAbsent(id,key->new HashSet<>()).addAll(bound));
    if((c.getType().equals(A)||c.getType().equals(D))&&m.getName().equals(update)) {
     Assert.assertNotNull(m.getImplementation());
     var aliases=new HashSet<Integer>(); aliases.add(m.getImplementation().getRegisterCount()-1);
     boolean cast=false,model=false;
     for(var i:m.getImplementation().getInstructions()) {
      String op=i.getOpcode().name();
      if(op.startsWith("MOVE_OBJECT") && i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction r) {
       boolean copy=aliases.contains(r.getRegisterB()); aliases.remove(r.getRegisterA());
       if(copy)aliases.add(r.getRegisterA());
      } else if(op.equals("CHECK_CAST") && i instanceof ReferenceInstruction r
        && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction arg
        && aliases.contains(arg.getRegisterA()) && r.getReference().toString().equals(P))cast=true;
      else if(op.startsWith("INVOKE_VIRTUAL") && i instanceof ReferenceInstruction r
        && r.getReference().toString().equals(P+"->getAweme()"+W)
        && aliases.contains(invokeRegister(i,0)) && cast)model=true;
      else if(i.getOpcode().setsRegister() && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction r)aliases.remove(r.getRegisterA());
     }
     if(cast)inputCasts.add(c.getType()); if(model)modelInputCalls.add(c.getType());
    }
    if(c.getType().equals(D)&&Set.of("onDestroyView","onHostDestroy").contains(m.getName())) {
     Assert.assertNotNull(m.getImplementation());
     var calls=new HashSet<String>();
     for(var i:m.getImplementation().getInstructions())
      if(i.getOpcode().name().startsWith("INVOKE_VIRTUAL") && i instanceof ReferenceInstruction r)
       calls.add(r.getReference().toString());
     if(calls.contains(D+"->bt()V") && calls.contains("LX/06rc;->LJJLIIIJJI()V"))lifecycleCleanup.add(m.getName());
    }
    if(m.getImplementation()!=null)for(var i:m.getImplementation().getInstructions())
     if(i.getOpcode().name().startsWith("INVOKE_VIRTUAL")&&i instanceof ReferenceInstruction ref
      &&ref.getReference().toString().equals(S+"->getContentView()"+V))contentCalls.add(c.getType());
   }
  });

  for(String owner:List.of(A,D)) {
   for(String sig:List.of(bind+"("+P+")V",update+"(Ljava/lang/Object;)V",
    "onViewCreated("+V+")V",root+"()"+V))concrete(owner+"->"+sig,methods);
   Assert.assertEquals(B,parents.get(owner));
   Assert.assertEquals(S+"->getContentView()"+V,inherited(owner,"getContentView",parents,methods));
   Assert.assertEquals(UI+"->getContainerView()"+V,inherited(owner,"getContainerView",parents,methods));
  }
  Assert.assertEquals(S,parents.get(B));
  Assert.assertEquals(Set.of(A,D),roots);
  Assert.assertEquals("all six real model getter bodies",modelGetters.keySet(),checkedModelGetters);
  Assert.assertEquals("both erased binds cast the actual callback input",Set.of(A,D),inputCasts);
  Assert.assertEquals("both binds read the actual callback model, not author cache",Set.of(A,D),modelInputCalls);
  Assert.assertEquals(Set.of("onDestroyView","onHostDestroy"),lifecycleCleanup);
  Assert.assertEquals(UI,parents.get(S));
  Assert.assertTrue("real methods call slot getter directly",contentCalls.contains(D));

  for(String sig:List.of(D+"->onDestroyView()V",D+"->onHostDestroy()V",P+"->getAweme()"+W,
   W+"->getAid()Ljava/lang/String;",W+"->getDesc()Ljava/lang/String;",W+"->getCreateTime()J",
   W+"->getAuthor()"+U,U+"->getRegion()Ljava/lang/String;"))concrete(sig,methods);
  String nativeField=A+"->"+nativeName+":"+T, nicknameField=A+"->"+nickName+":"+T, strip=A+"->"+stripName+":"+V;
  for(String sig:List.of(nativeField,nicknameField,strip))field(sig,fields);
  Assert.assertEquals(Set.of(nativeField),bindings.get(2131399854));
  Assert.assertEquals(Set.of(nicknameField),bindings.get(2131396846));
  Assert.assertEquals("0x7f0a700c whole strip const/find/result/IPUT chain",Set.of(strip),bindings.get(2131390476));
  Assert.assertNotEquals(nativeField,nicknameField);
  field(A+"->LLJZIJLIL:"+V,fields);
  Assert.assertNotEquals("dot separator is not the strip",A+"->LLJZIJLIL:"+V,strip);
  for(var expected:Map.of(T,"Landroid/widget/TextView;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractConstraintLayout;","Landroidx/constraintlayout/widget/ConstraintLayout;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractLinearLayout;","Landroid/widget/LinearLayout;").entrySet()) {
   var chain=new LinkedHashSet<String>();
   for(String c=expected.getKey();c!=null&&chain.add(c);c=parents.get(c)) {}
   Assert.assertTrue("real view field/resource hierarchy: "+chain,chain.contains(expected.getValue()));
  }
 }
}
