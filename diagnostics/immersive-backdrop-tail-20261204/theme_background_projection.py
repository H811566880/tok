#!/usr/bin/env python3
# Exact ARSC entry lookup + bounded aapt2 XML dumps; never emit the resource table.
import collections, hashlib, json, os, pathlib, re, struct, subprocess, sys, zipfile
MAX_NODES=384; MAX_DEPTH=12; MAX_VARIANTS=48; MAX_XML=384*1024; MAX_BYTES=16*1024*1024
ALLOWED={"layout","drawable","color","style","attr"}
def need(ok,msg):
    if not ok: raise RuntimeError(msg)
def u16(b,p): return struct.unpack_from("<H",b,p)[0]
def u32(b,p): return struct.unpack_from("<I",b,p)[0]
def chunks(b,start,end):
    p=start
    while p<end:
        typ,hs,size=struct.unpack_from("<HHI",b,p)
        need(hs>=8 and size>=hs and p+size<=end,"malformed resource chunk")
        yield p,typ,hs,size
        p+=size
    need(p==end,"resource chunk boundary")
def pool(b,p):
    count=u32(b,p+8); flags=u32(b,p+16); start=p+u32(b,p+20); hs=u16(b,p+2)
    need(count<=1000000,"string pool cap")
    def length(q,utf8):
        n=b[q] if utf8 else u16(b,q); step=1 if utf8 else 2; q+=step; high=0x80 if utf8 else 0x8000
        if n&high:
            tail=b[q] if utf8 else u16(b,q);n=((n&(high-1))<<(8 if utf8 else 16))|tail;q+=step
        return n,q
    def get(i):
        need(0<=i<count,"pool index")
        q=start+u32(b,p+hs+4*i)
        if flags&0x100:
            _,q=length(q,True);n,q=length(q,True);return b[q:q+n].decode("utf-8")
        n,q=length(q,False);return b[q:q+2*n].decode("utf-16-le")
    return get
