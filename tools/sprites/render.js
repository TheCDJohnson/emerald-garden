const {chromium}=require('playwright'),fs=require('fs');const lib=fs.readFileSync(__dirname+'/lib.glsl','utf8'),S=process.env.SET?require(process.env.SET):0;
const only=process.argv.slice(2),N=500,T=250;
(async()=>{const names=Object.keys(S).filter(n=>!only.length||only.includes(n));const b=await chromium.launch({args:['--use-angle=swiftshader','--enable-unsafe-swiftshader']});
const p=await b.newPage();for(const n of names){const s=S[n];const src=lib.replace('//SUBJECT',()=>s.code).replace('#version 300 es',`#version 300 es\n#define FIT ${s.fit.toFixed(3)}\n#define CX (${(s.cx||0).toFixed(3)})\n#define CY (${(s.cy||0).toFixed(3)})\n#define TURN(v) (${s.turn})`);const t0=Date.now();
for(const M of [1,2]){const d=await p.evaluate(async([src,N,T,M])=>{const out=document.createElement('canvas');out.width=out.height=N;const x=out.getContext('2d');const c=document.createElement('canvas');c.width=c.height=T;const g=c.getContext('webgl2',{preserveDrawingBuffer:true,antialias:false});
const mk=(t,s)=>{const h=g.createShader(t);g.shaderSource(h,s);g.compileShader(h);if(!g.getShaderParameter(h,g.COMPILE_STATUS))throw new Error(g.getShaderInfoLog(h));return h};
const pr=g.createProgram();g.attachShader(pr,mk(g.VERTEX_SHADER,'#version 300 es\nvoid main(){vec2 v=vec2(gl_VertexID==1?3.:-1.,gl_VertexID==2?3.:-1.);gl_Position=vec4(v,0,1);}'));g.attachShader(pr,mk(g.FRAGMENT_SHADER,src));g.linkProgram(pr);g.useProgram(pr);
g.uniform1f(g.getUniformLocation(pr,'S'),N);g.uniform1i(g.getUniformLocation(pr,'mode'),M);const o=g.getUniformLocation(pr,'off');for(let i=0;i<N/T;i++)for(let j=0;j<N/T;j++){g.uniform2f(o,i*T,j*T);g.clear(g.COLOR_BUFFER_BIT);g.drawArrays(g.TRIANGLES,0,3);x.drawImage(c,i*T,N-(j+1)*T);}
g.getExtension('WEBGL_lose_context').loseContext();return out.toDataURL()},[src,N,T,M]).catch(e=>(console.log(n,e.message.slice(0,600)),null));
if(d)fs.writeFileSync(`${__dirname}/out/${n}.${M}.png`,Buffer.from(d.split(',')[1],'base64'));}console.log(n,Date.now()-t0)}
await b.close()})();
