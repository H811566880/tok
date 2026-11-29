package io.github.meiyongai.toki.hook;
import org.junit.Test;
import org.junit.Assert;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.WideLiteralInstruction;
public class PublishMetadataDexTest {
 // Snapshot only primitives/Strings: retaining a DexBackedMethod keeps its entire
 // DexBackedDexFile byte buffer alive across HostDexIndex.visit's multi-DEX scan.
 private record GetterContract(String signature, String definingClass, int accessFlags, boolean hasImplementation) {}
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
  for(int start=0;start<code.size();start++) {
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
     && Objects.equals(values.get(put.getRegisterA()),3))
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

 // Link the first field after each label to its actual getText receiver, not mere proximity.
 // Follow only a bounded forward path; a tracked receiver's null guard selects its non-null arm.
 private static Set<String> loggedTextFields(org.jf.dexlib2.iface.Method method,String label) {
  var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();
  var fields=new HashSet<String>();
  Assert.assertNotNull(method.toString(),method.getImplementation());
  method.getImplementation().getInstructions().forEach(code::add);
  int[] addresses=new int[code.size()];
  var indices=new HashMap<Integer,Integer>();
  for(int n=0,address=0;n<code.size();n++) {
   addresses[n]=address; indices.put(address,n); address+=code.get(n).getCodeUnits();
  }
  for(int at=0;at<code.size();at++) {
   var marker=code.get(at);
   if(!(marker instanceof ReferenceInstruction r)
    || !(r.getReference() instanceof org.jf.dexlib2.iface.reference.StringReference text)
    || !label.equals(text.getString()))continue;
   // Include non-reference ops: the old dump hid moves, null arms, and branch targets.
   System.out.println("AUTHOR_TEXT_TRACE "+method+" label="+label+" marker="+at);
   for(int n=Math.max(0,at-2);n<Math.min(code.size(),at+33);n++) {
    var i=code.get(n); String detail="";
    if(i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction reg)detail+=" A=v"+reg.getRegisterA();
    if(i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction reg)detail+=" B=v"+reg.getRegisterB();
    if(i instanceof org.jf.dexlib2.iface.instruction.ThreeRegisterInstruction reg)detail+=" C=v"+reg.getRegisterC();
    if(i instanceof org.jf.dexlib2.iface.instruction.FiveRegisterInstruction reg)
     detail+=" count="+reg.getRegisterCount()+" C..G="+List.of(reg.getRegisterC(),reg.getRegisterD(),reg.getRegisterE(),reg.getRegisterF(),reg.getRegisterG());
    if(i instanceof org.jf.dexlib2.iface.instruction.RegisterRangeInstruction reg)detail+=" start=v"+reg.getStartRegister()+" count="+reg.getRegisterCount();
    if(i instanceof org.jf.dexlib2.iface.instruction.OffsetInstruction jump)detail+=" targetAddress="+(addresses[n]+jump.getCodeOffset())+" targetIndex="+indices.get(addresses[n]+jump.getCodeOffset());
    if(i instanceof WideLiteralInstruction literal)detail+=" literal="+literal.getWideLiteral();
    if(i instanceof ReferenceInstruction ref)detail+=" ref="+ref.getReference();
    System.out.println("AUTHOR_TEXT_INSN index="+n+" address="+addresses[n]+" "+i.getOpcode()+detail);
   }
   int end=Math.min(code.size(),at+25);
   for(int n=at+1;n<end;n++) {
    if(code.get(n) instanceof ReferenceInstruction ref
     && ref.getReference() instanceof org.jf.dexlib2.iface.reference.StringReference) { end=n; break; }
   }
   for(int n=at+1;n<end;n++) {
    var load=code.get(n); String loadOp=load.getOpcode().name();
    if(loadOp.startsWith("IF_") || loadOp.startsWith("GOTO") || loadOp.endsWith("SWITCH")
     || loadOp.startsWith("RETURN") || loadOp.equals("THROW"))break;
    if(!loadOp.equals("IGET_OBJECT") || !(load instanceof ReferenceInstruction field)
     || !(load instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction reg))continue;
    var receivers=new HashSet<Integer>(); receivers.add(reg.getRegisterA());
    for(int read=n+1,steps=0;read<end && steps<16;steps++) {
     var call=code.get(read); String op=call.getOpcode().name();
     if(op.startsWith("INVOKE")) {
      if(op.startsWith("INVOKE_VIRTUAL") && call instanceof ReferenceInstruction target
       && target.getReference().toString().endsWith(";->getText()Ljava/lang/CharSequence;")
       && receivers.contains(invokeRegister(call,0)))fields.add(field.getReference().toString());
      break;
     }
     if((op.equals("IF_EQZ") || op.equals("IF_NEZ"))
      && call instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction guard
      && receivers.contains(guard.getRegisterA())
      && call instanceof org.jf.dexlib2.iface.instruction.OffsetInstruction jump) {
      if(op.equals("IF_EQZ")) { read++; continue; }
      Integer target=indices.get(addresses[read]+jump.getCodeOffset());
      if(target==null || target<=read || target>=end)break;
      read=target; continue;
     }
     if(op.startsWith("GOTO") && call instanceof org.jf.dexlib2.iface.instruction.OffsetInstruction jump) {
      Integer target=indices.get(addresses[read]+jump.getCodeOffset());
      if(target==null || target<=read || target>=end)break;
      read=target; continue;
     }
     if(op.startsWith("MOVE_OBJECT") && call instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction move) {
      boolean copy=receivers.contains(move.getRegisterB());
      receivers.remove(move.getRegisterA());
      if(copy)receivers.add(move.getRegisterA());
     } else if(op.equals("CHECK_CAST") && call instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction cast
      && receivers.contains(cast.getRegisterA())) {
      // CHECK_CAST preserves the object identity.
     } else if(call instanceof ReferenceInstruction)break;
     else if(call.getOpcode().setsRegister() && call instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction out) {
      receivers.remove(out.getRegisterA());
      if(call.getOpcode().setsWideRegister())receivers.remove(out.getRegisterA()+1);
     } else if(!op.equals("NOP"))break;
     if(receivers.isEmpty())break;
     read++;
    }
    break; // Do not bypass a failed receiver chain to find a different field.
   }
  }
  return fields;
 }

