import glob,os,string
from PIL import Image
A=string.ascii_letters+string.digits+'!$%&()*+,-/:;<>?@[]^_{}~'
P=os.path.dirname(os.path.abspath(__file__))+'/../../app/src/main/resources/'
o=["# The animals and items of Emerald Garden as pixel pictures: own drawings, nothing from any game's files.",""]
o[1]="# = kind:name, then the colors in the order of the signs "+A+", then one line for each row. A dot is empty."
most=0
for f in sorted(glob.glob('out/*.pix.png')):
    n=os.path.basename(f)[:-8].replace('_',':',1); q=Image.open(f).convert('RGBA'); w,h=q.size; a=q.getchannel('A'); q=q.convert('RGB').quantize(40,dither=0).convert('RGBA') if n.startswith('crystal') else q; q.putalpha(a); px=list(q.getdata()); cs=[]
    for c in px:
        if c[3] and c[:3] not in cs: cs.append(c[:3])
    most=max(most,len(cs)); assert len(cs)<=len(A),n
    o.append('= '+n); o.append(''.join('%02x%02x%02x'%c for c in cs))
    for y in range(h): o.append(''.join(A[cs.index(c[:3])] if c[3] else '.' for c in px[y*w:y*w+w]))
open(P+'sprites.txt','w').write('\n'.join(o)+'\n'); print(most,len(o))