class Table:
    def __init__(self,z):
        info=z.getinfo("resources.arsc");need(info.file_size<=96*1024*1024,"ARSC byte cap")
        self.b=z.read(info);b=self.b;self.types=[];self.cache={};self.names={};self.type_names={}
        need(u16(b,0)==2,"not resource table")
        self.global_pool=None
        for p,t,h,s in chunks(b,u16(b,2),len(b)):
            if t==1 and self.global_pool is None:self.global_pool=pool(b,p)
            if t!=0x200:continue
            pkg=u32(b,p+8);type_pool=pool(b,p+u32(b,p+268));key_pool=pool(b,p+u32(b,p+276));offset=u32(b,p+284) if h>=288 else 0
            for index in range(u32(b,p+u32(b,p+268)+8)):
                key=(pkg,index+1+offset);name=type_pool(index)
                need(key not in self.type_names or self.type_names[key]==name,"ambiguous package type name")
                self.type_names[key]=name
            for q,qt,qh,qs in chunks(b,p+h,p+s):
                if qt==0x201:self.types.append((q,qh,qs,pkg,type_pool,key_pool,offset))
        need(self.global_pool is not None,"global string pool absent")
    def type_name(self,rid):
        name=self.type_names.get((rid>>24,(rid>>16)&255))
        need(name is not None,"unresolved local resource TYPE "+hex(rid))
        return name
    def lookup(self,rid):
        if rid in self.cache:return self.cache[rid]
        b=self.b;rows=[];entry=rid&0xffff
        for p,h,s,pkg,tp,kp,toff in self.types:
            tid=b[p+8]+toff
            if (rid>>24)!=pkg or ((rid>>16)&255)!=tid:continue
            count=u32(b,p+12);start=u32(b,p+16);flags=b[p+9];pos=None
            if flags&1:
                for n in range(count):
                    at=p+h+4*n
                    if u16(b,at)==entry:pos=p+start+4*u16(b,at+2);break
            elif entry<count:
                off=u16(b,p+h+2*entry)*4 if flags&2 else u32(b,p+h+4*entry)
                if off!=(0x3fffc if flags&2 else 0xffffffff):pos=p+start+off
            if pos is None:continue
            need(p<=pos<p+s,"entry bounds")
            esize=u16(b,pos);eflags=u16(b,pos+2);key=u16(b,pos) if eflags&8 else u32(b,pos+4);name=tp(tid-toff-1)+"/"+kp(key);values=[];refs=[];parent=0
            def value(q):
                typ=b[q+3];data=u32(b,q+4)
                text=self.global_pool(data) if typ==3 else None
                if typ in (1,2,7,8) and data:refs.append(data)
                return {"type":typ,"data":f"0x{data:08x}","string":text}
            if eflags&8:
                typ=eflags>>8;data=u32(b,pos+4)
                values.append({"type":typ,"data":f"0x{data:08x}","string":self.global_pool(data) if typ==3 else None})
                if typ in (1,2,7,8) and data:refs.append(data)
            elif eflags&1:
                parent=u32(b,pos+8);n=u32(b,pos+12);need(n<=2048,"style item cap")
                if parent:refs.append(parent)
                for i in range(n):
                    q=pos+esize+12*i;attr=u32(b,q)
                    if attr>>24==0x7f:refs.append(attr)
                    values.append({"name":f"0x{attr:08x}","value":value(q+4)})
            else:values.append(value(pos+esize))
            config_size=u32(b,p+20);need(20+config_size<=h,"config bounds")
            row={"id":f"0x{rid:08x}","name":name,"config":b[p+20:p+20+config_size].hex(),"parent":f"0x{parent:08x}","values":values,"refs":sorted(set(refs))}
            rows.append(row);self.names[name]=rid
        need(len(rows)<=MAX_VARIANTS,"resource variant cap")
        self.cache[rid]=rows;return rows
    def resolve_name(self,name):
        if name in self.names:return self.names[name]
        typ,key=name.split("/",1);found=set();b=self.b
        for p,h,s,pkg,tp,kp,toff in self.types:
            tid=b[p+8]+toff
            if tp(tid-toff-1)!=typ:continue
            count=u32(b,p+12);start=u32(b,p+16);flags=b[p+9]
            need(count<=65536,"type entry index cap")
            for n in range(count):
                if flags&1:entry=u16(b,p+h+4*n);off=u16(b,p+h+4*n+2)*4
                elif flags&2:entry=n;off=u16(b,p+h+2*n)*4
                else:entry=n;off=u32(b,p+h+4*n)
                if (flags&2 and off==0x3fffc) or (not(flags&2) and off==0xffffffff):continue
                pos=p+start+off
                if kp(u16(b,pos) if u16(b,pos+2)&8 else u32(b,pos+4))==key:found.add((pkg<<24)|(tid<<16)|entry)
        need(len(found)==1,"unresolved/ambiguous exact XML resource name "+name)
        return found.pop()
def strings(row):
    for v in row["values"]:
        value=v.get("value",v)
        if value.get("string"):yield value["string"]

