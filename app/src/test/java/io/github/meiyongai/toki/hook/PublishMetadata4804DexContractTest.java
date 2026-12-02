package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
public class PublishMetadata4804DexContractTest {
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
     && (Objects.equals(values.get(put.getRegisterA()),3) || (literal.getNarrowLiteral()==2131390637 && Objects.equals(values.get(put.getRegisterA()),2))))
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
 @Test public void exact4804CompleteApkMetadataContract() throws Exception {
  if(!"1".equals(System.getenv("TOKI_VERIFY_4804")))return;
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.4.apk");
  Assert.assertTrue("Explicit 4804 verification requires complete pinned APK",Files.isRegularFile(apk));
  Assert.assertEquals("596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09",sha256(apk));
  Assert.assertEquals("2873a724c4cb1556e29c4ea6d5377621b8e0be03b18a1f0dcd62d66e954e4ac0",HostDexIndex.identity(List.of(apk.toString())));
  verify(apk,false);
 }
 @Test public void legacy4802CompleteApkMetadataContract() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue("Optional complete legacy sample",Files.isRegularFile(apk));
  Assert.assertEquals("b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a",HostDexIndex.identity(List.of(apk.toString())));
  verify(apk,true);
 }
 private static void verify(Path apk,boolean legacy) throws Exception {
  var abi=legacy?PublishMetadataContract.legacyAbi:PublishMetadataContract.exact4804Abi;
  String nativeName=abi.getNativeTime(),nickName=abi.getNickname(),stripName=abi.getStrip();
  String bind=abi.getTypedBind(),update=abi.getUpdate(),root=abi.getRoot();
  var parents=new HashMap<String,String>(); var methods=new HashMap<String,Member>();
  var fields=new HashMap<String,Integer>(); var bindings=new HashMap<Integer,Set<String>>();
  var roots=new HashSet<String>(); var contentCalls=new HashSet<String>();
  Set<String> relevant=Set.of(A,D,P,W,U,B,S,UI,T,
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractConstraintLayout;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractLinearLayout;");
  HostDexIndex.visit(List.of(apk.toString()),c->{
   parents.put(c.getType(),c.getSuperclass());
   if(!relevant.contains(c.getType()))return;
   for(var f:c.getFields())fields.put(f.toString(),f.getAccessFlags());
   for(var m:c.getMethods()) {
    methods.put(m.toString(),new Member(m.getAccessFlags(),m.getImplementation()!=null));
    if((c.getType().equals(A)||c.getType().equals(D))&&m.getName().equals(root)) {
     directRoot(m); roots.add(c.getType());
    }
    if(c.getType().equals(A)&&m.toString().equals(A+"->onViewCreated("+V+")V"))
     viewBindings(m,Set.of(2131400082,2131397052,2131390637)).forEach((id,bound)->
      bindings.computeIfAbsent(id,key->new HashSet<>()).addAll(bound));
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
  Assert.assertTrue("real methods call slot getter directly",contentCalls.contains(D));

  for(String sig:List.of(D+"->onDestroyView()V",D+"->onHostDestroy()V",P+"->getAweme()"+W,
   W+"->getAid()Ljava/lang/String;",W+"->getDesc()Ljava/lang/String;",W+"->getCreateTime()J",
   W+"->getAuthor()"+U,U+"->getRegion()Ljava/lang/String;"))concrete(sig,methods);
  String nativeField=A+"->"+nativeName+":"+T, nicknameField=A+"->"+nickName+":"+T, strip=A+"->"+stripName+":"+V;
  for(String sig:List.of(nativeField,nicknameField,strip))field(sig,fields);
  Assert.assertEquals(Set.of(nativeField),bindings.get(2131400082));
  Assert.assertEquals(Set.of(nicknameField),bindings.get(2131397052));
  Assert.assertEquals("v5x strip const/find/result/IPUT chain",Set.of(strip),bindings.get(2131390637));
  Assert.assertNotEquals(nativeField,nicknameField);
  if(!legacy)field(A+"->LLJZIJLIL:Ljava/lang/Integer;",fields);
  for(var expected:Map.of(T,"Landroid/widget/TextView;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractConstraintLayout;","Landroidx/constraintlayout/widget/ConstraintLayout;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractLinearLayout;","Landroid/widget/LinearLayout;").entrySet()) {
   var chain=new LinkedHashSet<String>();
   for(String c=expected.getKey();c!=null&&chain.add(c);c=parents.get(c)) {}
   Assert.assertTrue("real view field/resource hierarchy: "+chain,chain.contains(expected.getValue()));
  }
 }
}
