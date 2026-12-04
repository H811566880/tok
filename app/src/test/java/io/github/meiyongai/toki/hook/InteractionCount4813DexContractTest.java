package io.github.meiyongai.toki.hook;

import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.NarrowLiteralInstruction;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.junit.Test;
import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

/** Verifies the production 48.1.3 count mappings against the pinned APK, only in explicit CI. */
public class InteractionCount4813DexContractTest {
    private static final String IDENTITY = "ff5d9ae18cc41880e6aaa1765beb624213ca54abe01a4f9883c5b8d2a64c2e32";
    private static final String APK_SHA = "4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10";
    private static final String PARAMS = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;";
    private static final String SLOT = "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;";
    private static final String TEXT = "Lcom/bytedance/tux/input/TuxTextView;";

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[1024 * 1024];
            for (int n; (n = input.read(buffer)) >= 0;) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder();
        for (byte value : digest.digest()) result.append(String.format("%02x", value));
        return result.toString();
    }

    private static final String VIEW="Landroid/view/View;";
    private static final String UI="Lcom/bytedance/assem/arch/reused/ReusedUIAssem;";
    private static final String UISLOT="Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;";
    private static final String STATS="Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;";
    private static final String AWEME="Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
    private static final String FIND=VIEW+"->findViewById(I)"+VIEW;
    private static final String CONTENT=UISLOT+"->getContentView()"+VIEW;
    private static final String[] OWNERS={
        "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
        "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;",
        "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;",
        "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;"
    };
    private static final String[] HELPERS={"LX/07TZ;",null,"LX/07YG;","LX/07ZF;"};
    private record Member(int flags,boolean body) {}
    private record Binding(int id,String field) {}
    private record Node(int at,Map<Integer,String> values,String pending) {}
    private static void concrete(String sig,Map<String,Member> methods) {
        Member m=methods.get(sig);assertNotNull("Missing exact member: "+sig,m);
        assertTrue("public "+sig,(m.flags()&1)!=0);
        assertEquals("concrete instance "+sig,0,m.flags()&(8|0x100|0x400));
        assertTrue("implementation "+sig,m.body());
    }
    private static void field(String sig,Map<String,Integer> fields) {
        assertTrue("Missing exact field: "+sig,fields.containsKey(sig));
        int flags=fields.get(sig);assertTrue("public "+sig,(flags&1)!=0);
        assertEquals("instance "+sig,0,flags&8);
    }
    private static int arg(org.jf.dexlib2.iface.instruction.Instruction i,int n) {
        if(i instanceof org.jf.dexlib2.iface.instruction.FiveRegisterInstruction r && r.getRegisterCount()>n)
            return n==0?r.getRegisterC():n==1?r.getRegisterD():-1;
        if(i instanceof org.jf.dexlib2.iface.instruction.RegisterRangeInstruction r && r.getRegisterCount()>n)
            return r.getStartRegister()+n;
        return -1;
    }
    private static void root(Method m) {
        var body=m.getImplementation();assertNotNull(body);
        var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();body.getInstructions().forEach(code::add);
        assertEquals("exact direct root delegate",3,code.size());
        assertTrue(code.get(0).getOpcode().name().startsWith("INVOKE_VIRTUAL"));
        assertEquals(UI+"->getContainerView()"+VIEW,((ReferenceInstruction)code.get(0)).getReference().toString());
        assertEquals(body.getRegisterCount()-1,arg(code.get(0),0));
        assertEquals("MOVE_RESULT_OBJECT",code.get(1).getOpcode().name());
        assertEquals("RETURN_OBJECT",code.get(2).getOpcode().name());
        assertEquals(((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(1)).getRegisterA(),
            ((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(2)).getRegisterA());
    }
    /** Bounded path-sensitive registers: constants may be hoisted across branches (share).
     * Each state is one reachable path; never combine a const on one branch with a put on another.
     * Labels require native parameter/slot view -> find -> result -> exact Tux cast -> exact owner/helper put.
     */
    private static Set<Binding> bindings(Method m,String getter,String helper) {
        var body=m.getImplementation();assertNotNull(body);
        assertTrue("CFG fixture requires no hidden exception edges",body.getTryBlocks().isEmpty());
        var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();body.getInstructions().forEach(code::add);
        var address=new HashMap<Integer,Integer>();var offsets=new ArrayList<Integer>();int pc=0;
        for(int at=0;at<code.size();at++){address.put(pc,at);offsets.add(pc);pc+=code.get(at).getCodeUnits();}
        var seed=Map.of(body.getRegisterCount()-2,"self",body.getRegisterCount()-1,"view");
        var queue=new ArrayDeque<Node>();queue.add(new Node(0,seed,null));
        var seen=new HashSet<Node>();var found=new HashSet<Binding>();
        String owner=m.getDefiningClass();
        Set<Integer> ids=Set.of(2131370390,2131368080,2131368083,2131373066,2131392232);
        while(!queue.isEmpty()) {
            Node node=queue.removeFirst();if(!seen.add(node))continue;
            assertTrue("bounded native binding CFG",seen.size()<50000);
            int at=node.at();var i=code.get(at);String op=i.getOpcode().name();
            assertFalse("switch requires an explicit CFG implementation",op.contains("SWITCH"));
            var values=new HashMap<>(node.values());String pending=null;
            String ref=i instanceof ReferenceInstruction r?r.getReference().toString():null;
            if(op.startsWith("INVOKE")) {
                if(CONTENT.equals(ref)&&"self".equals(values.get(arg(i,0))))pending="view";
                else if(helper!=null && (owner+"->"+getter+"()"+helper).equals(ref)
                    && "self".equals(values.get(arg(i,0))))pending="helper";
                else if(FIND.equals(ref)&&"view".equals(values.get(arg(i,0)))) {
                    String id=values.get(arg(i,1));if(id!=null&&id.startsWith("id:"))pending="find:"+id.substring(3);
                }
            } else if(op.equals("IPUT_OBJECT") && i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction r) {
                String label=values.get(r.getRegisterA());
                if(label!=null&&label.startsWith("label:")&&(helper==null?"self":"helper").equals(values.get(r.getRegisterB()))
                    &&ref!=null&&ref.endsWith(":"+TEXT))found.add(new Binding(Integer.parseInt(label.substring(6)),ref));
            } else if(op.equals("CHECK_CAST") && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction r) {
                String label=values.get(r.getRegisterA());
                values.remove(r.getRegisterA());
                if(TEXT.equals(ref)&&label!=null&&label.startsWith("find:"))values.put(r.getRegisterA(),"label:"+label.substring(5));
                else if(TEXT.equals(ref)&&label!=null&&label.startsWith("label:"))values.put(r.getRegisterA(),label);
            } else if(i.getOpcode().setsRegister() && i instanceof org.jf.dexlib2.iface.instruction.OneRegisterInstruction r) {
                String value=null;
                if(op.equals("MOVE_RESULT_OBJECT"))value=node.pending();
                else if(op.startsWith("MOVE_OBJECT") && i instanceof org.jf.dexlib2.iface.instruction.TwoRegisterInstruction move)value=values.get(move.getRegisterB());
                else if(op.startsWith("CONST") && i instanceof NarrowLiteralInstruction literal && ids.contains(literal.getNarrowLiteral()))value="id:"+literal.getNarrowLiteral();
                values.remove(r.getRegisterA());if(i.getOpcode().setsWideRegister())values.remove(r.getRegisterA()+1);
                if(value!=null)values.put(r.getRegisterA(),value);
            }
            var successors=new ArrayList<Integer>();
            if(!op.startsWith("RETURN")&&!op.equals("THROW")&&!op.startsWith("GOTO")&&at+1<code.size())successors.add(at+1);
            if(i instanceof org.jf.dexlib2.iface.instruction.OffsetInstruction branch) {
                Integer target=address.get(offsets.get(at)+branch.getCodeOffset());assertNotNull("CFG target",target);successors.add(target);
            }
            for(int next:successors)queue.add(new Node(next,Map.copyOf(values),pending));
        }
        return found;
    }
    private static void counter(Method m,String field) {
        var code=new ArrayList<org.jf.dexlib2.iface.instruction.Instruction>();m.getImplementation().getInstructions().forEach(code::add);
        assertEquals("exact long field getter",2,code.size());
        assertEquals("IGET_WIDE",code.get(0).getOpcode().name());
        assertEquals(field,((ReferenceInstruction)code.get(0)).getReference().toString());
        var get=(org.jf.dexlib2.iface.instruction.TwoRegisterInstruction)code.get(0);
        assertEquals(m.getImplementation().getRegisterCount()-1,get.getRegisterB());
        assertEquals("RETURN_WIDE",code.get(1).getOpcode().name());
        assertEquals(get.getRegisterA(),((org.jf.dexlib2.iface.instruction.OneRegisterInstruction)code.get(1)).getRegisterA());
    }

    private static List<Instruction> code(Method m) {
        assertNotNull("complete method body: "+m,m.getImplementation());
        var out=new ArrayList<Instruction>();m.getImplementation().getInstructions().forEach(out::add);return out;
    }
    private static Map<Integer,Integer> addresses(List<Instruction> code) {
        var result=new HashMap<Integer,Integer>();int pc=0;
        for(int n=0;n<code.size();n++){result.put(pc,n);pc+=code.get(n).getCodeUnits();}return result;
    }
    private static List<Integer> successors(List<Instruction> code,Map<Integer,Integer> addresses,int at) {
        var i=code.get(at);String op=i.getOpcode().name();
        assertFalse("no implicit switch edges",op.contains("SWITCH"));
        var result=new ArrayList<Integer>();
        if(!op.startsWith("RETURN")&&!op.equals("THROW")&&!op.startsWith("GOTO")&&at+1<code.size())result.add(at+1);
        if(i instanceof OffsetInstruction branch) {
            int pc=0;for(int n=0;n<at;n++)pc+=code.get(n).getCodeUnits();
            Integer target=addresses.get(pc+branch.getCodeOffset());assertNotNull("exact CFG target",target);result.add(target);
        }
        return result;
    }
    private record GetterNode(int at,Map<Integer,String> values,boolean read,boolean initialized,boolean nullPath) {}
    /** All reachable normal returns come from the exact self cache; all helper creation
     * paths construct and store the same helper. No bag-of-references acceptance. */
    private static void cacheGetter(Method m,String cache,String helper) {
        var body=m.getImplementation();assertNotNull(body);assertTrue(body.getTryBlocks().isEmpty());
        var code=code(m);var addresses=addresses(code);
        var queue=new ArrayDeque<GetterNode>();
        queue.add(new GetterNode(0,Map.of(body.getRegisterCount()-1,"self"),false,false,false));
        var seen=new HashSet<GetterNode>();boolean hit=false,initialized=false,nullable=false;int returns=0;
        while(!queue.isEmpty()) {
            var node=queue.removeFirst();if(!seen.add(node))continue;assertTrue("bounded getter CFG",seen.size()<2000);
            int at=node.at();var i=code.get(at);String op=i.getOpcode().name();
            String ref=i instanceof ReferenceInstruction r?r.getReference().toString():null;
            var values=new HashMap<>(node.values());boolean read=node.read(),init=node.initialized();
            if(op.equals("RETURN_OBJECT")&&i instanceof OneRegisterInstruction r) {
                String value=values.get(r.getRegisterA());assertTrue("getter must read self cache",read);
                if(helper==null&&"null".equals(value)) { assertTrue("null only on the tested cache-null arm",node.nullPath());nullable=true; }
                else assertEquals("exact cache, not another helper/label", "cache",value);
                if(init)initialized=true;else hit=true;returns++;
            } else if(op.equals("IGET_OBJECT")&&i instanceof TwoRegisterInstruction r) {
                boolean exact=cache.equals(ref)&&"self".equals(values.get(r.getRegisterB()));
                values.remove(r.getRegisterA());if(exact){values.put(r.getRegisterA(),"cache");read=true;}
            } else if(op.equals("NEW_INSTANCE")&&i instanceof OneRegisterInstruction r) {
                values.remove(r.getRegisterA());if(helper!=null&&helper.equals(ref))values.put(r.getRegisterA(),"fresh");
            } else if(op.equals("INVOKE_DIRECT")&&helper!=null&&(helper+"-><init>()V").equals(ref)) {
                int receiver=arg(i,0);if("fresh".equals(values.get(receiver)))values.put(receiver,"constructed");
            } else if(op.equals("IPUT_OBJECT")&&i instanceof TwoRegisterInstruction r&&cache.equals(ref)) {
                assertEquals("self cache receiver","self",values.get(r.getRegisterB()));
                assertEquals("cache receives the constructed exact helper","constructed",values.get(r.getRegisterA()));init=true;
            } else if(i.getOpcode().setsRegister()&&i instanceof OneRegisterInstruction r) {
                String value=null;
                if(op.startsWith("MOVE_OBJECT")&&i instanceof TwoRegisterInstruction move)value=values.get(move.getRegisterB());
                else if(op.startsWith("CONST")&&i instanceof NarrowLiteralInstruction literal&&literal.getNarrowLiteral()==0)value="null";
                values.remove(r.getRegisterA());if(i.getOpcode().setsWideRegister())values.remove(r.getRegisterA()+1);
                if(value!=null)values.put(r.getRegisterA(),value);
            }
            // Only the pre-initialization branch selects cache hit/miss. The real
            // helper initializer also branches on context/feature values after its cache put.
            if (!init && (op.equals("IF_EQZ") || op.equals("IF_NEZ")) && i instanceof OneRegisterInstruction branch) {
                assertTrue("cache branch must follow an exact self-cache read", read);
                assertEquals("cache branch must inspect that exact cache value", "cache", values.get(branch.getRegisterA()));
            }
            var next=successors(code,addresses,at);
            for(int target:next) {
                boolean nullPath=node.nullPath();
                if(i instanceof OneRegisterInstruction r&&"cache".equals(values.get(r.getRegisterA()))
                    &&(op.equals("IF_EQZ")||op.equals("IF_NEZ"))) {
                    boolean branch=target!=at+1;nullPath=op.equals("IF_EQZ")==branch;
                }
                queue.add(new GetterNode(target,Map.copyOf(values),read,init,nullPath));
            }
        }
        assertTrue("at least one normal return",returns>0);assertTrue("cache-hit return",hit);
        if(helper!=null)assertTrue("cache-miss creation returns the same cache",initialized);
        else assertTrue("comment has its explicit null return",nullable);
    }
    private static void erasedInputCast(Method m) {
        var first=code(m).get(0);assertEquals("CHECK_CAST",first.getOpcode().name());
        assertEquals(PARAMS,((ReferenceInstruction)first).getReference().toString());
        assertEquals(m.getImplementation().getRegisterCount()-1,((OneRegisterInstruction)first).getRegisterA());
    }
    private static String sig(Method m) {
        return m.getDefiningClass()+"->"+m.getName()+"("+
            m.getParameterTypes().stream().map(Object::toString).reduce("",String::concat)+")"+m.getReturnType();
    }
    private static String inherited(String owner,String name,Map<String,String> parents,Map<String,Member> methods) {
        var seen=new HashSet<String>();
        for(String current=owner;current!=null&&seen.add(current);current=parents.get(current)) {
            String candidate=current+"->"+name+"()"+VIEW;
            if(methods.containsKey(candidate)){concrete(candidate,methods);return candidate;}
        }
        throw new AssertionError("Missing inherited "+owner+"->"+name);
    }
    private static void productionShape() {
        assertEquals(IDENTITY,HostSymbols.HOST_4813_IDENTITY);
        var specs=InteractionCountContract.INSTANCE.getSpecs4813();assertEquals(4,specs.size());
        String[] names={"like","comment","favorite","share"};
        String[] counters={"getDiggCount","getCommentCount","getCollectCount","getShareCount"};
        String[] getters={"et","et","at","nt"};String[] fields={"LJFF",null,"LJI","LJI"};
        for(int n=0;n<4;n++) {
            var spec=specs.get(n);assertEquals(names[n],spec.getName());assertEquals(counters[n],spec.getCounter());
            assertEquals(OWNERS[n],"L"+spec.getClassName().replace('.','/')+";");assertEquals("Y1",spec.getBindName());
            assertTrue(spec.getErased());assertEquals(getters[n],spec.getTextAccessor());assertEquals(fields[n],spec.getTextField());
        }
    }
    @Test public void ordinaryRunsPinTheComplete4813CountCatalog() { productionShape(); }
    @Test public void pinned4813DexProvesFourCompleteGetterHelperAndTextFieldCfgs() throws Exception {
        if(!"1".equals(System.getenv("TOKI_VERIFY_4813")))return;
        Path apk=Path.of("../validation/feed/tiktok-global-48.1.3.apk");
        assertTrue("explicit verification requires complete pinned APK",Files.isRegularFile(apk));
        assertEquals(APK_SHA,sha256(apk));List<String> paths=List.of(apk.toAbsolutePath().toString());
        assertEquals(IDENTITY,HostDexIndex.identity(paths));productionShape();
        var relevant=new HashSet<String>(List.of(OWNERS));relevant.addAll(List.of(SLOT,UISLOT,UI,PARAMS,AWEME,STATS,TEXT));
        for(String helper:HELPERS)if(helper!=null)relevant.add(helper);
        var parents=new HashMap<String,String>();var methods=new HashMap<String,Member>();var fields=new HashMap<String,Integer>();
        var flags=new HashMap<String,Integer>();var observed=new HashSet<String>();
        var nativeBindings=new HashMap<String,Set<Binding>>();var checkedGetters=new HashSet<String>();
        var checkedRoots=new HashSet<String>();var checkedBinds=new HashSet<String>();var checkedCounters=new HashSet<String>();
        var specs=InteractionCountContract.INSTANCE.getSpecs4813();
        String[] caches={"LLLI","LLLFFI","LLLF","LLLF"};
        String[] statsFields={"diggCount","commentCount","collectCount","shareCount"};
        // Evaluate bodies in the callback; store only Strings/ints/records afterwards.
        HostDexIndex.visit(paths,type->{
            parents.put(type.getType(),type.getSuperclass());if(!relevant.contains(type.getType()))return;
            observed.add(type.getType());flags.put(type.getType(),type.getAccessFlags());
            for(var f:type.getFields())fields.put(f.toString(),f.getAccessFlags());
            for(Method m:type.getMethods()) {
                String exact=sig(m);methods.put(exact,new Member(m.getAccessFlags(),m.getImplementation()!=null));
                for(int n=0;n<4;n++) {
                    var spec=specs.get(n);String owner=OWNERS[n],helper=HELPERS[n];
                    if(exact.equals(owner+"->"+spec.getTextAccessor()+"()"+(helper==null?TEXT:helper))) {
                        cacheGetter(m,owner+"->"+caches[n]+":"+(helper==null?TEXT:helper),helper);checkedGetters.add(owner);
                    }
                    if(exact.equals(owner+"->onViewCreated("+VIEW+")V"))nativeBindings.put(owner,bindings(m,spec.getTextAccessor(),helper));
                    if(exact.equals(owner+"->Yn()"+VIEW)){root(m);checkedRoots.add(owner);}
                    if(exact.equals(owner+"->Y1(Ljava/lang/Object;)V")){erasedInputCast(m);checkedBinds.add(owner);}
                    if(exact.equals(STATS+"->"+spec.getCounter()+"()J")) {
                        counter(m,STATS+"->"+statsFields[n]+":J");checkedCounters.add(spec.getCounter());
                    }
                }
            }
        });
        assertEquals(relevant,observed);assertEquals(UISLOT,parents.get(SLOT));assertEquals(UI,parents.get(UISLOT));
        assertEquals(Set.of(OWNERS),checkedGetters);assertEquals(Set.of(OWNERS),checkedRoots);assertEquals(Set.of(OWNERS),checkedBinds);
        assertEquals(Set.of("getDiggCount","getCommentCount","getCollectCount","getShareCount"),checkedCounters);
        concrete(SLOT+"->Ws("+PARAMS+")V",methods);
        concrete(PARAMS+"->getAweme()"+AWEME,methods);concrete(AWEME+"->getStatistics()"+STATS,methods);
        for(int n=0;n<4;n++) {
            var spec=specs.get(n);String owner=OWNERS[n],helper=HELPERS[n];assertEquals(SLOT,parents.get(owner));
            assertTrue("public concrete count owner",(flags.get(owner)&1)!=0&&(flags.get(owner)&(0x100|0x400))==0);
            for(String member:List.of("Y1(Ljava/lang/Object;)V","Yn()"+VIEW,"onViewCreated("+VIEW+")V",
                spec.getTextAccessor()+"()"+(helper==null?TEXT:helper)))concrete(owner+"->"+member,methods);
            concrete((n==1?SLOT:owner)+"->Ws("+PARAMS+")V",methods);
            if(n==1)assertFalse("comment inherits Ws; do not invent an override",methods.containsKey(owner+"->Ws("+PARAMS+")V"));
            assertEquals(UISLOT+"->getContentView()"+VIEW,inherited(owner,"getContentView",parents,methods));
            assertEquals(UI+"->getContainerView()"+VIEW,inherited(owner,"getContainerView",parents,methods));
            field(owner+"->"+caches[n]+":"+(helper==null?TEXT:helper),fields);
            String label=helper==null?owner+"->LLLFFI:"+TEXT:helper+"->"+spec.getTextField()+":"+TEXT;
            if(helper!=null){assertTrue("public exact helper",(flags.get(helper)&1)!=0);field(label,fields);}
            Set<Binding> expected=n==1?Set.of(new Binding(0x7f0a1890,label),new Binding(0x7f0a1893,label)):
                Set.of(new Binding(n==0?0x7f0a2196:n==2?0x7f0a2c0a:0x7f0a76e8,label));
            assertEquals("whole reachable native binding CFG: "+owner,expected,nativeBindings.get(owner));
            concrete(STATS+"->"+spec.getCounter()+"()J",methods);field(STATS+"->"+statsFields[n]+":J",fields);
        }
        var chain=new HashSet<String>();for(String type=TEXT;type!=null&&chain.add(type);type=parents.get(type)){}
        assertTrue("native count labels are TextViews",chain.contains("Landroid/widget/TextView;"));
    }

    private static ImmutableFieldReference fref(String owner,String name,String type) {
        return new ImmutableFieldReference(owner,name,type);
    }
    private static ImmutableMethodReference mref(String owner,String name,List<String> args,String result) {
        return new ImmutableMethodReference(owner,name,args,result);
    }
    private static Method lifecycleFixture(List<? extends Instruction> instructions) {
        var body=new ImmutableMethodImplementation(7,instructions,List.of(),List.of());
        return new ImmutableMethod(OWNERS[0],"onViewCreated",List.of(new ImmutableMethodParameter(VIEW,Set.of(),null)),
            "V",1,Set.of(),Set.of(),body);
    }
    private static List<Instruction> likeBindingFixture() {
        return new ArrayList<>(List.of(
            new ImmutableInstruction31i(Opcode.CONST,0,0x7f0a2196),
            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,2,6,0,0,0,0,mref(VIEW,"findViewById",List.of("I"),VIEW)),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,1),
            new ImmutableInstruction21c(Opcode.CHECK_CAST,1,new ImmutableTypeReference(TEXT)),
            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,1,5,0,0,0,0,mref(OWNERS[0],"et",List.of(),HELPERS[0])),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,2),
            new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,2,fref(HELPERS[0],"LJFF",TEXT)),
            new ImmutableInstruction10x(Opcode.RETURN_VOID)));
    }
    private static void expectedLikeBinding(Method method) {
        assertEquals(Set.of(new Binding(0x7f0a2196,HELPERS[0]+"->LJFF:"+TEXT)),bindings(method,"et",HELPERS[0]));
    }
    @Test public void nativeBindingCfgRejectsWrongReceiversCastsClobbersAndFields() {
        expectedLikeBinding(lifecycleFixture(likeBindingFixture()));
        for(int variant=0;variant<6;variant++) {
            var code=likeBindingFixture();
            switch(variant) {
                case 0 -> code.set(1,new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,2,4,0,0,0,0,mref(VIEW,"findViewById",List.of("I"),VIEW)));
                case 1 -> code.set(3,new ImmutableInstruction10x(Opcode.NOP));
                case 2 -> code.set(3,new ImmutableInstruction21c(Opcode.CHECK_CAST,1,new ImmutableTypeReference(VIEW)));
                case 3 -> code.add(6,new ImmutableInstruction11n(Opcode.CONST_4,1,0));
                case 4 -> code.set(6,new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,2,fref(HELPERS[0],"WRONG",TEXT)));
                case 5 -> code.set(4,new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,1,4,0,0,0,0,mref(OWNERS[0],"et",List.of(),HELPERS[0])));
                default -> throw new AssertionError();
            }
            Method bad=lifecycleFixture(code);assertThrows(AssertionError.class,()->expectedLikeBinding(bad));
        }
    }
    @Test public void nativeBindingCfgNeverCombinesMutuallyExclusiveBranches() {
        var code=likeBindingFixture();
        // Arm A owns only the ID then exits. Arm B does all other work with no ID.
        // const/find/cast/IPUT all exist in the method, but no single path binds a label.
        code.add(0,new ImmutableInstruction21t(Opcode.IF_EQZ,3,8));
        code.add(2,new ImmutableInstruction30t(Opcode.GOTO_32,15));
        assertTrue(bindings(lifecycleFixture(code),"et",HELPERS[0]).isEmpty());
        assertThrows(AssertionError.class,()->expectedLikeBinding(lifecycleFixture(code)));
    }
    private static Method getterFixture(String name,String returns,int registers,List<? extends Instruction> instructions) {
        return new ImmutableMethod(OWNERS[0],name,List.of(),returns,1,Set.of(),Set.of(),
            new ImmutableMethodImplementation(registers,instructions,List.of(),List.of()));
    }
    private static List<Instruction> helperGetterFixture() {
        var cache=fref(OWNERS[0],"LLLI",HELPERS[0]);
        return new ArrayList<>(List.of(
            new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,3,cache),
            new ImmutableInstruction21t(Opcode.IF_NEZ,0,9),
            new ImmutableInstruction21c(Opcode.NEW_INSTANCE,1,new ImmutableTypeReference(HELPERS[0])),
            new ImmutableInstruction35c(Opcode.INVOKE_DIRECT,1,1,0,0,0,0,mref(HELPERS[0],"<init>",List.of(),"V")),
            new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,3,cache),
            new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,3,cache),
            new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)));
    }
    @Test public void completeGetterCfgRejectsBranchOnForeignRegisterDespiteLaterSelfReload() {
        String cache=OWNERS[0]+"->LLLI:"+HELPERS[0];
        var code=helperGetterFixture();
        code.set(1,new ImmutableInstruction21t(Opcode.IF_NEZ,2,9));
        assertThrows(AssertionError.class,
            ()->cacheGetter(getterFixture("et",HELPERS[0],4,code),cache,HELPERS[0]));
    }
    @Test public void completeGetterCfgRejectsWrongCacheConstructorReceiverAndReturn() {
        String cache=OWNERS[0]+"->LLLI:"+HELPERS[0];
        cacheGetter(getterFixture("et",HELPERS[0],4,helperGetterFixture()),cache,HELPERS[0]);
        for(int variant=0;variant<5;variant++) {
            var code=helperGetterFixture();
            switch(variant) {
                case 0 -> code.set(0,new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,2,fref(OWNERS[0],"LLLI",HELPERS[0])));
                case 1 -> code.set(2,new ImmutableInstruction21c(Opcode.NEW_INSTANCE,1,new ImmutableTypeReference(HELPERS[2])));
                case 2 -> code.set(3,new ImmutableInstruction35c(Opcode.INVOKE_DIRECT,1,1,0,0,0,0,mref(HELPERS[2],"<init>",List.of(),"V")));
                case 3 -> code.set(4,new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,2,fref(OWNERS[0],"LLLI",HELPERS[0])));
                case 4 -> code.set(6,new ImmutableInstruction11x(Opcode.RETURN_OBJECT,1));
                default -> throw new AssertionError();
            }
            Method bad=getterFixture("et",HELPERS[0],4,code);
            assertThrows(AssertionError.class,()->cacheGetter(bad,cache,HELPERS[0]));
        }
        var label=fref(OWNERS[0],"LLLFFI",TEXT);String expected=label.toString();
        List<Instruction> comment=new ArrayList<>(List.of(new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,1,label),
            new ImmutableInstruction21t(Opcode.IF_EQZ,0,3),new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0),
            new ImmutableInstruction11n(Opcode.CONST_4,0,0),new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)));
        cacheGetter(getterFixture("et",TEXT,2,comment),expected,null);
        comment.set(0,new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,1,fref(OWNERS[0],"LLLIIII",TEXT)));
        assertThrows(AssertionError.class,()->cacheGetter(getterFixture("et",TEXT,2,comment),expected,null));
    }
}
