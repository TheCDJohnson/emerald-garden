import sys,colorsys
import numpy as np
from PIL import Image,ImageDraw,ImageFont
hx=lambda s:[tuple(int(w[i:i+2],16) for i in(0,2,4)) for w in s.split()]
# hand-picked ramps, dark to light: warm colors go to dark red in the shade, cool ones to deep blue
RAMP={ (26,97,237):hx('10145c 1c2ca0 2450d8 3880f8 70b4ff b8e4ff'), (255,158,20):hx('5c1408 a83408 dc6410 f89818 fcc838 fff098'),
 (255,196,133):hx('6c2818 b05c38 e09460 f8bc88 ffdcb4 fff0d8'), (255,255,255):hx('485078 7c8cb8 b0c0e0 e0e8f8 ffffff ffffff'),
 (9,8,18):hx('000008 000008 080810 101018 20202c c8d0e8'), (237,41,31):hx('48040c 88101c c01820 e82c24 ff5440 ffb090'),
 (33,59,230):hx('100c50 1c2090 2838d0 3860f8 68a0ff b8e0ff'), (255,133,26):hx('601808 a83c08 e06810 ff9828 ffc858 fff0a0'),
 (255,224,46):hx('6c3000 b06808 e8a810 fcd828 fff478 ffffd0'), (255,143,23):hx('581408 a03408 d86010 f88c18 fcb838 ffe890'),
 (184,196,224):hx('303858 586488 8c9cc0 b8c8e0 e0ecfc ffffff'), (31,217,92):hx('04402c 087838 10b048 30e060 90ff90 e0ffd0'),
 (33,117,255):hx('10185c 1838a8 2060e0 3890ff 78c4ff d0f4ff'), (46,194,66):hx('083820 0c6c30 18a040 48d048 a0f060 e8ffb0')}
def ramp(c):
    k=min(RAMP,key=lambda r:sum((a-b)**2 for a,b in zip(r,c)))
    if sum((a-b)**2 for a,b in zip(k,c))<500: return RAMP[k]
    h,s,v=colorsys.rgb_to_hsv(*[x/255 for x in c]); warm=h<.2 or h>.9; out=[]
    for f,ds in((.32,1.3),(.55,1.25),(.78,1.12),(1,1),(1.12,.72),(1.2,.35)):
        t=(4-f*4)*.012; hh=(h-t if h<.2 else h+t) if warm else h+(.66-h)*max(0,1-f)*.35
        out.append(tuple(round(x*255) for x in colorsys.hsv_to_rgb(hh%1,min(1,s*ds),min(1,v*f+(.06 if f>1 else 0)))))
    return out
def pix(n,size=46,c=0):
    A=np.asarray(Image.open(f'{n}.1.png').convert('RGBA')).astype(int);L=np.asarray(Image.open(f'{n}.2.png').convert('RGBA')).astype(float)/255
    m=A[...,3]>128;ys,xs=np.where(m);x0,x1,y0,y1=xs.min(),xs.max()+1,ys.min(),ys.max()+1;c=c or max(x1-x0,y1-y0)/size;W,H=round((x1-x0)/c),round((y1-y0)/c)
    al=np.zeros((H,W),bool);mat=np.full((H,W,3),0);lv=np.zeros((H,W));sp=np.zeros((H,W))
    for y in range(H):
        for x in range(W):
            a,b,d,e=int(y0+y*c),int(y0+(y+1)*c),int(x0+x*c),int(x0+(x+1)*c);k=m[a:b,d:e]
            if k.mean()<.5:continue
            al[y,x]=True;px=A[a:b,d:e][k][:,:3];q=px//10;u,i,ct=np.unique(q,axis=0,return_inverse=True,return_counts=True);w=ct.astype(float)
            dark=u.sum(1)<=6;w[dark]*=1.7;j=w.argmax();mat[y,x]=np.median(px[i.ravel()==j],axis=0);ll=L[a:b,d:e][k];lv[y,x]=ll[:,0].mean();sp[y,x]=ll[:,1].mean()
    idx=np.digitize(lv,[.18,.38,.66,.86 if 'egg_' in n else .955]);idx=np.where(sp>.33,5,idx)
    # lone pixels take the shade of their neighbours
    key=mat//24
    for _ in range(2):
        o=idx.copy()
        for y in range(1,H-1):
            for x in range(1,W-1):
                if al[y,x] and idx[y,x]<5:
                    nb=[o[y+a,x+b] for a,b in((0,1),(1,0),(0,-1),(-1,0)) if al[y+a,x+b] and (key[y+a,x+b]==key[y,x]).all()]
                    if len(nb)>2 and o[y,x] not in nb: idx[y,x]=max(set(nb),key=nb.count)
    im=np.zeros((H+2,W+2,4),np.uint8)
    for y in range(H):
        for x in range(W):
            if al[y,x]: im[y+1,x+1]=(*ramp(tuple(mat[y,x]))[idx[y,x]],255)
    P=np.pad(al,1);pm=np.pad(mat,((1,1),(1,1),(0,0)));o=im.copy()
    for y in range(H+2):
        for x in range(W+2):
            if P[y,x]:continue
            nb=[(y+a,x+b,a) for a,b in((1,0),(0,1),(0,-1),(-1,0)) if 0<=y+a<H+2 and 0<=x+b<W+2 and P[y+a,x+b]]
            if nb:
                a,b,d=nb[0];r=ramp(tuple(pm[a,b]))[0];o[y,x]=(*[int(v*(.35 if d<0 else .8)) for v in r],255)
    return Image.fromarray(o)
