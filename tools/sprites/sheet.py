import sys,os
import numpy as np
from concurrent.futures import ProcessPoolExecutor
from PIL import Image,ImageDraw
import pix as PX
HEAD=32
WIDE={'penguin':(1.5,.82),'tiger':(2.3,1.05),'rabbit':(2.3,1.),'warthog':(2.3,1.05),'bear':(2.3,1.05),'gorilla':(2.3,1.02),'raccoon':(2.3,1.05),'cheetah':(2.3,1.05),'seal':(2.3,1.13),'otter':(2.3,1.07),'skunk':(2.3,1.05),'sheep':(2.3,.98),'skeleton dog':(2.3,1.02),'bat':(2.3,1.),'dragon':(2.3,1.),'unicorn':(2.3,.98),'half fish':(2.3,1.),'parrot':(2.3,.98),'condor':(2.3,.99),'peacock':(2.3,.97),'phoenix':(2.3,.96)}
def one(n):
    if n.startswith('animal_'):
        f,w=WIDE[n[7:]]; q=PX.pix("out/"+n,c=250/f*2*w/HEAD); q.save('out/'+n+'.pix.png'); return n
    c=0
    if n[4:-4] in('silver','gold','ruby','sapphire','emerald','amethyst'): b=Image.open('out/egg_red egg.1.png').getchannel('A').getbbox(); c=(b[3]-b[1])/46
    q=PX.pix("out/"+n,c=c); q.save('out/'+n+'.pix.png'); return n
if __name__=='__main__':
    N=sys.argv[3:]
    if sys.argv[2]!='-':
        with ProcessPoolExecutor(4) as e: list(e.map(one,sys.argv[2].split(',') if sys.argv[2]!='all' else N))
    C=8;s=200;o=Image.new('RGB',(C*(s+6),-(-len(N)//C)*(s+56)),(17,17,28));d=ImageDraw.Draw(o)
    for i,n in enumerate(N):
        q=Image.open('out/'+n+'.pix.png');x,y=i%C*(s+6),i//C*(s+56);d.rectangle((x,y,x+s-1,y+s+50),fill=(48,49,72))
        k=3 if n[0]=='a' else 4;b=q.resize((q.width*k,q.height*k),0);o.paste(b,(x+(s-b.width)//2,y+(s-b.height)//2),b);o.paste(q,(x+s//2-q.width//2,y+s),q)
    o.save(sys.argv[1])
