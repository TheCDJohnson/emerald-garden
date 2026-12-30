#version 300 es
precision highp float; out vec4 O; uniform float S; uniform vec2 off; uniform int mode;
struct H{float d;vec3 c;float g;}; // distance, color, gloss
float smin(float a,float b,float k){float h=max(k-abs(a-b),0.)/k;return min(a,b)-h*h*k*.25;}
float ell(vec3 p,vec3 c,vec3 r){p-=c;float a=length(p/r),b=length(p/(r*r));return a*(a-1.)/max(b,1e-4);}
float rc(vec3 p,vec3 a,vec3 b,float r1,float r2){vec3 ba=b-a;float l2=dot(ba,ba),rr=r1-r2,a2=l2-rr*rr,il=1./l2;vec3 pa=p-a;float y=dot(pa,ba),z=y-l2;vec3 q=pa*l2-ba*y;float x2=dot(q,q),y2=y*y*l2,z2=z*z*l2,k=sign(rr)*rr*rr*x2;
 if(sign(z)*a2*z2>k)return sqrt(x2+z2)*il-r2;if(sign(y)*a2*y2<k)return sqrt(x2+y2)*il-r1;return(sqrt(x2*a2*il)+y*rr)*il-r1;}
float quill(vec3 p,vec3 a,vec3 b,vec3 c,float r){return smin(rc(p,a,b,r,r*.62),rc(p,b,c,r*.62,r*.06),.12);}
vec3 rX(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);}
vec3 rY(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);}
vec3 rZ(vec3 p,float a){float s=sin(a),c=cos(a);return vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);}
vec2 r2(vec2 p,float a){float s=sin(a),c=cos(a);return vec2(c*p.x-s*p.y,s*p.x+c*p.y);}
float oval(vec2 p,vec2 c,vec2 r){p-=c;float a=length(p/r),b=length(p/(r*r));return a*(a-1.)/max(b,1e-4);}
void hard(inout H h,float d,vec3 c,float g){if(d<h.d){h.d=d;h.c=c;h.g=g;}}
void blend(inout H h,float d,vec3 c,float g,float k){float n=smin(h.d,d,k);if(d<h.d){h.c=c;h.g=g;}h.d=n;}
#define P(d,col) c=mix(c,col,smoothstep(.007,-.007,d))
const vec3 INK=vec3(.035,.03,.07),WH=vec3(1.),TAN=vec3(1.,.77,.52);
vec3 rgb(int h){return vec3(h>>16&255,h>>8&255,h&255)/255.;}
// an eye: a dark edge, white, a colored ring, a pupil and two glints. The light falls from the left on both
void eyeP(inout vec3 c,vec2 q,vec2 at,vec2 r,vec3 iris){P(oval(q,at,r+.05),INK);P(oval(q,at,r),WH);vec2 i=at+vec2(-at.x*.10,-r.y*.08);P(oval(q,i,r*.80),iris);P(oval(q,i,r*vec2(.42,.55)),INK);P(oval(q,i+r*vec2(-.34,.42),r*.30),WH);}
float ear(vec2 p,vec2 a,vec2 b,float r){vec2 v=p-a,w=b-a;float t=clamp(dot(v,w)/dot(w,w),0.,1.);return length(v-w*t)-r*(1.-t*.82);}
// modern eyes: joined over the nose, cut by the brows, with a colored ring. s is the side
void eyes2(inout vec3 c,vec2 p,vec2 at,vec2 r,float brow,float slope,vec3 iris,vec2 ia,vec2 ir,float join){vec2 q=vec2(abs(p.x),p.y);float s=p.x<0.?-1.:1.;
 float e=oval(q,at,r);if(join>0.)e=smin(e,oval(q,vec2(0,at.y-r.y*.45),vec2(join,r.y*.5)),.1);float b=p.y-brow-slope*q.x;float d=max(e,b);
 P(max(e-.045,b-.075),INK);P(d,WH);P(max(oval(q,ia,ir),d+.0),iris*.62);P(max(max(oval(q,ia,ir),d),p.y-ia.y-.02),iris);P(max(oval(q,ia,ir*vec2(.5,.62)),d),INK);P(max(oval(p,vec2(s*ia.x-ir.x*.42,ia.y+ir.y*.42),ir*.34),d),WH);}
