import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import io.github.meiyongai.toki.hook.HostDexIndex;

/** Read-only, bounded diagnostic for the pinned TikTok 48.0.4 code set. */
public final class Tiktok4813Diagnostic {
  static final String[] SYMBOLS={"COMMENT_TRANSLATION","TRANSLATION_REVERSE","DM_TRANSLATE","DM_AUTO_TRANSLATE","DM_TRANSLATE_BIND","DM_SELF_CHECK"};
  static final String[] INTERACTIONS={"VideoDiggAssem","VideoCommentAssem","VideoFavoriteAssem","VideoShareAssem"};
  static final String AUTHOR="Lcom/ss/android/ugc/aweme/feed/assem/videoauthorinfo/VideoAuthorInfoRelationAssem;";
  static final String DESC="Lcom/ss/android/ugc/aweme/feed/assem/desc/VideoDescAssem;";
  static final String[] SEEDS={"translation","translate","comment_translation","auto_translate","self_check","bind","nickname","nick_name","create_time","publish_time","digg_count","comment_count","favorite_count","share_count","getAutoScrollAbility enterFrom="};
  static final int MAX_CANDIDATE_CLASSES=240, MAX_METHODS=8000;
  static final long METHOD_BYTES_BUDGET=60_000_000L;
  static long methodBytes=0; static int omittedMethods=0, omittedClasses=0, selectedMethods=0;
  static final Map<String,Map<String,Object>> classes=new TreeMap<>();
  static final Map<String,Integer> allShapeCounts=new TreeMap<>();
  static final Map<String,Set<String>> shapeSymbols=new TreeMap<>();
  static final Set<String> expectedLiterals=new TreeSet<>();
  static final Set<String> candidateTypes=new TreeSet<>();
  static final Set<String> dexEntries=new TreeSet<>();
  static final Set<String> getterReturnTypes=new TreeSet<>();
  static int classCount=0, methodCount=0;
  static String escape(String s){
    StringBuilder b=new StringBuilder();for(char ch:s.toCharArray()){
      if(ch==34||ch==92)b.append((char)92).append(ch);
      else if(ch<32)b.append((char)92).append('u').append(String.format("%04x",(int)ch));
      else b.append(ch);
    }return b.toString();
  }
  static String json(Object x){
    if(x==null)return "null"; if(x instanceof String s)return "\""+escape(s)+"\"";
    if(x instanceof Number||x instanceof Boolean)return x.toString();
    if(x instanceof Map<?,?> m){StringJoiner j=new StringJoiner(",","{","}"); for(var e:m.entrySet())j.add(json(e.getKey().toString())+":"+json(e.getValue())); return j.toString();}
    if(x instanceof Iterable<?> a){StringJoiner j=new StringJoiner(",","[","]"); for(Object v:a)j.add(json(v));return j.toString();}
    return json(x.toString());
  }
  static String sig(Method m){StringBuilder b=new StringBuilder("("); for(CharSequence p:m.getParameterTypes())b.append(p); return b.append(')').append(m.getReturnType()).toString();}
  static String methodRef(Method m){return m.getDefiningClass()+"->"+m.getName()+sig(m);}
  static boolean hasNeedle(String s){String l=s.toLowerCase(Locale.ROOT); for(String n:SEEDS)if(l.contains(n))return true;return false;}
  static List<Object> instructions(Method m){
    List<Object> out=new ArrayList<>(); var impl=m.getImplementation(); if(impl==null)return out;
    int offset=0, index=0; for(Instruction in:impl.getInstructions()){
      Map<String,Object> r=new LinkedHashMap<>(); r.put("index",index++);r.put("address",String.format("0x%04x",offset));
      List<Integer> regs=new ArrayList<>();
      if(in instanceof FiveRegisterInstruction q){int[] rr={q.getRegisterC(),q.getRegisterD(),q.getRegisterE(),q.getRegisterF(),q.getRegisterG()};for(int i=0;i<q.getRegisterCount();i++)regs.add(rr[i]);}
      else if(in instanceof RegisterRangeInstruction q){for(int i=0;i<q.getRegisterCount();i++)regs.add(q.getStartRegister()+i);}
      else if(in instanceof ThreeRegisterInstruction q){regs.add(q.getRegisterA());regs.add(q.getRegisterB());regs.add(q.getRegisterC());}
      else if(in instanceof TwoRegisterInstruction q){regs.add(q.getRegisterA());regs.add(q.getRegisterB());}
      else if(in instanceof OneRegisterInstruction q)regs.add(q.getRegisterA());
      r.put("codeUnits",in.getCodeUnits());
      r.put("opcode",in.getOpcode().name());r.put("registers",regs);
      Object literal=null, reference=null; if(in instanceof WideLiteralInstruction q)literal=q.getWideLiteral(); else if(in instanceof NarrowLiteralInstruction q)literal=q.getNarrowLiteral();
      if(in instanceof ReferenceInstruction q){reference=q.getReference().toString(); if(q.getReference() instanceof StringReference s)literal=s.getString();}
      r.put("literal",literal);r.put("reference",reference);
      List<String> branches=new ArrayList<>(); if(in instanceof OffsetInstruction q)branches.add(String.format("0x%04x",offset+q.getCodeOffset()));
      r.put("branchTargets",branches);
      String op=in.getOpcode().name(); r.put("end",op.startsWith("RETURN")||op.equals("THROW")||op.startsWith("GOTO"));
      out.add(r);offset+=in.getCodeUnits();
    } return out;
  }
  static Map<String,Object> snapshot(Method m,String why){
    Map<String,Object> v=new LinkedHashMap<>();v.put("why",why);v.put("descriptor",methodRef(m));v.put("accessFlags",m.getAccessFlags());
    var impl=m.getImplementation();v.put("registerCount",impl==null?0:impl.getRegisterCount());v.put("instructions",instructions(m));v.put("instructionCount",((List<?>)v.get("instructions")).size());v.put("complete",true);v.put("hasImplementation",impl!=null);if(impl!=null){List<String> tries=new ArrayList<>();for(var t:impl.getTryBlocks()){for(var e:t.getExceptionHandlers())tries.add(t.getStartCodeAddress()+":"+t.getCodeUnitCount()+":"+e.getExceptionType()+":"+e.getHandlerCodeAddress());}v.put("tryHandlers",tries);}return v;
  }
  static boolean relevantMethod(Method m,String owner){
    String name=m.getName(), s=sig(m); if(m.getParameterTypes().isEmpty() && !m.getReturnType().equals("V"))return true;
    if(owner.equals(AUTHOR)||owner.equals(DESC)) return Set.of("U1","Rr","hs","onViewCreated").contains(name)||containsFindId(m)||hasNeedle(name);
    if(owner.equals("AUTOSCROLL"))return true;
    for(String n:INTERACTIONS)if(owner.endsWith("/"+n+";"))return Set.of("bs","Yr","js","U1","get","getCount","onViewCreated").contains(name)||hasNeedle(name)||hasCountCall(m);
    return hasNeedle(name)||hasCountCall(m);
  }
  static boolean containsFindId(Method m){if(m.getImplementation()==null)return false;for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction q&&q.getReference() instanceof MethodReference mr&&mr.getName().equals("findViewById"))return true;return false;}
  static boolean hasCountCall(Method m){if(m.getImplementation()==null)return false;for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction q&&q.getReference() instanceof MethodReference mr&&mr.getName().toLowerCase(Locale.ROOT).matches("get.*count.*"))return true;return false;}
  static boolean translationShape(String s){return shapeSymbols.containsKey(s);}
  static final Set<String> followTypes=new TreeSet<>();
  static final Set<String> exactSeeds=Set.of(
    "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/TextTranslateAssem;",
    "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;",
    "Lcom/ss/android/ugc/feed/platform/cell/BaseCellContentComponent;",
    "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;",
    "Lcom/ss/android/ugc/aweme/feed/model/AwemeStatistics;",
    "Lcom/ss/android/ugc/aweme/service/CaptionKevaServiceImpl;",
    "Lcom/ss/android/ugc/aweme/im/chatroom/translation/IMTranslationServiceImpl;",
    "Lcom/bytedance/assem/arch/reused/ReusedUISlotAssem;",
    "Lcom/bytedance/assem/arch/reused/ReusedUIAssem;");
  static boolean shouldFollow(String type){return type!=null && (type.startsWith("LX/") || type.startsWith("Lcom/ss/android/ugc/feed/platform/cell/") || type.startsWith("Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/text/content/"));}
  static void collect(ClassDef c,String why,boolean expand){
    String type=c.getType(); if(classes.containsKey(type))return;
    if(classes.size()>=MAX_CANDIDATE_CLASSES){omittedClasses++;return;}
    Map<String,Object> out=new LinkedHashMap<>();out.put("type",type);out.put("shape",HostDexIndex.shape(c));out.put("literals",HostDexIndex.literals(c));out.put("allMethodHeaders",new ArrayList<String>());out.put("shapeSymbols",shapeSymbols.getOrDefault((String)out.get("shape"),Set.of()));out.put("fields",new ArrayList<String>());out.put("methods",new ArrayList<>());out.put("super",c.getSuperclass());out.put("interfaces",new ArrayList<>(c.getInterfaces()));
    List<String> fs=(List<String>)out.get("fields");for(var f:c.getFields())fs.add(f.getDefiningClass()+"->"+f.getName()+":"+f.getType()+" flags="+f.getAccessFlags());
    if(expand && shouldFollow(c.getSuperclass()))followTypes.add(c.getSuperclass());
    if(expand && type.contains("VideoAuthorInfoRelationAssem")) for(var f:c.getFields()) if(shouldFollow(f.getType()))followTypes.add(f.getType());
    List<Object> ms=(List<Object>)out.get("methods");List<String> selected=new ArrayList<>();
    for(Method m:c.getMethods()){
      ((List<String>)out.get("allMethodHeaders")).add(methodRef(m)+" flags="+m.getAccessFlags());
      if(expand && m.getParameterTypes().isEmpty() && shouldFollow(m.getReturnType()))followTypes.add(m.getReturnType());
      if(selectedMethods>=MAX_METHODS){omittedMethods++;continue;}
      Map<String,Object> snap=snapshot(m,why);String encoded=json(snap);long n=encoded.getBytes(StandardCharsets.UTF_8).length;
      if(methodBytes+n>METHOD_BYTES_BUDGET){omittedMethods++;continue;}
      methodBytes+=n;selectedMethods++;ms.add(snap);selected.add(methodRef(m));
    }
    out.put("selectedDescriptors",selected);out.put("dependencies",HostDexIndex.dependencies(c));
    if(expand) for(String dep:HostDexIndex.dependencies(c))if(shouldFollow(dep))followTypes.add(dep);
    classes.put(type,out);
  }
  static boolean hasAutoScrollMarker(ClassDef c){
    for(Method m:c.getMethods())if(m.getImplementation()!=null)for(Instruction i:m.getImplementation().getInstructions())
      if(i instanceof ReferenceInstruction r && r.getReference() instanceof StringReference q && (q.getString().contains("getAutoScrollAbility enterFrom=") || q.getString().equals("comment_auto_translation_enabled") || q.getString().equals("feed_translation_reverse")))return true;
    return false;
  }
  static void classVisit(ClassDef c){
    classCount++; for(Method ignored:c.getMethods())methodCount++;String type=c.getType(),shape=HostDexIndex.shape(c);allShapeCounts.merge(shape,1,Integer::sum);
    boolean exact=exactSeeds.contains(type)||type.equals(AUTHOR)||type.equals(DESC)||hasAutoScrollMarker(c);
    for(String n:INTERACTIONS)if(type.endsWith("/"+n+";"))exact=true;
    boolean known=translationShape(shape);
    boolean dm=shapeSymbols.getOrDefault(shape,Set.of()).stream().anyMatch(s->s.startsWith("DM_"));
    boolean semantic=known && (dm || expectedLiterals.contains(HostDexIndex.literals(c)));
    if(!exact && !semantic)return;
    if(semantic)candidateTypes.add(type);
    collect(c,exact?"exact member/lifecycle contract":"known translation shape; diagnostic only not accepted mapping",true);
  }
  static String text(Map<String,Object> root){
    StringBuilder b=new StringBuilder();b.append("TikTok 48.1.3 bounded member diagnostic\n");b.append("\nSUMMARY\n");
    for(String k:List.of("apkSha256","dexIdentity","dexEntries","classesVisited","methodsVisited","candidateClassCount","selectedMethodCount","omittedClassCount","omittedMethodCount","selectedMethodBytes","methodBudgetBytes"))b.append(k).append(" = ").append(root.get(k)).append('\n');
    b.append("\nSHAPE COUNTS\n").append(json(root.get("shapeCounts"))).append("\n\nLINKED HASHES\n").append(json(root.get("linkedHashes"))).append("\n\nCANDIDATES AND COMPLETE METHOD SNAPSHOTS\n");
    for(Object o:(List<?>)root.get("candidates")){Map<?,?> c=(Map<?,?>)o;b.append("\nCLASS ").append(c.get("type")).append(" shape=").append(c.get("shape")).append(" super=").append(c.get("super")).append("\nFIELDS ").append(json(c.get("fields"))).append("\nDEPENDENCIES ").append(json(c.get("dependencies"))).append('\n');for(Object mo:(List<?>)c.get("methods")){Map<?,?> m=(Map<?,?>)mo;b.append("METHOD ").append(m.get("descriptor")).append(" why=").append(m.get("why")).append(" registers=").append(m.get("registerCount")).append('\n');for(Object io:(List<?>)m.get("instructions")){Map<?,?> i=(Map<?,?>)io;b.append(String.format("  %s @%s %-28s regs=%s literal=%s ref=%s branches=%s end=%s\n",i.get("index"),i.get("address"),i.get("opcode"),json(i.get("registers")),json(i.get("literal")),json(i.get("reference")),json(i.get("branchTargets")),i.get("end")));}}}
    b.append("\nTRUNCATION: omitted classes=").append(omittedClasses).append(" methods=").append(omittedMethods).append("; a method is either complete or omitted, never instruction-truncated.\n");return b.toString();
  }
  public static void main(String[] args)throws Exception{
    if(args.length<3)throw new IllegalArgumentException("usage: <apk> <rules-tsv> <out-dir>");Path apk=Path.of(args[0]),rules=Path.of(args[1]),dir=Path.of(args[2]);Files.createDirectories(dir);
    String ruleText=Files.readString(rules)+Files.readString(rules.resolveSibling("toki-host-rules-4804-translation.tsv"));for(String line:ruleText.split("\\R")){String[] p=line.split("\\t",-1);if(p.length==5&&Arrays.asList(SYMBOLS).contains(p[0])&&p[1].matches("[0-9a-f]{64}")){shapeSymbols.computeIfAbsent(p[1],k->new TreeSet<>()).add(p[0]);expectedLiterals.add(p[2]);}}
    try(ZipFile z=new ZipFile(apk.toFile())){var e=z.entries();while(e.hasMoreElements()){var x=e.nextElement();if(x.getName().matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex"))dexEntries.add(x.getName()+":"+x.getSize()+":"+x.getCrc());}}
    HostDexIndex.visit(List.of(apk.toString()),Tiktok4813Diagnostic::classVisit);
    // Two bounded follow rounds expose direct lazy dependencies, wrapper bodies and base lifecycle definitions.
    for(int round=0;round<2;round++){
      Set<String> wanted=new TreeSet<>(followTypes); if(wanted.size()>220)throw new IllegalStateException("follow bound exceeded: "+wanted.size());
      final boolean expand=round==0;
      HostDexIndex.visit(List.of(apk.toString()),c->{if(wanted.contains(c.getType()))collect(c,"bounded direct dependency/base/getter",expand);});
    }
    Map<String,Object> holders=new TreeMap<>();
    HostDexIndex.visit(List.of(apk.toString()),c->{if(getterReturnTypes.contains(c.getType())){List<String> fs=new ArrayList<>(),ms=new ArrayList<>();for(var f:c.getFields())fs.add(f.toString()+" flags="+f.getAccessFlags());for(var m:c.getMethods())ms.add(methodRef(m)+" flags="+m.getAccessFlags());holders.put(c.getType(),Map.of("fields",fs,"methods",ms,"super",String.valueOf(c.getSuperclass())));}});

    Map<String,Set<String>> deps=new TreeMap<>();for(var c:classes.values())if(!((Set<String>)c.get("dependencies")).isEmpty())deps.put((String)c.get("type"),(Set<String>)c.get("dependencies"));
    Map<String,String> linked=deps.isEmpty()?Map.of():HostDexIndex.linked(List.of(apk.toString()),deps);
    Map<String,Object> root=new LinkedHashMap<>();root.put("format","tiktok-4813-dex-diagnostic-v1");root.put("apkSha256",sha(apk));root.put("dexIdentity",HostDexIndex.identity(List.of(apk.toString())));root.put("dexEntries",dexEntries);root.put("classesVisited",classCount);root.put("methodsVisited",methodCount);root.put("candidateClassCount",classes.size());root.put("selectedMethodCount",selectedMethods);root.put("omittedClassCount",omittedClasses);root.put("omittedMethodCount",omittedMethods);root.put("selectedMethodBytes",methodBytes);root.put("methodBudgetBytes",METHOD_BYTES_BUDGET);
    Map<String,Object> counts=new TreeMap<>();for(String s:shapeSymbols.keySet())counts.put(s,allShapeCounts.getOrDefault(s,0));root.put("shapeCounts",counts);root.put("linkedHashes",linked);root.put("candidates",new ArrayList<>(classes.values()));root.put("getterReturnTypes",holders);
    if(omittedClasses!=0||omittedMethods!=0)throw new IllegalStateException("Diagnostic selection exceeded fixed budgets");
    String legacy=Files.readString(rules.resolveSibling("toki-host-rules.tsv"));
    String combined=Files.readString(rules.resolveSibling("toki-host-rules-extended.tsv"))+Files.readString(rules.resolveSibling("toki-host-rules-4804-translation.tsv"));
    Map<String,Object> scans=new TreeMap<>();
    for(var e:Map.of("legacy",legacy,"latest4804",combined).entrySet()){
      Properties found=HostDexIndex.scan(List.of(apk.toString()),e.getValue());Map<String,String> sorted=new TreeMap<>();
      for(String key:found.stringPropertyNames())sorted.put(key,found.getProperty(key));scans.put(e.getKey(),sorted);
    }
    root.put("productionScans",scans);
    Files.writeString(dir.resolve("diagnostic.json"),json(root)+"\n",StandardCharsets.UTF_8);Files.writeString(dir.resolve("diagnostic.txt"),text(root),StandardCharsets.UTF_8);
    System.out.println("DIAGNOSTIC_COMPLETE apk="+root.get("apkSha256")+" identity="+root.get("dexIdentity")+" classes="+classes.size()+" methods="+selectedMethods);
  }
  static String sha(Path p)throws Exception{var md=java.security.MessageDigest.getInstance("SHA-256");try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[1<<20];int n;while((n=in.read(b))>0)md.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte x:md.digest())s.append(String.format("%02x",x));return s.toString();}
}