THEME_ROOT=0x7f120398
THEME_KEYS={0x010100d4:"android:background",0x01010109:"android:foreground",0x01010054:"android:windowBackground"}
THEME_PINS={"48.0.2":(490218939,"b307a0767dbcde335aaa70a09832e888c24212b0541f222d7b5af0743cd27222"),"48.0.4":(489051247,"596d8a1841a47017e6f64eed2a091a175a96711cd7c8e261ab316f1115367c09")}
def project_background_keys(table,emit):
    seen=set();pending=[(THEME_ROOT,0,())];refs=[];bags=variants=boundaries=0
    while pending:
        rid,depth,ancestors=pending.pop(0)
        need(rid not in ancestors,"style parent cycle")
        need(depth<=12,"style parent depth cap")
        if rid in seen:continue
        need(len(seen)<32,"selected projection node cap")
        seen.add(rid)
        if rid>>24!=0x7f:
            emit({"kind":"EXTERNAL_FRAMEWORK_PARENT","id":f"0x{rid:08x}","reason":"framework theme not available in pinned host APK"});boundaries+=1;continue
        need(table.type_name(rid)=="style","required parent is not style")
        rows=table.lookup(rid);need(rows,"missing exact parent bag "+hex(rid));bags+=1
        for row in rows:
            need(row["name"].startswith("style/"),"parent name not style")
            parent=int(row["parent"],16);items=row["values"];need(all(set(v)=={"name","value"} for v in items),"parent is not a complex bag")
            ids=[int(v["name"],16) for v in items];need(len(ids)==len(set(ids)),"duplicate bag keys")
            selected=[v for v in items if int(v["name"],16) in THEME_KEYS]
            emit({"kind":"STYLE_BACKGROUND_PROJECTION","id":row["id"],"name":row["name"],"config":row["config"],"depth":depth,"parent":row["parent"],"bagItemCount":len(items),"omittedNonTargetItems":len(items)-len(selected),"fullBagValuesSha256":hashlib.sha256(json.dumps(items,sort_keys=True,separators=(",",":")).encode()).hexdigest(),"targetKeys":{f"0x{k:08x}":n for k,n in THEME_KEYS.items()},"values":selected});variants+=1
            for item in selected:
                value=item["value"];typ=value["type"];target=int(value["data"],16)
                if typ in (2,8):emit({"kind":"THEME_ATTRIBUTE_BOUNDARY","id":value["data"],"fromStyle":row["id"],"key":item["name"],"reason":"must resolve against actual Context theme, not attr definitions"});boundaries+=1
                elif typ in (1,7) and target:refs.append((target,row["id"],item["name"]))
            if parent:pending.append((parent,depth+1,ancestors+(rid,)))
            else:emit({"kind":"BASE_CONTEXT_BOUNDARY","fromStyle":row["id"],"reason":"APK bag parent is zero; effective base Context/Window unproved"});boundaries+=1
    done=set()
    while refs:
        rid,via,key=refs.pop(0)
        if rid in done:continue
        need(len(seen|done)<32,"selected projection node cap");done.add(rid)
        if rid>>24!=0x7f:emit({"kind":"EXTERNAL_FRAMEWORK_VALUE","id":f"0x{rid:08x}","via":via,"key":key});boundaries+=1;continue
        typ=table.type_name(rid);need(typ in {"color","drawable"},"target background reference is not color/drawable")
        rows=table.lookup(rid);need(rows,"missing target background value")
        for row in rows:
            need(all("name" not in v for v in row["values"]),"background color/drawable unexpected bag")
            emit({"kind":"TARGET_VALUE","id":row["id"],"name":row["name"],"config":row["config"],"via":via,"key":key,"values":row["values"]})
            for value in row["values"]:
                vt=value["type"];target=int(value["data"],16)
                if vt in (1,7) and target:
                    need(target!=rid,"background scalar self-reference");refs.append((target,row["id"],key))
                elif vt in (2,8):emit({"kind":"THEME_ATTRIBUTE_BOUNDARY","id":value["data"],"via":row["id"],"key":key,"reason":"effective runtime theme unknown"});boundaries+=1
                elif vt==3:emit({"kind":"COMPILED_XML_BOUNDARY","id":row["id"],"path":value["string"],"reason":"exact referenced compiled XML identified, not expanded or inferred"});boundaries+=1
    need(bags>0,"no required parent bags projected")
    return {"styleBags":bags,"styleVariants":variants,"selectedNodes":len(seen|done),"boundaries":boundaries}
def theme_main():
    apk,out,version=pathlib.Path(sys.argv[1]),pathlib.Path(sys.argv[2]),sys.argv[3]
    need(version in THEME_PINS,"wrong version");size,digest=THEME_PINS[version]
    need(apk.stat().st_size==size and hashlib.file_digest(apk.open("rb"),"sha256").hexdigest()==digest,"pinned APK identity differs")
    out.parent.mkdir(parents=True,exist_ok=True);partial=out.with_suffix(".partial.jsonl");total=records=0
    with partial.open("x") as f:
        def emit(obj):
            nonlocal total,records
            line=json.dumps(obj,sort_keys=True,separators=(",",":"))+"\n";total+=len(line.encode());records+=1
            need(total<=2*1024*1024 and records<=512,"projection output cap");f.write(line)
        emit({"kind":"BEGIN","schema":"toki-parent-three-background-keys-v1","version":version,"apkBytes":size,"apkSha256":digest,"root":"0x7f120398","targetKeys":{f"0x{k:08x}":n for k,n in THEME_KEYS.items()},"noFullThemeDump":True,"noAttrDefinitionExpansion":True,"deviceContextKnown":False})
        with zipfile.ZipFile(apk) as z:summary=project_background_keys(Table(z),emit)
        emit({"kind":"END","projectionComplete":True,"runtimeBackgroundResolved":False,"recordsBeforeEnd":records,**summary})
    partial.replace(out)
if __name__=="__main__":theme_main()