 @Test public void requiredHostContract() throws Exception {
  Path apk=Path.of("../validation/feed/tiktok-global-48.0.2.apk");
  org.junit.Assume.assumeTrue(Files.isRegularFile(apk));
  var methods=new HashSet<String>();
  var secondsCallers=new ArrayList<String>();
  String a="Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;";
  var authorFields=new HashSet<String>();
  String authorLabel=a+"->LLJLILLLLZIIL:Lcom/bytedance/tux/input/TuxTextView;";
  String nativeTime=a+"->LLJLL:Lcom/bytedance/tux/input/TuxTextView;";
  int nicknameId=2131397052, nativeTimeId=2131400082;
  var parents=new HashMap<String,String>();
  var viewGetters=new HashMap<String,List<GetterContract>>();
  var containerCalls=new HashMap<String,Set<String>>();
  var authorBindings=new HashMap<Integer,Set<String>>();
  var titleTextFields=new HashSet<String>();
  var timeTextFields=new HashSet<String>();
  HostDexIndex.visit(List.of(apk.toString()),c->{
   parents.put(c.getType(),c.getSuperclass());
   if(c.getType().equals(a)) for(var f:c.getFields()) authorFields.add(f.toString());
   for(var m:c.getMethods()) {
    String sig=m.toString();
    if((m.getName().equals("getContentView") || m.getName().equals("getContainerView"))
     && m.getParameterTypes().isEmpty() && m.getReturnType().equals("Landroid/view/View;"))
     viewGetters.computeIfAbsent(c.getType()+":"+m.getName(),key->new ArrayList<>())
      .add(new GetterContract(sig,m.getDefiningClass(),m.getAccessFlags(),m.getImplementation()!=null));
    if(m.getName().equals("bo") && (c.getType().equals(a) || c.getType().endsWith("/desc/VideoDescAssem;"))
     && m.getImplementation()!=null) for(var i:m.getImplementation().getInstructions())
      if(i instanceof ReferenceInstruction r && r.getReference().toString().contains("->getContainerView()"))
       containerCalls.computeIfAbsent(c.getType(),key->new HashSet<>()).add(r.getReference().toString());
    if(c.getType().endsWith("/VideoDescAssem;") || c.getType().endsWith("/VideoItemParams;") || c.getType().endsWith("/Aweme;") || c.getType().equals("Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;")) methods.add(sig);
    if(m.getImplementation()==null)continue;
    if(c.getType().equals(a) && sig.equals(a+"->onViewCreated(Landroid/view/View;)V"))
     viewBindings(m,Set.of(nicknameId,nativeTimeId)).forEach((id,fields)->authorBindings.computeIfAbsent(id,key->new HashSet<>()).addAll(fields));
    if(c.getType().equals(a) && sig.equals(a+"->hs()V")) {
     titleTextFields.addAll(loggedTextFields(m,"[ensureTitleViewWidth] title = "));
     timeTextFields.addAll(loggedTextFields(m,"[ensureTitleViewWidth] time = "));
    }
    boolean time=false, thousand=false, multiply=false;
    for(var i:m.getImplementation().getInstructions()) {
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
  Assert.assertTrue("nickname label has exact TextView-compatible type",authorFields.contains(authorLabel));
  Assert.assertTrue("native postTimeView has exact TextView-compatible type",authorFields.contains(nativeTime));
  System.out.println("AUTHOR_VIEW_BINDINGS nicknameId="+nicknameId+" fields="+authorBindings.getOrDefault(nicknameId,Set.of())
   +" nativeTimeId="+nativeTimeId+" fields="+authorBindings.getOrDefault(nativeTimeId,Set.of()));
  System.out.println("AUTHOR_VIEW_SEMANTICS hs.title.getText="+titleTextFields+" hs.time.getText="+timeTextFields);
  Assert.assertEquals("nickname const -> findViewById argument -> result -> cast -> field",Set.of(authorLabel),authorBindings.getOrDefault(nicknameId,Set.of()));
  Assert.assertEquals("native-time const -> findViewById argument -> result -> cast -> field",Set.of(nativeTime),authorBindings.getOrDefault(nativeTimeId,Set.of()));
  Assert.assertNotEquals("nickname must not alias native postTimeView",authorLabel,nativeTime);
  Assert.assertFalse("native time must not resolve from nickname id",authorBindings.getOrDefault(nicknameId,Set.of()).contains(nativeTime));
  Assert.assertFalse("nickname must not resolve from native-time id",authorBindings.getOrDefault(nativeTimeId,Set.of()).contains(authorLabel));
  Assert.assertEquals("title log getText receiver is nickname, not native time",Set.of(authorLabel),titleTextFields);
  Assert.assertEquals("time log getText receiver is native time, not nickname",Set.of(nativeTime),timeTextFields);
  Assert.assertFalse("Expected real host seconds-to-milliseconds callers",secondsCallers.isEmpty());
  for(var contract:Map.of(
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractConstraintLayout;","Landroidx/constraintlayout/widget/ConstraintLayout;",
   "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractLinearLayout;","Landroid/widget/LinearLayout;").entrySet()) {
   String current=contract.getKey(); var hierarchy=new LinkedHashSet<String>();
   while(current!=null && hierarchy.add(current)) current=parents.get(current);
   Assert.assertTrue("actual b65 resource root/strip superclass contract: "+hierarchy,hierarchy.contains(contract.getValue()));
  }
  // Reflection getMethod() must resolve PUBLIC inherited getters on each real owner.
  for(String owner:List.of(a,"Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;")) {
   Assert.assertEquals("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;",parents.get(owner));
   Assert.assertEquals("Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;",
    parents.get("Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;"));
   Assert.assertEquals("bo() is container, not getContentView()",
    Set.of("Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;"),
    containerCalls.getOrDefault(owner,Set.of()));
   var resolved=new HashMap<String,String>();
   for(String getter:List.of("getContentView","getContainerView")) {
    String current=owner; var seen=new HashSet<String>();
    GetterContract found=null;
    while(current!=null && seen.add(current)) {
     var declared=viewGetters.getOrDefault(current+":"+getter,List.of());
     Assert.assertTrue("unambiguous zero-arg View getter at "+current,declared.size()<=1);
     if(!declared.isEmpty()) { found=declared.get(0); break; }
     current=parents.get(current);
    }
    Assert.assertNotNull(owner+" inherited "+getter,found);
    Assert.assertTrue("getMethod requires public getter",(found.accessFlags() & 0x1)!=0);
    Assert.assertEquals("instance getter",0,found.accessFlags() & 0x8);
    Assert.assertTrue("real getter implementation",found.hasImplementation());
    Assert.assertNotEquals("getter is inherited, not owner fixture fiction",owner,found.definingClass());
    resolved.put(getter,found.signature());
   }
   Assert.assertNotEquals(resolved.get("getContentView"),resolved.get("getContainerView"));
   System.out.println("METADATA_INHERITED_VIEW_GETTERS owner="+owner+" resolved="+resolved);
  }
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
