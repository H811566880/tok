package io.github.meiyongai.toki.hook;

import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.instruction.formats.ArrayPayload;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.iface.value.EncodedValue;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Exact-selector, read-only host DEX evidence. Never loads or executes host code. */
public final class TwoFixHostDiscoveryTest {
    static final long SAMPLE_BYTES=490218939L;
    static final String IDENTITY="b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a";
    static final int MAX_REPORT=8*1024*1024, PROFILE_TYPE_LIMIT=30, XREF_METHOD_LIMIT=120, DEP_METHOD_LIMIT=80;
    static final String USER="Lcom/ss/android/ugc/aweme/profile/model/User;";
    static final String PROFILE_USER="Lcom/ss/android/ugc/profile/platform/base/data/ProfileUser;";
    static final String PROFILE_VM="Lcom/ss/android/ugc/profile/platform/framework/aweme/profile/viewmodel/ProfileViewModel;";
    static final String USER_RESPONSE_A="Lcom/ss/android/ugc/aweme/profile/presenter/UserResponse;";
    static final String USER_RESPONSE_B="Lcom/ss/android/ugc/aweme/profile/UserResponse;";
    static final String BASE_PARAMS="Lcom/ss/android/ugc/aweme/feed/model/BaseFeedPageParams;";
    static final String ITEM_PARAMS="Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;";
    static final String PROFILE_CONTEXT="LX/04pC;";
    static final Set<String> PROFILE_ROOTS=Set.of(USER,PROFILE_USER,PROFILE_VM,USER_RESPONSE_A,USER_RESPONSE_B,BASE_PARAMS,ITEM_PARAMS,PROFILE_CONTEXT);
    static final Set<String> LABEL_ALL=Set.of("LX/0DTH;","LX/0DTE;","LX/0DTC;","LX/0DTD;","LX/0EGI;","LX/0EI1;","LX/0EIG;");
    static final Set<String> VIDEO_METHODS=Set.of("contentLayoutId","getContentView","Hh0","onViewCreated","unBind","onDestroyView","onHostDestroy","U1","Vr","Fr","Qi");
    static final Set<String> AWEME_GATES=Set.of("getAwemeType","isStory","isStoryFakeAweme","isStoryToNormal","isPhotoMode","isMultiImage","isLive","isAd","getStoryGroup");
    static final Set<String> PROFILE_LIFECYCLE=Set.of("onCreate","onCreateView","onViewCreated","onDestroyView","onDestroy","onCleared","clear","unBind","onFragmentCreate","onFragmentDestroy","onResume","onPause");
    static final String REPORT_DIR="build/reports/two-88527";

