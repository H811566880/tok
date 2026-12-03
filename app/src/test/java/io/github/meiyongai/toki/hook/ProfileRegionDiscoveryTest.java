package io.github.meiyongai.toki.hook;

import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.iface.value.EncodedValue;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.Assert.*;

/** Bounded, read-only dual-version DEX evidence for profile click to detail. */
public final class ProfileRegionDiscoveryTest {
  static final int CAP=8*1024*1024, MAX_CALLERS=128, MAX_NAV_METHODS=128, MAX_DETAIL_CLASSES=64, MAX_DETAIL_BODIES=1024, MAX_EDGES=20000;
  static final String BASE="Lcom/ss/android/ugc/aweme/feed/model/BaseFeedPageParams;", AWEME="Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
  static final String USER="Lcom/ss/android/ugc/aweme/profile/model/User;", PROFILE="Lcom/ss/android/ugc/profile/business/profile/ui/v2/I18nUserProfileFragment;";
  static final String ACT="Landroid/app/Activity;", INTENT="Landroid/content/Intent;", BUNDLE="Landroid/os/Bundle;", NAV="Lcom/ss/android/ugc/aweme/feed/param/DetailNavArgModel;";
  static final Set<String> NAV_TYPES=Set.of(ACT,INTENT,BUNDLE,NAV);
  static String sig(MethodReference m){StringBuilder b=new StringBuilder(m.getDefiningClass()).append("->").append(m.getName()).append('(');for(CharSequence p:m.getParameterTypes())b.append(p);return b.append(')').append(m.getReturnType()).toString();}
  static String sig(Method m){return sig((MethodReference)m);}
  static String key(String owner,String signature){return owner+"\n"+signature;}
  static String key(Method m){return key(m.getDefiningClass(),sig(m));}
  static String fs(FieldReference f){return f.getDefiningClass()+"->"+f.getName()+":"+f.getType();}
  static List<Reference> refs(Instruction i){if(i instanceof DualReferenceInstruction d)return List.of(d.getReference(),d.getReference2());if(i instanceof ReferenceInstruction r)return List.of(r.getReference());return List.of();}
  static String sha(Path p)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[1<<20];for(int n;(n=in.read(b))>=0;)d.update(b,0,n);}return HexFormat.of().formatHex(d.digest());}
  static String version(Path p){return p.getFileName().toString().contains("48.0.2")?"48.0.2":"48.0.4";}
  static long expectedBytes(Path p){return version(p).equals("48.0.2")?490218939L:489051247L;}
  static String expectedSha(Path p){return version(p).equals("48.0.2")?"not-pinned-full-file; exact bytes and DEX identity pinned":"596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09";}
  static String expectedDex(Path p){return version(p).equals("48.0.2")?"b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a":"2873a724c4cb1556e29c4ea6d5377621b8e0be03b18a1f0dcd62d66e954e4ac0";}
  static boolean appOwner(String s){return s.startsWith("Lcom/ss/android/ugc/")||s.startsWith("LX/");}
  static boolean invoke(Instruction i){return i.getOpcode().name().startsWith("INVOKE");}
  static boolean detailOwner(String s){return s.endsWith("/DetailActivity;")||s.endsWith("/VideoDetailFragment;");}
  static List<String> targets(Path p){String a="("+AWEME+")V";return version(p).equals("48.0.2")?List.of(PROFILE+"->qY"+a,PROFILE+"->xA"+a):List.of(PROFILE+"->MA"+a,PROFILE+"->SY"+a);}
  static boolean navType(String s){for(String t:NAV_TYPES)if(s.contains(t))return true;return false;}
  static boolean identityType(String s){return s.contains(AWEME)||s.contains(USER)||s.contains(NAV);}
  static boolean navEvidence(Method m){if(navType(sig(m)))return true;MethodImplementation b=m.getImplementation();if(b==null)return false;for(Instruction i:b.getInstructions())for(Reference r:refs(i)){if(r instanceof TypeReference t&&navType(t.getType()))return true;if(r instanceof FieldReference f&&(navType(f.getDefiningClass())||navType(f.getType())))return true;if(r instanceof MethodReference x&&(navType(x.getDefiningClass())||navType(x.getReturnType())||x.getParameterTypes().stream().anyMatch(a->navType(a.toString()))))return true;}return false;}
  static boolean identityEvidence(Method m){if(identityType(sig(m)))return true;MethodImplementation b=m.getImplementation();if(b==null)return false;for(Instruction i:b.getInstructions())for(Reference r:refs(i)){if(r instanceof TypeReference t&&identityType(t.getType()))return true;if(r instanceof FieldReference f&&(identityType(f.getDefiningClass())||identityType(f.getType())))return true;if(r instanceof MethodReference x&&(identityType(x.getDefiningClass())||identityType(x.getReturnType())||x.getParameterTypes().stream().anyMatch(a->identityType(a.toString()))))return true;}return false;}
  static String declarationOnlyReason(ClassDef c,Method m){if((m.getAccessFlags()&0x400)!=0)return "abstract";if((m.getAccessFlags()&0x100)!=0)return "native";if((c.getAccessFlags()&0x200)!=0)return "interface";return "no-implementation";}
  static final class Scan {
    final Set<String> targets=new TreeSet<>(),callers=new TreeSet<>(),primaryInvoked=new TreeSet<>(),calleeBodies=new TreeSet<>(),detailInvoked=new TreeSet<>(),navBodies=new TreeSet<>(),pageUidBodies=new TreeSet<>(),detailOwners=new TreeSet<>(),linkedDeclarations=new TreeSet<>(),detailBodies=new TreeSet<>(),edges=new TreeSet<>();
    String pageType,pageGetter; long classes,methods,insns;
  }
  static void each(Path apk,java.util.function.Consumer<ClassDef> c)throws IOException{HostDexIndex.visit(List.of(apk.toString()),c);}
  static void discover(Path apk,Scan s)throws Exception{
    Set<String> expected=new TreeSet<>(targets(apk));Map<String,Integer> targetDeclarations=new HashMap<>();int[] pageCount={0};
    each(apk,c->{s.classes++;String owner=c.getType();if(detailOwner(owner))s.detailOwners.add(owner);for(Method m:c.getMethods()){
      s.methods++;String ms=sig(m),mk=key(m);if(owner.equals(PROFILE)&&expected.contains(ms)){s.targets.add(mk);targetDeclarations.merge(ms,1,Integer::sum);}
      if(owner.equals(BASE)&&m.getName().equals("getParam")&&m.getParameterTypes().isEmpty()){pageCount[0]++;s.pageType=m.getReturnType();s.pageGetter=mk;}
      MethodImplementation b=m.getImplementation();if(b==null||!appOwner(owner))continue;
      for(Instruction i:b.getInstructions()){s.insns++;if(!invoke(i))continue;for(Reference r:refs(i))if(r instanceof MethodReference mr&&expected.contains(sig(mr)))s.callers.add(mk);}
    }});
    for(String t:expected){int count=targetDeclarations.getOrDefault(t,0);assertEquals("required exact profile click/dispatch declaration missing or ambiguous: "+t,1,count);}
    assertEquals("BaseFeedPageParams.getParam() must resolve exactly once",1,pageCount[0]);assertNotNull("getParam return descriptor unresolved",s.pageType);assertTrue("unexpected void getParam return",!s.pageType.equals("V"));
    assertEquals("both exact click candidates must be declared",2,s.targets.size());
    assertTrue("direct caller cap exceeded; narrow selection before reporting",s.callers.size()<=MAX_CALLERS);
    // Zero direct callers is a concrete diagnostic outcome, not a reason to erase the report.
    // The final report records the missing edge; it is not proof of runtime reachability.
  }
  static void expand(Path apk,Scan s)throws Exception{
    Set<String> primary=new HashSet<>(s.targets);primary.addAll(s.callers);int[] detailCount={0};
    each(apk,c->{String owner=c.getType();for(Method m:c.getMethods()){String mk=key(m);MethodImplementation b=m.getImplementation();if(b==null)continue;
      if(primary.contains(mk))for(Instruction i:b.getInstructions())if(invoke(i))for(Reference r:refs(i))if(r instanceof MethodReference mr&&appOwner(mr.getDefiningClass())){String callee=key(mr.getDefiningClass(),sig(mr));s.primaryInvoked.add(callee);s.edges.add(mk.replace('\n',' ') + " -> " + callee.replace('\n',' '));}
      if(s.detailOwners.contains(owner)){s.detailBodies.add(mk);detailCount[0]++;for(Instruction i:b.getInstructions())if(invoke(i))for(Reference r:refs(i))if(r instanceof MethodReference mr&&appOwner(mr.getDefiningClass())){String callee=key(mr.getDefiningClass(),sig(mr));s.detailInvoked.add(callee);s.edges.add(mk.replace('\n',' ') + " -> " + callee.replace('\n',' '));}}
    }});
    assertTrue("detail class count cap exceeded",s.detailOwners.size()<=MAX_DETAIL_CLASSES);assertTrue("detail body-candidate cap exceeded",detailCount[0]<=MAX_DETAIL_BODIES);assertTrue("static call-edge cap exceeded",s.edges.size()<=MAX_EDGES);
    Set<String> linked=new HashSet<>(s.primaryInvoked);linked.addAll(s.detailInvoked);
    each(apk,c->{for(Method m:c.getMethods()){String mk=key(m);if(linked.contains(mk))s.linkedDeclarations.add(mk);if(linked.contains(mk)&&appOwner(c.getType())&&(navEvidence(m)||identityEvidence(m))){s.navBodies.add(mk);if(s.primaryInvoked.contains(mk))s.calleeBodies.add(mk);}if(c.getType().equals(s.pageType)&&m.getName().equals("getUid")&&m.getParameterTypes().isEmpty())s.pageUidBodies.add(mk);}});
    assertEquals("actual getParam return class must have one no-arg getUid",1,s.pageUidBodies.size());assertTrue("direct navigation producer/receiver method cap exceeded",s.navBodies.size()<=MAX_NAV_METHODS);
  }
  static String ann(Annotatable a){StringJoiner j=new StringJoiner(" | ");for(Annotation x:a.getAnnotations()){StringBuilder b=new StringBuilder(x.getType()).append("@visibility=").append(x.getVisibility());for(AnnotationElement e:x.getElements()){EncodedValue v=e.getValue();b.append(' ').append(e.getName()).append('=').append(v);}j.add(b);}return j.length()==0?"-":j.toString();}
  static final class Out implements AutoCloseable {final OutputStream o;long n;Out(Path p)throws IOException{Files.createDirectories(p.getParent());o=Files.newOutputStream(p,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);}void line(String s)throws IOException{byte[] b=(s.replace("\r","\\r").replace("\n","\\n").replace("\t","\\t")+"\n").getBytes(StandardCharsets.UTF_8);if(n+b.length>CAP)throw new IOException("8 MiB report cap exceeded; incomplete report rejected");o.write(b);n+=b.length;}public void close()throws IOException{o.close();}}
  static void emitBody(Out o,Method m,MethodImplementation b)throws IOException{String s=sig(m);o.line("BODY_BEGIN "+s+" registers="+b.getRegisterCount());int idx=0,addr=0;for(Instruction i:b.getInstructions()){StringBuilder x=new StringBuilder("INSN index=").append(idx).append(" address=").append(addr).append(" codeUnits=").append(i.getCodeUnits()).append(" opcode=").append(i.getOpcode().name());if(i instanceof OneRegisterInstruction z)x.append(" A=").append(z.getRegisterA());if(i instanceof TwoRegisterInstruction z)x.append(" B=").append(z.getRegisterB());if(i instanceof ThreeRegisterInstruction z)x.append(" C=").append(z.getRegisterC());if(i instanceof FiveRegisterInstruction z)x.append(" n=").append(z.getRegisterCount()).append(" regsCtoG=").append(z.getRegisterC()).append(',').append(z.getRegisterD()).append(',').append(z.getRegisterE()).append(',').append(z.getRegisterF()).append(',').append(z.getRegisterG());if(i instanceof RegisterRangeInstruction z)x.append(" n=").append(z.getRegisterCount()).append(" start=").append(z.getStartRegister());if(i instanceof NarrowLiteralInstruction z)x.append(" literal=").append(z.getNarrowLiteral());if(i instanceof WideLiteralInstruction z)x.append(" wideLiteral=").append(z.getWideLiteral());if(i instanceof OffsetInstruction z)x.append(" offset=").append(z.getCodeOffset()).append(" target=").append(addr+z.getCodeOffset());for(Reference r:refs(i)){if(r instanceof StringReference z)x.append(" refString=\"").append(z.getString().replace("\n","\\n")).append('"');else if(r instanceof MethodReference z)x.append(" refMethod=").append(sig(z));else if(r instanceof FieldReference z)x.append(" refField=").append(fs(z));else if(r instanceof TypeReference z)x.append(" refType=").append(z.getType());else x.append(" ref=").append(r);}if(i instanceof SwitchPayload z)for(SwitchElement e:z.getSwitchElements())x.append(" switch(key:").append(e.getKey()).append(",targetOffset:").append(e.getOffset()).append(')');o.line(x.toString());addr+=i.getCodeUnits();idx++;}int nt=0,nh=0;for(TryBlock<? extends ExceptionHandler> t:b.getTryBlocks()){nt++;o.line("TRY start="+t.getStartCodeAddress()+" codeUnits="+t.getCodeUnitCount());for(ExceptionHandler e:t.getExceptionHandlers()){nh++;o.line("CATCH type="+e.getExceptionType()+" handler="+e.getHandlerCodeAddress());}}o.line("BODY_END "+s+" instructionCount="+idx+" codeUnits="+addr+" tryBlocks="+nt+" handlers="+nh);}
  static void analyze(Path apk,Scan s,Path report)throws Exception{
    Set<String> bodyKeys=new TreeSet<>(s.targets);bodyKeys.addAll(s.callers);bodyKeys.addAll(s.calleeBodies);bodyKeys.addAll(s.navBodies);bodyKeys.addAll(s.pageUidBodies);bodyKeys.addAll(s.detailBodies);bodyKeys.add(s.pageGetter);
    Set<String> owners=new TreeSet<>(s.detailOwners);owners.add(PROFILE);owners.add(BASE);owners.add(s.pageType);for(String k:bodyKeys)owners.add(k.substring(0,k.indexOf('\n')));
    Set<String> required=new TreeSet<>(s.targets);required.addAll(s.callers);required.addAll(s.detailBodies);required.addAll(s.pageUidBodies);required.add(s.pageGetter);
    Set<String> foundOwners=new HashSet<>(),rendered=new HashSet<>(),declared=new HashSet<>(),declarationOnly=new HashSet<>();List<String> failures=new ArrayList<>();int[] counts={0,0};
    try(Out o=new Out(report)){
      o.line("PROFILE REGION CLICK-DETAIL DISCOVERY; static DEX only; no host execution; version="+version(apk));o.line("sampleBytes="+Files.size(apk)+" sha256="+sha(apk)+" expectedSha256="+expectedSha(apk)+" HostDexIndex.identity="+HostDexIndex.identity(List.of(apk.toString()))+" expectedDexIdentity="+expectedDex(apk));
      o.line("exactTargetMethods="+targets(apk)+"; directCallerMethods="+s.callers.size()+"; directNavigationProducerReceiverCandidates="+s.navBodies.size()+"; detailClasses="+s.detailOwners.size()+"; detailBodyCandidates="+s.detailBodies.size());
      o.line("selection=both exact profile-fragment methods with full signatures; every app method containing an invoke of either exact signature; one-hop app callees of those methods and exact detail bodies whose declarations/body reference Activity, Intent, Bundle, DetailNavArgModel, Aweme, or User; all declarations and methods directly referencing those navigation types or Aweme/User/DetailNavArgModel in exact DetailActivity/VideoDetailFragment classes; exact BaseFeedPageParams.getParam() declaration and its APK-resolved return class/getUid methods. No broad name/keyword scan.");
      o.line("hardCaps reportBytes="+CAP+" directCallerMethods="+MAX_CALLERS+" navigationMethods="+MAX_NAV_METHODS+" detailClasses="+MAX_DETAIL_CLASSES+" detailBodyCandidates="+MAX_DETAIL_BODIES+" staticCallEdges="+MAX_EDGES+"; cap breaches, missing required concrete bodies, duplicate/unresolved selected declarations, or incomplete selected concrete bodies fail; failed output is preserved only as .partial.txt, never a complete report.");
      o.line("BASE_FEED_PAGE_PARAMS getParam signature="+s.pageGetter.substring(s.pageGetter.indexOf('\n')+1)+" actualReturnType="+s.pageType+" (resolved from this APK; not hardcoded)");
      o.line("DIRECT_CALLER_KEYS_BEGIN");for(String k:s.callers)o.line("DIRECT_CALLER "+k.replace('\n',' '));o.line("DIRECT_CALLER_KEYS_END");o.line("STATIC_CALL_EDGES_BEGIN");for(String e:s.edges)o.line("CALL_EDGE "+e);o.line("STATIC_CALL_EDGES_END");o.line("NAVIGATION_METHOD_KEYS_BEGIN");for(String k:s.navBodies)o.line("NAVIGATION_METHOD "+k.replace('\n',' '));o.line("NAVIGATION_METHOD_KEYS_END");o.line("DETAIL_CLASS_KEYS_BEGIN");for(String c:s.detailOwners)o.line("DETAIL_CLASS "+c);o.line("DETAIL_CLASS_KEYS_END");
      o.line("BODY_SELECTION_KEYS_BEGIN");for(String k:bodyKeys)o.line("BODY_KEY "+k.replace('\n',' '));o.line("BODY_SELECTION_KEYS_END");
      o.line("REQUIRED_BODY_KEYS_BEGIN");for(String k:required)o.line("REQUIRED_BODY "+k.replace('\n',' '));o.line("REQUIRED_BODY_KEYS_END");
      each(apk,c->{String owner=c.getType();if(!owners.contains(owner))return;foundOwners.add(owner);try{
        o.line("CLASS_BEGIN type="+owner+" flags="+c.getAccessFlags()+" super="+c.getSuperclass()+" interfaces="+c.getInterfaces());o.line("ANNOTATIONS CLASS "+owner+" "+ann(c));boolean fullDetail=s.detailOwners.contains(owner);if(fullDetail||owner.equals(PROFILE)||owner.equals(BASE)||owner.equals(s.pageType))for(Field f:c.getFields()){String fss=fs(f);o.line("FIELD "+fss+" flags="+f.getAccessFlags()+" initial="+String.valueOf(f.getInitialValue()));o.line("ANNOTATIONS FIELD "+fss+" "+ann(f));}
        int mc=0,mb=0;for(Method m:c.getMethods()){
          String ms=sig(m),mk=key(m);boolean bodySelected=bodyKeys.contains(mk);
          boolean selected=fullDetail||bodySelected||(owner.equals(s.pageType)&&m.getName().equals("getUid"));if(!selected)continue;
          MethodImplementation impl=m.getImplementation();o.line("METHOD_DECL "+ms+" flags="+m.getAccessFlags()+" body="+(impl!=null));o.line("ANNOTATIONS METHOD "+ms+" "+ann(m));mc++;
          if(bodySelected&&!declared.add(mk))failures.add("duplicate selected declaration: "+ms);
          if(impl==null){String reason=declarationOnlyReason(c,m);o.line("DECLARATION_ONLY "+ms+" flags="+m.getAccessFlags()+" reason="+reason+" selected="+bodySelected+" required="+required.contains(mk));if(bodySelected)declarationOnly.add(mk);if(bodySelected&&reason.equals("no-implementation"))failures.add("selected concrete declaration has no implementation: "+ms);if(required.contains(mk))failures.add("required concrete body missing: "+ms+" reason="+reason);}
          else if(bodySelected){emitBody(o,m,impl);mb++;rendered.add(mk);}
        }
        o.line("CLASS_END type="+owner+" selectedDeclarations="+mc+" completeBodies="+mb);counts[0]+=mc;counts[1]+=mb;
      }catch(IOException e){throw new UncheckedIOException(e);}});
      for(String owner:owners)if(!foundOwners.contains(owner))o.line("MISSING_EXACT_CLASS "+owner);
      for(String k:bodyKeys){String ms=k.substring(k.indexOf(10)+1);if(!declared.contains(k)){o.line("UNRESOLVED_DECLARATION "+ms);failures.add("selected declaration unresolved: "+ms);}else if(!declarationOnly.contains(k)&&!rendered.contains(k))failures.add("selected concrete body was not emitted: "+ms);}
      Set<String> linked=new TreeSet<>(s.primaryInvoked);linked.addAll(s.detailInvoked);
      for(String k:linked)if(!s.linkedDeclarations.contains(k)&&!bodyKeys.contains(k))o.line("UNRESOLVED_DECLARATION "+k.substring(k.indexOf(10)+1)+" boundary=one-hop-invoke; no hierarchy or implementation search");
      o.line("CHAIN_LIMITATION: direct DEX references are static evidence, not proof of runtime navigation, same author UID, or region UI rendering. A missing direct edge or independently loaded detail identity leaves profile-click -> detail -> same-author-UID -> region-UI unproven.");
      o.line("SUMMARY exactClasses="+foundOwners.size()+" missingClasses="+(owners.size()-foundOwners.size())+" emittedDeclarations="+counts[0]+" selectedDeclarations="+declared.size()+" selectedConcreteBodies="+rendered.size()+" selectedDeclarationOnly="+declarationOnly.size()+" selectedKeys="+bodyKeys.size()+" directCallers="+s.callers.size()+" navMethods="+s.navBodies.size()+" detailCandidates="+s.detailBodies.size()+" reportBytesBeforeSummary="+o.n);
      for(String failure:failures)o.line("INCOMPLETE "+failure);
      if(!failures.isEmpty())throw new IllegalStateException("incomplete selected evidence: "+failures);
      if(declared.size()!=bodyKeys.size()||rendered.size()+declarationOnly.size()!=declared.size())throw new IllegalStateException("selected declaration/body accounting mismatch");
      o.line("END: complete instruction bodies for all selected concrete methods; selected declaration-only and unresolved boundaries explicitly identified; cap enforced; static DEX only; no app execution.");
    }catch(Exception e){if(Files.exists(report))Files.move(report,report.resolveSibling(report.getFileName().toString().replace(".txt",".partial.txt")),StandardCopyOption.REPLACE_EXISTING);throw e;}
  }
  static void verify(Path p)throws Exception{assertTrue("Missing private sample "+p,Files.isRegularFile(p));assertEquals("wrong APK size",expectedBytes(p),Files.size(p));if(version(p).equals("48.0.4"))assertEquals("wrong APK SHA-256",expectedSha(p),sha(p));assertEquals("wrong DEX identity",expectedDex(p),HostDexIndex.identity(List.of(p.toString())));}
  @Test(timeout=1800000L) public void emitBoundedTwoVersionProfileClickDetailEvidence()throws Exception{
    Path d=Path.of(System.getProperty("toki.profile.region.samples","../validation/feed"));List<String> failures=new ArrayList<>();
    for(String v:List.of("48.0.2","48.0.4")){
      Path p=d.resolve("tiktok-global-"+v+".apk"),report=Path.of("build/reports/tests/profile-region-click-detail/"+v+".txt");String phase="verify";
      try{Files.deleteIfExists(report);verify(p);Scan s=new Scan();phase="discover";discover(p,s);phase="expand";expand(p,s);phase="analyze";analyze(p,s,report);assertTrue("report cap",Files.size(report)<=CAP);System.out.println("PROFILE_REGION_CLICK_DETAIL_REPORT "+report+" bytes="+Files.size(report));}
      catch(Exception|AssertionError e){failures.add(v+" phase="+phase+" "+e);try(Out o=new Out(report.resolveSibling(v+".failure.txt"))){o.line("FAILED version="+v+" phase="+phase+" "+e);o.line("NOT_COMPLETE: see any .partial.txt evidence; no complete report asserted.");}e.printStackTrace(System.err);}
    }
    assertTrue("dual-version diagnostic failure(s): "+failures,failures.isEmpty());
  }
}
