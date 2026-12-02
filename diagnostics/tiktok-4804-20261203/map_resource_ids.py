import json,re,sys
from pathlib import Path
j=json.load(open(sys.argv[1])); wanted={2131368691,2131370170,2131400082,2131397052,0x7f0a2d20,0x7f0a70ad,2131368686,2131368689,2131377535,2131364361}
for c in j['candidates']:
 for m in c['methods']:
  for i in m['instructions']:
   v=i['literal']
   if isinstance(v,int) and 0x7f000000<=v<=0x7fffffff:wanted.add(v)
t=Path(sys.argv[2]).read_text(); out=[]
for line in t.splitlines():
 hit=re.search(r'resource (0x[0-9a-fA-F]+)',line)
 if hit and int(hit[1],16) in wanted:out.append(line)
Path(sys.argv[3]).write_text('\n'.join(out)+'\n')
