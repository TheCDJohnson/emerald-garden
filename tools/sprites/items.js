const v=(h)=>{const n=parseInt(h,16);return `vec3(${[n>>16,n>>8&255,n&255].map(x=>(x/255).toFixed(3)).join(',')})`};
const S=(map,paint,o={})=>({fit:o.fit||1.9,cy:o.cy||0,turn:o.turn||'rY(rX(v,.16),.25)',code:`${o.k||''}
H map(vec3 p){vec3 q=vec3(abs(p.x),p.yz);H h=H(9.,WH,0.);${map}return h;}
vec3 paint(vec3 p,H h,vec3 n){vec3 c=h.c;vec2 q=vec2(abs(p.x),p.y);${paint||''}return c;}`});
const B=(c,x='')=>`const vec3 B=${v(c)}${x};`;
const M={};
M['crystal_stamina']=S('hard(h,length(p)-1.05,B,1.);','if(p.z>0.){vec2 a=vec2(q.x,p.y);float d=min(seg(a,vec2(.23,.2),vec2(0,-.42),.29,.04),9.);P(d,WH);}',{k:B('2f8cf5'),turn:'rY(rX(v,.1),.15)'});
// fruit
M['fruit_round fruit']=S('hard(h,ell(p,vec3(0,-.2,0),vec3(1.02,.94,.98)),B,1.);h.d=-smin(-h.d,length(p-vec3(0,1.06,0))-.36,.2);stem(h,p,0.);','',{k:B('2175ff'),turn:'rY(rX(v,.18),.2)'});
M['fruit_square fruit']=S('hard(h,box(p-vec3(0,-.25,0),vec3(.86,.84,.86),.28),B,1.);stem(h,p,-.05);','',{k:B('1fc850'),turn:'rY(rX(v,-.22),.5)'});
M['fruit_triangle fruit']=S('hard(h,cone(p,-.38,1.08,.2,.92,.22),B,1.);stem(h,p,-.08);','',{k:B('ff9a14')});
M['fruit_hero fruit']=S('hard(h,ell(p,vec3(0,-.2,0),vec3(1.22,.92,1.05)),B,1.);h.d=-smin(-h.d,length(p-vec3(0,1.04,0))-.36,.2);stem(h,p,-.02);','if(h.c==B&&p.z>0.)P(star5(p.xy-vec2(0,-.24),.5,.45),WH);',{k:B('ffcc10'),turn:'rY(rX(v,.12),.18)'});
M['fruit_dark fruit']=S('{float a=rc(p,vec3(.55,.5,0),vec3(.32,-.2,0),.44,.42);a=smin(a,rc(p,vec3(.32,-.2,0),vec3(-.3,-.75,0),.42,.26),.15);a=smin(a,rc(p,vec3(-.3,-.75,0),vec3(-1.1,-.95,0),.27,.05),.12);hard(h,a,B,1.);hard(h,ell(p,vec3(.6,.82,0),vec3(.36,.18,.36)),GR,.4);hard(h,quill(p,vec3(.6,.9,0),vec3(.68,1.14,0),vec3(.98,1.34,0),.13),GR,.4);}','',{k:B('c01834')});
M['fruit_heart fruit']=S('{float a=rc(q,vec3(.42,.12,0),vec3(.02,-.82,0),.58,.14);hard(h,a,B,1.);}stem(h,p,-.38);','',{k:B('ff3c94'),turn:'rY(rX(v,.1),.2)',cy:-.1});
const mush=(c,x)=>S(`hard(h,rc(p,vec3(0,-.95,0),vec3(0,.0,0),.42,.34),${v('fff0d0')},.2);{float a=ell(p,vec3(0,.05,0),vec3(1.2,1.05,1.2));a=smin(a,1e3,.01);a=-smin(-a,p.y+.28,.14);hard(h,a,B,1.);}${x}`,`if(h.c==B){float s=9.;s=min(s,length(p-vec3(-.1,.62,.9))-.32);s=min(s,length(p-vec3(-.95,.2,.72))-.26);s=min(s,length(p-vec3(.85,.35,.78))-.27);s=min(s,length(p-vec3(.35,1.,.1))-.25);s=min(s,length(p-vec3(.3,-.1,1.15))-.2);P(s,WH);}`,{k:B(c),fit:2.0});
M['fruit_mushroom']=mush('28b440','');
M['fruit_alternate mushroom']=mush('28b440',`{float g=9.;g=min(g,glint(p.xy,vec2(-1.3,.95),.36));g=min(g,glint(p.xy,vec2(1.32,1.05),.3));g=min(g,glint(p.xy,vec2(-1.1,-.85),.27));g=min(g,glint(p.xy,vec2(1.15,-.75),.34));hard(h,sheet(g,p.z-.5,.05),${v('ffd428')},.0);}`);
M['fruit_chao fruit']=S('{float a=ell(p,vec3(0,-.4,0),vec3(1.05,.78,.98));a=smin(a,rc(p,vec3(0,.0,0),vec3(0,.72,0),.5,.08),.4);hard(h,a,B,1.);}stem(h,p,.02);','',{k:B('38c4f4')});
// seeds
const seed=(map,paint,c,o={})=>S(`${map}{vec3 z=p-vec3(0,.0,0);hard(h,rc(p,vec3(0,.3,0),vec3(0,.95,0),.07,.08),${v('2c9c38')},.2);hard(h,leaf(vec3(abs(p.x),p.yz),vec3(.48,1.1,.05),.45,1.05),GR,.6);}`,paint,{k:B(c),fit:1.95,turn:'rY(rX(v,.2),.12)',...o});
const AN='float an=atan(p.x,p.z);';
M['seed_round seed']=seed('hard(h,length(p-vec3(0,-.45,0))-.86,B,1.);',`if(h.c==B){${AN}P((abs(sin(an*3.))-.28)*.2,rgb(0xc8e4ff));}`,'4488f8');
M['seed_square seed']=seed('hard(h,box(p-vec3(0,-.45,0),vec3(.76,.78,.76),.24),B,1.);','if(h.c==B)P(-(p.y-.02+.08*sin(p.x*9.+p.z*9.)),rgb(0xf4ffb8));','a4cc14',{turn:'rY(rX(v,-.22),.45)'});
M['seed_triangle seed']=seed('hard(h,cone(p,-.5,.96,.14,.84,.16),B,1.);','if(h.c==B)P(p.y+.78+.09*sin(p.x*9.+p.z*5.),rgb(0xfff0c8));','f88420');
M['seed_hero seed']=seed('{float a=ell(p,vec3(0,-.6,0),vec3(.94,.7,.9));a=smin(a,rc(p,vec3(0,-.2,0),vec3(0,.42,0),.42,.1),.35);hard(h,a,B,1.);}','if(h.c==B&&p.z>0.)P(star5(p.xy-vec2(0,-.6),.42,.45),WH);','f848ac');
M['seed_dark seed']=seed('{float a=ell(p,vec3(0,-.62,0),vec3(.86,.68,.82));a=smin(a,ell(p,vec3(0,-.1,0),vec3(.58,.6,.56)),.3);hard(h,a,B,.8);}',`if(h.c==B){${AN}P((abs(sin(an*3.))-.22)*.2,rgb(0x3c1410));}`,'a85028');
M['seed_strong seed']=seed('{float a=ell(p,vec3(0,-.55,0),vec3(.94,.76,.9));a=smin(a,rc(p,vec3(0,-.1,0),vec3(0,.36,0),.36,.12),.3);hard(h,a,B,1.);}','if(h.c==B&&p.z>0.){vec2 a=abs(p.xy-vec2(0,-.55));P(min(max(a.x-.13,a.y-.4),max(a.y-.13,a.x-.4)),WH);}','f05c28');
M['seed_tasty seed']=seed('hard(h,rc(rZ(p-vec3(0,-.45,0),-.45),vec3(0,-.42,0),vec3(0,.32,0),.56,.48),B,1.2);','if(h.c==B){vec3 l=rZ(p-vec3(0,-.45,0),-.45);float an=atan(l.x,l.z);P((abs(sin(an*2.+.6))-.16)*.2,rgb(0xfff0a0));}','e8a81c');
// hats
const beanie=(c,d)=>S(`{float a=ell(p,vec3(0,-.3,0),vec3(1.02,1.2,1.));a=max(a,-p.y-.42);hard(h,a,B,.0);hard(h,cy(p,-.62,1.12+.035*cos(atan(p.x,p.z)*18.),.28,.16),${v(d)},.0);hard(h,length(p-vec3(0,1.04,0))-.3+.02*sin(p.x*22.)*sin(p.y*22.),${v(d)},.0);}`,'if(h.c==B&&p.z>.1){eyeP(c,q,vec2(.34,.12),vec2(.17,.2),B*.8);}',{k:B(c),turn:'rY(rX(v,.1),.28)'});
Object.assign(M,{
'hat_apple':S('hard(h,ell(p,vec3(0,-.2,0),vec3(1.04,.92,1.)),B,1.);h.d=smin(h.d,ell(q,vec3(.3,-.5,0),vec3(.6,.62,.8)),.2);h.d=-smin(-h.d,length(p-vec3(0,1.02,0))-.4,.25);stem(h,p,-.08);','',{k:B('f02c28'),turn:'rY(rX(v,.18),.2)'}),
'hat_cardboard box':S(`hard(h,box(p-vec3(0,-.35,0),vec3(.9,.66,.9),.04),B,.0);{vec3 a=rZ(q-vec3(.9,.31,0),.5);hard(h,box(a-vec3(.3,0,0),vec3(.32,.035,.88),.03),${v('e8b468')},.0);}{vec3 a=rX(p-vec3(0,.31,.9),.6);hard(h,box(a-vec3(0,0,.26),vec3(.88,.035,.28),.03),${v('e8b468')},.0);}`,'if(h.c==B){P(max(abs(p.x)-.13,p.y+.02),rgb(0xfff4d8));if(p.y>.28)P(max(q.x,abs(p.z))-.8,rgb(0x583010));if(n.z>.6){vec2 a=p.xy-vec2(.5,-.66);P(min(max(abs(a.x)-.05,abs(a.y+.06)-.12),max(abs(a.x)+a.y-.2,-a.y+.02)),rgb(0x703c10));}}',{k:B('cc8c3c'),turn:'rY(rX(v,-.5),.5)'}),
'hat_pan':S(`{float a=cy(p,-.2,1.,.62,.12);a=max(a,-cy(p,.3,.84,.62,.1));hard(h,a,B,1.);hard(h,rc(q,vec3(1.,.2,0),vec3(1.4,.2,0),.1,.12),${v('403038')},.8);hard(h,cy(p,.42,1.05,.06,.05),${v('dce4f4')},1.);h.d=max(h.d,-cy(p,.3,.84,.62,.1));}`,'if(h.c==B&&p.y>-.4&&length(p.xz)<.88)c=rgb(0x8890a8);',{k:B('8c98b8'),turn:'rY(rX(v,-.5),.3)'}),
'hat_paper bag':S('{vec3 b=p-vec3(0,-.1,0);float w=.78+.06*b.y;float a=box(b,vec3(w,1.06,.5),.08);a=max(a,-(b.y+1.0+.09*asin(sin((b.x+b.z)*14.))))*.7;hard(h,a,B,.0);}','if(p.z>.1){eyeP(c,q,vec2(.33,.24),vec2(.18,.23),rgb(0x583010));P(max(abs(p.y+.32-.5*q.x*q.x)-.05,q.x-.36),rgb(0x583010));P(max(abs(p.y-.72)-.03,q.x-9.),rgb(0x8c5828));}',{k:B('d09858'),turn:'rY(rX(v,.05),.4)'}),
'hat_empty can':S(`{float a=cy(p,-.1,.82+.03*smoothstep(-.5,.5,sin(p.y*16.)),1.04,.1);a=max(a,-cy(p,.9,.7,.5,.03));hard(h,a*.8,B,1.);hard(h,rc(p,vec3(-.25,1.02,-.8),vec3(-.25,1.3,-.86),.05,.05),B,.6);{vec3 a2=rX(p-vec3(0,.98,-.78),-1.1);hard(h,cy(a2,.0,.62,.03,.02)+max(0.,0.),vec3(0),.0);h.c=h.c==vec3(0)?${v('dce4f4')}:h.c;}}`,'if(h.c==B){if(length(p.xz)<.76&&p.y>.3)c=rgb(0x485070);else P(max(abs(p.y+.1)-.5,-9.),rgb(0xe83c34));if(p.z>.1&&length(p.xz)>.76)P(oval(p.xy,vec2(0,-.1),vec2(.36,.3)),WH);}',{k:B('b4c0d8'),turn:'rY(rX(v,-.35),.25)'}),
'hat_stump':S(`{float an=atan(p.x,p.z);float r=.68+.035*cos(an*9.)+.5*pow(max(0.,-(p.y+.35)),1.6)*(1.+.6*cos(an*5.));float a=max(length(p.xz)-r,max(p.y-.5,-p.y-1.05))*.6;hard(h,a,B,.0);hard(h,cy(p,.5,.66,.05,.03),${v('f8d898')},.0);hard(h,leaf(p,vec3(-.62,.88,.1),2.5,.8),GR,.6);hard(h,rc(p,vec3(-.35,.5,.1),vec3(-.36,.8,.1),.06,.05),GR,.3);}`,`if(h.c==${v('f8d898')}&&n.y>.5){float r=length(p.xz);P(abs(r-.42)-.045,rgb(0xb87838));P(abs(r-.18)-.045,rgb(0xb87838));}`,{k:B('a06434'),turn:'rY(rX(v,-.4),.25)'}),
'hat_flower pot':S('{hard(h,cone(p,.2,1.,.66,.8,.06),B,.3);hard(h,cone(p,-.68,1.16,1.12,.24,.07),B,.3);}','P(oval(p.xz,vec2(0),vec2(.16,.16))+(p.y<.9?9.:0.),rgb(0x581c0c));',{k:B('e8683c'),turn:'rY(rX(v,.25),.25)'}),
'hat_bucket':S(`{hard(h,cone(p,.1,1.02,.68,.86,.05),B,1.);hard(h,cy(p,-.76,1.08,.09,.07),${v('dce8fc')},1.);hard(h,cy(p,.4,.86,.05,.04),${v('dce8fc')},1.);vec3 a=rX(p-vec3(0,-.72,0),.5);float t=length(vec2(length(a.xy)-1.18,a.z))-.05;t=max(t,a.y);hard(h,t,${v('404a6c')},.8);}`,'',{k:B('6c9cdc'),turn:'rY(rX(v,.22),.3)'}),
'hat_watermelon':S(`hard(h,ell(p,vec3(0,-.1,0),vec3(1.1,1.04,1.08)),B,1.);hard(h,quill(p,vec3(0,.86,0),vec3(.04,1.12,0),vec3(.3,1.3,0),.1),${v('70a030')},.2);`,`if(h.c==B){${AN}P((abs(sin(an*3.5+.12*sin(p.y*13.)))-.34)*.25,rgb(0x0c5424));}`,{k:B('4cc840'),turn:'rY(rX(v,.3),.2)'}),
'hat_red beanie':beanie('e83428','fff0e0'),'hat_blue beanie':beanie('2c74f0','e8f4ff'),'hat_black and white beanie':beanie('3c3c4c','ffffff')});
// eggs
const EGG='{vec3 b=p-vec3(0,-.1,0);b.xz*=1.+.24*b.y;hard(h,ell(b,vec3(0),vec3(.92,1.16,.92))*.8,B,GL);}';
const C={white:'eef2fc',red:'f03030',yellow:'ffd020',blue:'3c60f4','sky blue':'48c8fc',pink:'ff98cc',orange:'ff9420',brown:'b87028',purple:'a03ce8',green:'20b03c',grey:'9498a8','lime green':'a8e020',black:'3c3c4c'};
for(const [n,c] of Object.entries(C)){
 M['egg_'+n+' egg']=S(EGG,'',{k:B(c)+'const float GL=.0;',turn:'rY(rX(v,.05),.1)'});
 M['egg_shiny '+n+' egg']=S(EGG,`if(p.z>0.){float g=glint(p.xy,vec2(-.26,.32),.46);g=min(g,glint(p.xy,vec2(.42,-.22),.34));g=min(g,glint(p.xy,vec2(-.22,-.66),.27));P(g,${n=='white'?v('70b8ff'):'WH'});}`,{k:B(c)+'const float GL=1.2;',turn:'rY(rX(v,.05),.1)'});}
const SHINE="if(p.z>0.&&h.c==B){float g=glint(p.xy,vec2(-.26,.32),.46);g=min(g,glint(p.xy,vec2(.42,-.22),.34));g=min(g,glint(p.xy,vec2(-.22,-.66),.27));P(g,WH);}";
// the rarest eggs sparkle on the outside too
for(const [n,c] of [['silver','a8b8d0'],['gold','e8b020'],['ruby','e0104c'],['sapphire','1c48e8'],['emerald','0cbc5c'],['amethyst','9448e8']])
 M['egg_'+n+' egg']=S(EGG+`{float g=glint(p.xy,vec2(-1.02,.86),.36);g=min(g,glint(p.xy,vec2(1.0,1.0),.3));g=min(g,glint(p.xy,vec2(-1.14,-.86),.28));g=min(g,glint(p.xy,vec2(1.14,-.8),.36));hard(h,sheet(g,p.z-.5,.05),${v('ffd428')},.0);}`,SHINE,{k:B(c)+'const float GL=1.4;',turn:'rY(rX(v,.05),.1)'});
module.exports=M;