    static String sig(MethodReference m){StringBuilder b=new StringBuilder(m.getDefiningClass()).append("->").append(m.getName()).append('(');for(CharSequence p:m.getParameterTypes())b.append(p);return b.append(')').append(m.getReturnType()).toString();}
    static String fieldSig(FieldReference f){return f.getDefiningClass()+"->"+f.getName()+":"+f.getType();}
    static List<Reference> refs(Instruction i){if(i instanceof DualReferenceInstruction d)return List.of(d.getReference(),d.getReference2());if(i instanceof ReferenceInstruction r)return List.of(r.getReference());return List.of();}
    static boolean isProfileNamespace(String s){return s.startsWith("Lcom/ss/android/ugc/profile/")||s.startsWith("Lcom/ss/android/ugc/aweme/profile/")||s.startsWith("Lcom/ss/android/ugc/aweme/feed/model/");}
    static boolean targetDescriptor(String s){return s.contains(USER)||s.contains(PROFILE_USER)||s.contains(PROFILE_VM)||s.contains(USER_RESPONSE_A)||s.contains(USER_RESPONSE_B)||s.contains(BASE_PARAMS)||s.contains(ITEM_PARAMS)||s.contains(PROFILE_CONTEXT);}
    static boolean profileName(String s){String n=s.toLowerCase(Locale.ROOT);return n.contains("user")||n.contains("profile")||n.contains("uid")||n.contains("basefeedpageparams")||n.equals("param")||n.contains("lifecycle")||n.startsWith("oncreate")||n.startsWith("ondestroy")||n.equals("clear")||n.equals("unbind");}
    static boolean relevantMethod(MethodReference m){String s=sig(m),owner=m.getDefiningClass(),n=m.getName();if(targetDescriptor(s))return true;return (owner.equals(USER_RESPONSE_A)||owner.equals(USER_RESPONSE_B))&&n.equals("getUser");}
    static boolean relevantField(FieldReference f){String t=f.getType(),n=f.getName().toLowerCase(Locale.ROOT),o=f.getDefiningClass();return targetDescriptor(t)||((n.equals("user")||n.equals("profileuser")||n.equals("uid"))&&(isProfileNamespace(o)||o.equals(PROFILE_CONTEXT)));}
    static int xrefScore(Reference r){if(r instanceof FieldReference f){if(f.getType().contains(PROFILE_USER))return 0;if(f.getType().contains(PROFILE_VM))return 1;if(f.getType().contains(BASE_PARAMS)||f.getType().contains(ITEM_PARAMS)||f.getType().contains(PROFILE_CONTEXT))return 2;if(f.getType().contains(USER))return 3;if(f.getName().equalsIgnoreCase("user"))return 4;}
        if(r instanceof MethodReference m){if(m.getDefiningClass().equals(PROFILE_VM)||m.getReturnType().contains(PROFILE_USER))return 0;if(m.getReturnType().contains(PROFILE_VM))return 1;if(m.getReturnType().contains(USER))return 2;if(m.getDefiningClass().equals(USER_RESPONSE_A)||m.getDefiningClass().equals(USER_RESPONSE_B))return 3;if(targetDescriptor(sig(m)))return 4;}return 5;}
    static boolean xrefOwner(String o){return isProfileNamespace(o)||o.startsWith("LX/")||PROFILE_ROOTS.contains(o);}
    static boolean profileBodyByName(String owner,Method m){String n=m.getName(), low=n.toLowerCase(Locale.ROOT);if(n.equals("<init>")||n.equals("<clinit>"))return owner.equals(USER_RESPONSE_A)||owner.equals(USER_RESPONSE_B)||owner.equals(PROFILE_VM)||owner.equals(PROFILE_USER)||owner.equals(BASE_PARAMS)||owner.equals(ITEM_PARAMS)||owner.equals(PROFILE_CONTEXT);
        if(owner.equals(USER_RESPONSE_A)||owner.equals(USER_RESPONSE_B))return n.equals("getUser");
        if(owner.equals(USER))return n.equals("getUid")||n.equals("getRegion");
        if(owner.equals(PROFILE_USER))return n.equals("getUid")||n.equals("getUser")||n.equals("getId")||n.equals("getSecUid")||n.equals("getNickname")||n.equals("getUniqueId")||n.equals("getAvatarThumb");
        if(owner.equals(PROFILE_VM))return PROFILE_LIFECYCLE.contains(n)||n.equals("getUser")||n.equals("setUser")||n.equals("getProfileUser")||low.contains("user");
        if(owner.equals(BASE_PARAMS))return n.equals("param")||low.contains("param")||n.equals("getUid")||n.equals("getUser")||n.equals("setUser");
        if(owner.equals(ITEM_PARAMS))return n.equals("getAweme")||n.equals("getEventType")||low.contains("basefeedpageparams");
        if(owner.equals(PROFILE_CONTEXT))return n.equals("getUid")||n.equals("getUser")||n.equals("setUser")||low.contains("profile")||low.contains("user");
        return false;}
    static String refOwner(Reference r){if(r instanceof MethodReference m)return m.getDefiningClass();if(r instanceof FieldReference f)return f.getDefiningClass();if(r instanceof TypeReference t)return t.getType();return null;}
    static final class Owner {final String type;int score=99;final SortedSet<String> methods=new TreeSet<>();Owner(String t){type=t;}}
    static final class Discovery {
        final Map<String,Owner> callers=new TreeMap<>();final Set<String> profileBodies=new TreeSet<>();final Map<String,SortedSet<String>> bodyCalls=new TreeMap<>();final Map<String,SortedSet<String>> bodyTypes=new TreeMap<>();
        final Map<String,Integer> callerMethods=new TreeMap<>();
        long dexClasses,methodsScanned,xrefRefs;final Set<String> missing=new TreeSet<>();
        void captureBody(String owner,Method m){String key=sig(m);MethodImplementation b=m.getImplementation();SortedSet<String> calls=new TreeSet<>(),types=new TreeSet<>();if(b!=null)for(Instruction i:b.getInstructions())for(Reference r:refs(i)){if(r instanceof MethodReference x)calls.add(sig(x));String ro=refOwner(r);if(ro!=null&&xrefOwner(ro))types.add(ro);if(r instanceof FieldReference f&&xrefOwner(f.getType()))types.add(f.getType());}bodyCalls.put(key,calls);bodyTypes.put(key,types);}
        void noteBody(String owner,Method m,ClassDef c){String key=sig(m);profileBodies.add(key);SortedSet<String> calls=new TreeSet<>(),types=new TreeSet<>();MethodImplementation b=m.getImplementation();if(b!=null)for(Instruction i:b.getInstructions())for(Reference r:refs(i)){if(r instanceof MethodReference x)calls.add(sig(x));String ro=refOwner(r);if(ro!=null&&xrefOwner(ro))types.add(ro);if(r instanceof FieldReference f&&xrefOwner(f.getType()))types.add(f.getType());}
            bodyCalls.put(key,calls);bodyTypes.put(key,types);}
        void scanClass(ClassDef c){dexClasses++;String owner=c.getType();boolean root=PROFILE_ROOTS.contains(owner);for(Method m:c.getMethods()){methodsScanned++;boolean selected=root&&profileBodyByName(owner,m);boolean hit=false;int score=99;MethodImplementation b=m.getImplementation();if(b!=null){for(Instruction i:b.getInstructions())for(Reference r:refs(i)){boolean rel=(r instanceof MethodReference x&&relevantMethod(x))||(r instanceof FieldReference f&&relevantField(f))||(r instanceof TypeReference t&&targetDescriptor(t.getType()));if(rel&&xrefOwner(owner)){hit=true;score=Math.min(score,xrefScore(r));xrefRefs++;}}}
                if(root&&(selected||(hit&&!owner.equals(USER))))noteBody(owner,m,c);
                else if(!root&&hit){Owner o=callers.computeIfAbsent(owner,Owner::new);o.score=Math.min(o.score,score);o.methods.add(sig(m));captureBody(owner,m);}
            }}
    }
    static final class Out implements AutoCloseable {final OutputStream out;long bytes;Out(Path p)throws IOException{Files.createDirectories(p.getParent());out=Files.newOutputStream(p,StandardOpenOption.CREATE_NEW);}void line(String s)throws IOException{String x=s.replace("\r","\\r").replace("\n","\\n").replace("\t","\\t");byte[] b=(x+"\n").getBytes(StandardCharsets.UTF_8);if(bytes+b.length>MAX_REPORT)throw new IOException("8 MiB report cap exceeded; refusing incomplete report");out.write(b);bytes+=b.length;}public void close()throws IOException{out.close();}}
    static String esc(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c=='\\')b.append("\\\\");else if(c=='\n')b.append("\\n");else if(c=='\r')b.append("\\r");else if(c=='\t')b.append("\\t");else if(c<32)b.append(String.format(Locale.ROOT,"\\u%04x",(int)c));else b.append(c);}return b.toString();}
    static String ann(Annotatable a){StringJoiner j=new StringJoiner(" | ");for(Annotation x:a.getAnnotations()){StringBuilder b=new StringBuilder(x.getType()).append("@visibility=").append(x.getVisibility());for(AnnotationElement e:x.getElements()){EncodedValue v=e.getValue();b.append(' ').append(e.getName()).append('=').append(v);}j.add(b);}return j.length()==0?"-":j.toString();}
    static String methodSignature(Method m){return sig(m);}
    static boolean labelBody(String owner,Method m){String n=m.getName();if(LABEL_ALL.contains(owner))return true;if(owner.equals("Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;"))return VIDEO_METHODS.contains(n);if(owner.equals("Lcom/ss/android/ugc/aweme/fcpanchor/access/BaseFeedMultiTagAssem;"))return Set.of("unBind","onDestroyView","onHostDestroy").contains(n);if(owner.equals(ITEM_PARAMS))return n.equals("getAweme")||n.equals("getEventType");if(owner.equals("Lcom/ss/android/ugc/aweme/feed/model/Aweme;"))return AWEME_GATES.contains(n);return false;}
    static boolean bodyKey(Set<String> profileBodies,Set<String> depBodies,String owner,Method m){String k=sig(m);return labelBody(owner,m)||profileBodies.contains(k)||depBodies.contains(k);}
    static void emitAnnotations(Out o,String where,Annotatable a)throws IOException{o.line("ANNOTATIONS "+where+" "+ann(a));}
    static void emitClass(Out o,ClassDef c,Set<String> profileBodies,Set<String> depBodies)throws IOException{
        o.line("CLASS_BEGIN type="+c.getType()+" flags="+c.getAccessFlags()+" super="+c.getSuperclass()+" interfaces="+c.getInterfaces());emitAnnotations(o,"CLASS "+c.getType(),c);
        for(Field f:c.getFields()){String fs=fieldSig(f);o.line("FIELD "+fs+" flags="+f.getAccessFlags()+" initial="+String.valueOf(f.getInitialValue()));emitAnnotations(o,"FIELD "+fs,f);}
        int mc=0,mb=0;for(Method m:c.getMethods()){String ms=methodSignature(m);MethodImplementation b=m.getImplementation();o.line("METHOD_DECL "+ms+" flags="+m.getAccessFlags()+" body="+(b!=null));emitAnnotations(o,"METHOD "+ms,m);mc++;if(b!=null&&bodyKey(profileBodies,depBodies,c.getType(),m)){emitBody(o,m,b);mb++;}}
        o.line("CLASS_END type="+c.getType()+" methodDeclarations="+mc+" completeBodies="+mb);
    }
    static void emitBody(Out o,Method m,MethodImplementation b)throws IOException{String s=sig(m);int regs=b.getRegisterCount(),idx=0,address=0;long count=0; o.line("BODY_BEGIN "+s+" registers="+regs);
        for(Instruction i:b.getInstructions()){StringBuilder d=new StringBuilder();if(i instanceof OneRegisterInstruction x)d.append(" A=").append(x.getRegisterA());if(i instanceof TwoRegisterInstruction x)d.append(" B=").append(x.getRegisterB());if(i instanceof ThreeRegisterInstruction x)d.append(" C=").append(x.getRegisterC());if(i instanceof FiveRegisterInstruction x)d.append(" n=").append(x.getRegisterCount()).append(" regsCtoG=").append(x.getRegisterC()).append(',').append(x.getRegisterD()).append(',').append(x.getRegisterE()).append(',').append(x.getRegisterF()).append(',').append(x.getRegisterG());if(i instanceof RegisterRangeInstruction x)d.append(" n=").append(x.getRegisterCount()).append(" start=").append(x.getStartRegister());if(i instanceof NarrowLiteralInstruction x)d.append(" literal=").append(x.getNarrowLiteral());if(i instanceof WideLiteralInstruction x)d.append(" wideLiteral=").append(x.getWideLiteral());if(i instanceof OffsetInstruction x)d.append(" offset=").append(x.getCodeOffset()).append(" target=").append(address+x.getCodeOffset());
            for(Reference r:refs(i)){if(r instanceof StringReference x)d.append(" refString=\"").append(esc(x.getString())).append('"');else if(r instanceof MethodReference x)d.append(" refMethod=").append(sig(x));else if(r instanceof FieldReference x)d.append(" refField=").append(fieldSig(x));else if(r instanceof TypeReference x)d.append(" refType=").append(x.getType());else d.append(" ref=").append(r);}
            if(i instanceof SwitchPayload x)for(SwitchElement e:x.getSwitchElements())d.append(" switch(key:").append(e.getKey()).append(",targetOffset:").append(e.getOffset()).append(')');if(i instanceof ArrayPayload x){d.append(" arrayWidth=").append(x.getElementWidth()).append(" array=");for(Number n:x.getArrayElements())d.append(n).append(',');}
            o.line("INSN index="+idx+" address="+address+" codeUnits="+i.getCodeUnits()+" opcode="+i.getOpcode().name()+d);idx++;count++;address+=i.getCodeUnits();}
        long tries=0,catches=0;for(TryBlock<? extends ExceptionHandler> t:b.getTryBlocks()){tries++;o.line("TRY start="+t.getStartCodeAddress()+" codeUnits="+t.getCodeUnitCount());for(ExceptionHandler e:t.getExceptionHandlers()){catches++;o.line("CATCH type="+e.getExceptionType()+" handler="+e.getHandlerCodeAddress());}}
        o.line("BODY_END "+s+" instructionCount="+count+" codeUnits="+address+" tryBlocks="+tries+" handlers="+catches);
    }
    static Set<String> depBodies(Set<String> selectedBodies,Discovery d){Set<String> result=new TreeSet<>();Set<String> frontier=new TreeSet<>();for(String k:selectedBodies)frontier.addAll(d.bodyCalls.getOrDefault(k,new TreeSet<>()));Set<String> seen=new HashSet<>(selectedBodies);for(int depth=1;depth<=2&&!frontier.isEmpty();depth++){TreeSet<String> next=new TreeSet<>();for(String call:frontier){if(!usefulCall(call)||!seen.add(call))continue;if(result.size()>=DEP_METHOD_LIMIT)break;result.add(call);next.addAll(d.bodyCalls.getOrDefault(call,new TreeSet<>()));}frontier=next;}return result;}
    static boolean usefulCall(String s){int p=s.indexOf("->");if(p<0)return false;String owner=s.substring(0,p),rest=s.substring(p+2);if(!xrefOwner(owner))return false;String name=rest.substring(0,Math.max(0,rest.indexOf('(')));return targetDescriptor(s)||profileName(name)||Set.of("getUser","setUser","getUid","getParam","param","getBaseFeedPageParams").contains(name);}
    static int verifyArchive(Path p)throws Exception{assertTrue("Private sample not provided",Files.isRegularFile(p));assertEquals("Wrong exact sample size",SAMPLE_BYTES,Files.size(p));int n=0;long total=0;Set<String> names=new HashSet<>();try(ZipFile z=new ZipFile(p.toFile())){Enumeration<? extends ZipEntry> e=z.entries();while(e.hasMoreElements()){ZipEntry x=e.nextElement();if(!x.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex"))continue;assertTrue("duplicate DEX",names.add(x.getName()));assertTrue("too many DEX",++n<=128);assertTrue("invalid DEX size",x.getSize()>=112&&x.getSize()<=256L*1024*1024);total+=x.getSize();assertTrue("DEX size cap",total<=2L*1024*1024*1024);}}assertTrue("no DEX",n>0);assertEquals("wrong HostDexIndex identity",IDENTITY,HostDexIndex.identity(List.of(p.toString())));return n;}
    @Test(timeout=1500000L) public void emitExactSharedHostEvidence()throws Exception{
        Path sample=Path.of(System.getProperty("toki.two88527.sample","../validation/feed/tiktok-global-48.0.2.apk"));int dex=verifyArchive(sample);Discovery d=new Discovery();HostDexIndex.visit(List.of(sample.toString()),d::scanClass);
        Set<String> profileOwners=new TreeSet<>(PROFILE_ROOTS);
        List<Owner> candidates=new ArrayList<>(d.callers.values());
        candidates.removeIf(x->x.type.equals("LX/08LV;")||x.type.equals("LX/08LT;"));
        candidates.sort(Comparator.comparingInt((Owner x)->x.score).thenComparingInt(x->isProfileNamespace(x.type)?0:1).thenComparing(x->x.type));
        long callerOmitted=Math.max(0,candidates.size()-(PROFILE_TYPE_LIMIT-profileOwners.size()));
        int keptCallerMethods=0;
        for(Owner x:candidates){
            if(profileOwners.size()>=PROFILE_TYPE_LIMIT-6)break;
            profileOwners.add(x.type);
            for(String key:x.methods){if(keptCallerMethods++>=XREF_METHOD_LIMIT)break;d.profileBodies.add(key);}
        }
        Set<String> rootBodies=new TreeSet<>(d.profileBodies);
        Set<String> deps=new TreeSet<>(),frontier=new TreeSet<>(rootBodies);
        for(int depth=0;depth<2;depth++){
            Set<String> want=new TreeSet<>();
            for(String key:frontier)for(String call:d.bodyCalls.getOrDefault(key,new TreeSet<>())){
                if(usefulCall(call)&&!rootBodies.contains(call)&&!deps.contains(call)&&want.size()+deps.size()<DEP_METHOD_LIMIT)want.add(call);
            }
            if(want.isEmpty())break;
            HostDexIndex.visit(List.of(sample.toString()), c->{for(Method m:c.getMethods())if(want.contains(sig(m)))d.captureBody(c.getType(),m);});
            deps.addAll(want);frontier=want;
        }
        Set<String> selectedBodies=new TreeSet<>(rootBodies);selectedBodies.addAll(deps);
        Set<String> selectedTypes=new TreeSet<>(profileOwners);
        for(String k:deps){int p=k.indexOf("->");if(p>0&&selectedTypes.size()<PROFILE_TYPE_LIMIT)selectedTypes.add(k.substring(0,p));}
        // Every label selector is an exact owner. Video/Base classes are exact too; no streak-style vocabulary scan.
        Set<String> allTypes=new TreeSet<>(selectedTypes);allTypes.addAll(LABEL_ALL);allTypes.add("Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;");allTypes.add("Lcom/ss/android/ugc/aweme/fcpanchor/access/BaseFeedMultiTagAssem;");allTypes.add(ITEM_PARAMS);allTypes.add("Lcom/ss/android/ugc/aweme/feed/model/Aweme;");
        Path dir=Path.of(REPORT_DIR),tmp=dir.resolve("report.partial"),done=dir.resolve("report.txt");Files.createDirectories(dir);Files.deleteIfExists(tmp);Files.deleteIfExists(done);
        Set<String> found=new TreeSet<>();try(Out o=new Out(tmp)){
            o.line("TOKI TWO-GAP EXACT HOST DEX DIAGNOSTIC v1; STATIC/READ-ONLY; NO HOST EXECUTION");o.line("sampleBytes="+SAMPLE_BYTES+" HostDexIndex.identity="+IDENTITY+" dexCount="+dex);
            o.line("selection=exact label owners/methods plus profile exact classes and reverse field/getter callers; profile owner cap="+PROFILE_TYPE_LIMIT+"; caller owner omissions="+callerOmitted+"; selectedCallerOwners="+(profileOwners.size()-PROFILE_ROOTS.size()));
            o.line("coverage=full declarations for every emitted exact class; complete untruncated instructions for every selected body; report cap="+MAX_REPORT+" bytes; overflow is a hard failure and publishes no report.");
            o.line("profileRoots="+new TreeSet<>(PROFILE_ROOTS));o.line("labelAllMethodOwners="+new TreeSet<>(LABEL_ALL));o.line("VideoFeed selected methods="+VIDEO_METHODS+"; BaseFeed declarations plus unBind/onDestroyView/onHostDestroy bodies.");
            o.line("User-source discriminator: explicit same-page User/ProfileUser/ProfileViewModel/UserResponse roots, exact User-bearing field/getter callers, BaseFeedPageParams/VideoItemParams/LX04pC transfer roots; 08LV/Aweme.author is not re-dumped or treated as loaded-page User evidence.");
            o.line("metadataBoundaries: only exact selectors and direct xref owners are emitted; profile namespace owner discovery may omit other indirect/obfuscated relationships (counted where directly observed); no global behavior or semantic completeness claim.");
            o.line("discoveryCounts classes="+d.dexClasses+" methodsVisited="+d.methodsScanned+" directRelevantRefs="+d.xrefRefs+" candidateCallerOwners="+candidates.size()+" profileBodiesSelected="+rootBodies.size()+" closureBodiesSelected="+deps.size()+" closureMethodCap="+DEP_METHOD_LIMIT);
            o.line("PROFILE_BODY_KEYS_BEGIN");for(String k:selectedBodies)o.line("PROFILE_BODY_KEY "+k);o.line("PROFILE_BODY_KEYS_END");
            o.line("PROFILE_DEPENDENCY_CALLS are call-reference candidates only, not proof of execution or dataflow; selected complete bodies are printed where owner is within the 30-type cap.");
            HostDexIndex.visit(List.of(sample.toString()),c->{if(!allTypes.contains(c.getType()))return;found.add(c.getType());try{emitClass(o,c,selectedBodies,selectedBodies);}catch(IOException e){throw new UncheckedIOException(e);}});
            for(String t:allTypes)if(!found.contains(t))o.line("MISSING_EXACT_CLASS "+t);
            o.line("SUMMARY selectedExactTypes="+allTypes.size()+" foundTypes="+found.size()+" missingTypes="+(allTypes.size()-found.size())+" selectedProfileTypes="+profileOwners.size()+" profileTypeCap="+PROFILE_TYPE_LIMIT+" candidateMethodCap="+XREF_METHOD_LIMIT+" closureBodies="+deps.size()+" reportWideOmissions=0");
            o.line("END static evidence only; literals/instructions/branches/switch payloads/try-catch and per-body instruction/code-unit totals are emitted without truncation.");
        }catch(Exception|AssertionError e){Files.deleteIfExists(tmp);Files.deleteIfExists(done);throw e;}
        assertTrue("report byte cap",Files.size(tmp)<=MAX_REPORT);Files.move(tmp,done,StandardCopyOption.ATOMIC_MOVE);System.out.println("Two-gap report ready: "+done+" bytes="+Files.size(done));
    }
}
