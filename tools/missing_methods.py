# Every concrete app class must have each method its app interfaces and abstract parents ask for.
import subprocess,re,sys,glob
C={}
for d in sorted(glob.glob(sys.argv[2]+'/*.dex')):
    c=None;sec='';name=None
    for l in subprocess.run([sys.argv[1],d],capture_output=True,text=True,errors='replace').stdout.splitlines():
        if m:=re.match(r"  Class descriptor  : '(.*)'",l): c=C[m[1]]=dict(flags=0,sup=None,ifs=[],m={});sec='';name=None
        elif c is None: continue
        elif (m:=re.match(r"  Access flags      : 0x(\w+)",l)): c['flags']=int(m[1],16)
        elif (m:=re.match(r"  Superclass        : '(.*)'",l)): c['sup']=m[1]
        elif m:=re.match(r"  (Interfaces|Static fields|Instance fields|Direct methods|Virtual methods)",l): sec=m[1]
        elif sec=='Interfaces' and (m:=re.search(r": '(L.*;)'",l)): c['ifs'].append(m[1])
        elif 'methods' in sec:
            if m:=re.match(r"      name          : '(.*)'",l): name=m[1]
            elif m:=re.match(r"      type          : '(.*)'",l): typ=m[1]
            elif (m:=re.match(r"      access        : 0x(\w+)",l)) and name: c['m'][name+typ]=int(m[1],16)
def up(n):
    if n not in C: return
    yield n
    for x in [C[n]['sup']]+C[n]['ifs']: yield from up(x)
bad=seen=0
for n,c in C.items():
    if not n.startswith('Lapp/emeraldgarden') or c['flags']&0x600: continue
    seen+=1;al=list(up(n));have={k for a in al for k,f in C[a]['m'].items() if not f&0x400}
    for k in sorted({k for a in al for k,f in C[a]['m'].items() if f&0x400}-have): bad+=1;print('MISSING',n,k)
print(seen,'app classes checked,',bad,'missing methods')
sys.exit(1 if bad or not seen else 0)
