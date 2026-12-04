import hashlib,json,pathlib,struct,zipfile,zlib
p=pathlib.Path('validation/feed/tiktok-global-48.1.3.apk')
h=hashlib.sha256()
with p.open('rb') as f:
 for b in iter(lambda:f.read(1048576),b''):h.update(b)
assert p.stat().st_size==491783073 and h.hexdigest()=='4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10'
report={'apkSha256':h.hexdigest(),'sampleBytes':p.stat().st_size,'scope':'ONLY two pinned binary XML attribute metadata; no DEX scan','layouts':{}}
for name in ('res/b/b6p.xml','res/b/b71.xml'):
 with zipfile.ZipFile(p) as z:
  info=z.getinfo(name);raw=z.read(name)
 assert zlib.crc32(raw)&0xffffffff==info.CRC
 u16=lambda at:struct.unpack_from('<H',raw,at)[0]
 u32=lambda at:struct.unpack_from('<I',raw,at)[0]
 strings=[];resources=[];nodes=[];at=u16(2)
 while at<len(raw):
  kind,header,size=struct.unpack_from('<HHI',raw,at);assert header>=8 and size>=header and at+size<=len(raw)
  if kind==1:
   count=u32(at+8);flags=u32(at+16);start=u32(at+20)
   for idx in range(count):
    pos=at+start+u32(at+header+idx*4)
    if flags&256:
     def length8():
      global pos
      first=raw[pos];pos+=1
      if first&128:
       second=raw[pos];pos+=1;return ((first&127)<<8)|second
      return first
     length8();n=length8();strings.append(raw[pos:pos+n].decode('utf-8'))
    else:
     n=u16(pos);pos+=2
     if n&32768:n=((n&32767)<<16)|u16(pos);pos+=2
     strings.append(raw[pos:pos+n*2].decode('utf-16le'))
  elif kind==0x180:resources=[u32(at+header+i*4) for i in range((size-header)//4)]
  elif kind==0x102:
   ext=at+header;nm=strings[u32(ext+4)];offset=u16(ext+8);width=u16(ext+10);count=u16(ext+12);attrs=[]
   for idx in range(count):
    a=ext+offset+idx*width;ns=u32(a);ni=u32(a+4);rid=resources[ni] if ni<len(resources) else 0
    if rid in (0x010100d0,0x010100c4):
     attrs.append({'resourceId':hex(rid),'rawName':strings[ni],'namespaceIndex':ns,'namespace':None if ns==0xffffffff else strings[ns],'type':raw[a+15],'value':u32(a+16),'idIndex':u16(ext+14)})
   if attrs:nodes.append({'node':nm,'attrs':attrs})
  at+=size
 assert at==len(raw)
 report['layouts'][name]={'sha256':hashlib.sha256(raw).hexdigest(),'crc':info.CRC,'bytes':len(raw),'frameworkAnchors':nodes}
pathlib.Path('xml-evidence.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(report,ensure_ascii=False,indent=2))