float seg(vec2 p,vec2 a,vec2 b,float r1,float r2){vec2 pa=p-a,ba=b-a;float t=clamp(dot(pa,ba)/dot(ba,ba),0.,1.);return length(pa-ba*t)-mix(r1,r2,t);}
float star5(vec2 p,float r,float rf){const vec2 k1=vec2(.809016994,-.587785252),k2=vec2(-.809016994,-.587785252);p.x=abs(p.x);p-=2.*max(dot(k1,p),0.)*k1;p-=2.*max(dot(k2,p),0.)*k2;p.x=abs(p.x);p.y-=r;vec2 ba=rf*vec2(-k1.y,k1.x)-vec2(0,1);float h=clamp(dot(p,ba)/dot(ba,ba),0.,r);return length(p-ba*h)*sign(p.y*ba.x-p.x*ba.y);}
float glint(vec2 p,vec2 a,float r){p=abs(p-a);return (pow(pow(p.x,.6)+pow(p.y,.6),1./.6)-r)*.4;}
float sheet(float d,float z,float t){return (max(d,abs(z)-t)-.02)*.8;}
float box(vec3 p,vec3 b,float r){vec3 d=abs(p)-b+r;return length(max(d,0.))+min(max(d.x,max(d.y,d.z)),0.)-r;}
float cy(vec3 p,float y,float r,float h,float k){vec2 d=abs(vec2(length(p.xz),p.y-y))-vec2(r-k,h-k);return min(max(d.x,d.y),0.)+length(max(d,0.))-k;}
float cone(vec3 p,float y,float r1,float r2,float h,float k){float t=clamp((p.y-y)/h*.5+.5,0.,1.);vec2 d=abs(vec2(length(p.xz),p.y-y))-vec2(mix(r1,r2,t)-k,h-k);return (min(max(d.x,d.y),0.)+length(max(d,0.))-k)*.8;}
float leaf(vec3 p,vec3 at,float a,float s){vec3 l=rZ(p-at,-a)/s;l=rX(l,-.75);l.y+=l.x*l.x*.3;float d=max(length(l.xz-vec2(0,.30))-.56,length(l.xz-vec2(0,-.30))-.56);return (max(d,abs(l.y)-.03)-.03)*.8*s;}
const vec3 GR=vec3(.18,.76,.26),WD=vec3(.45,.28,.12);
void stem(inout H h,vec3 p,float y){p.y-=y;float s=quill(p,vec3(0,.6,0),vec3(.02,.95,0),vec3(.12,1.24,0),.1);s=min(s,rc(p,vec3(.02,.9,0),vec3(.11,1.2,0),.07,.075));hard(h,s,WD,.3);hard(h,leaf(p,vec3(.52,1.04,.12),.5,1.),GR,.6);}
//SUBJECT
vec3 norm(vec3 p){vec2 e=vec2(.0015,0);return normalize(vec3(map(p+e.xyy).d-map(p-e.xyy).d,map(p+e.yxy).d-map(p-e.yxy).d,map(p+e.yyx).d-map(p-e.yyx).d));}
void main(){vec2 uv=((gl_FragCoord.xy+off)/S*2.-1.)*FIT;vec3 ro=vec3(uv.x*.86+CX,uv.y*.86+.12+CY,6.),rd=normalize(vec3(uv.x*.14,uv.y*.14-.12,-6.)),L=normalize(vec3(-.55,.85,.75));
 ro=TURN(ro);rd=TURN(rd);vec3 V=-rd;L=TURN(L);vec3 R=TURN(normalize(vec3(.9,-.15,-.45)));
 float t=3.;H h;bool hit=false;for(int i=0;i<110;i++){h=map(ro+rd*t);if(h.d<.0012){hit=true;break;}t+=h.d*.8;if(t>9.)break;}
 if(!hit){O=vec4(0);return;}
 vec3 p=ro+rd*t,n=norm(p),c=paint(p,h,n);
 float ao=0.,w=1.;for(int i=1;i<5;i++){float d=float(i)*.07;ao+=w*(d-map(p+n*d).d);w*=.6;}ao=clamp(1.-1.5*ao,0.,1.);
 float dif=dot(n,L)*.5+.5;float k=smoothstep(.18,.86,dif)*mix(.55,1.,ao);
 if(mode==1){O=vec4(c,1.);return;}
 if(mode==2){float nv0=max(dot(n,V),0.);vec3 h0=normalize(L+V);O=vec4(k*mix(.55,1.,smoothstep(.0,.42,nv0)),h.g*smoothstep(.972,.985,max(dot(n,h0),0.)),nv0,1.);return;}
 vec3 lum=vec3(dot(c,vec3(.3,.55,.15)));vec3 deep=pow(c,vec3(1.35))*vec3(.40,.38,.60)+vec3(.0,.0,.03);vec3 lit=mix(c,vec3(1.),.10)*1.06;
 vec3 o=mix(deep,c,smoothstep(0.,.55,k));o=mix(o,lit,smoothstep(.6,1.,k));
 float nv=max(dot(n,V),0.);o+=c*.55*pow(max(dot(n,R),0.),2.)*smoothstep(.75,.2,nv);o*=mix(.62,1.,smoothstep(.02,.34,nv));
 vec3 hv=normalize(L+V);float sp=max(dot(n,hv),0.);o+=h.g*(smoothstep(.965,.999,sp)*.5+smoothstep(.9945,.998,sp)*.45);
 O=vec4(clamp(o,0.,1.),1.);}
