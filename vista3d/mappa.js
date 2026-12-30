// Worker: scarica una tessera di mappa, costruisce strade, edifici e alberi già pronti per la scheda grafica.
import {VectorTile} from "@mapbox/vector-tile";
import PbfReader from "pbf";
import earcut from "earcut";
import {E,Z,Q,inv,Griglia} from "./geo.js";
const rnd=i=>{const x=Math.sin(i*12.9898)*43758.5453;return x-Math.floor(x)};
const CELLE=4;
/* ---------- rete: tutto resta in cache sul telefono, così le strade già fatte si vedono anche senza campo ---------- */
const mese=()=>"osm-"+new Date().toISOString().slice(0,7);
async function cache(chiave,prendi){const k="https://cache.invalid/"+chiave,v=await caches.match(k).catch(()=>null);if(v)return v;const r=await prendi();try{(await caches.open(mese())).put(k,r.clone())}catch{}return r}
caches.keys().then(l=>l.filter(n=>n.startsWith("osm-")).sort().slice(0,-3).forEach(n=>caches.delete(n))).catch(()=>{});
let modello;
const tessera=(x,y)=>cache(`t/${x}/${y}`,async()=>{modello??=fetch("https://tiles.openfreemap.org/planet").then(r=>r.json()).then(j=>j.tiles[0]);let u;try{u=await modello}catch(e){modello=null;throw e}
 const r=await fetch(u.replace("{z}",Z).replace("{x}",x).replace("{y}",y));if(!r.ok)throw Error(r.status);return r});
const SERVER=["https://overpass-api.de/api/interpreter","https://maps.mail.ru/osm/tools/overpass/api/interpreter","https://overpass.kumi.systems/api/interpreter"];
async function segnali(x,y){const [n,w]=inv(x,y),[s,e]=inv(x+1,y+1),b=`(${s.toFixed(5)},${w.toFixed(5)},${n.toFixed(5)},${e.toFixed(5)})`;
 const r=await cache(`s/${x}/${y}`,async()=>{for(const u of SERVER)try{const r=await fetch(u,{method:"POST",signal:AbortSignal.timeout(40000),body:"data="+encodeURIComponent(`[out:json][timeout:30];(node[highway~"^(crossing|traffic_signals|speed_camera)$"]${b};node[railway=level_crossing]${b};node[natural=tree]${b};);out qt;`),headers:{"Content-Type":"application/x-www-form-urlencoded"}});
   const t=await r.text(),j=JSON.parse(t);if(!r.ok||j.remark)continue;return new Response(t)}catch{}throw Error("overpass")});return(await r.json()).elements}
/* ---------- geometria ---------- */
const buf=()=>({p:[],i:[]});
function quad(b,a,c,w,y){const dx=c[0]-a[0],dz=c[1]-a[1],l=Math.hypot(dx,dz)||1,nx=-dz/l*w,nz=dx/l*w,k=b.p.length/3;b.p.push(a[0]+nx,y,a[1]+nz,a[0]-nx,y,a[1]-nz,c[0]+nx,y,c[1]+nz,c[0]-nx,y,c[1]-nz);b.i.push(k,k+2,k+1,k+1,k+2,k+3)}
function disco(b,c,r,y,n=12){const k=b.p.length/3;b.p.push(c[0],y,c[1]);for(let i=0;i<n;i++)b.p.push(c[0]+Math.cos(i/n*6.2832)*r,y,c[1]+Math.sin(i/n*6.2832)*r);for(let i=0;i<n;i++)b.i.push(k,k+1+(i+1)%n,k+1+i)}
const triSu=(b,a,c,d,y)=>{const k=b.p.length/3,v=(c[0]-a[0])*(d[1]-a[1])-(c[1]-a[1])*(d[0]-a[0])>0;b.p.push(a[0],y,a[1],c[0],y,c[1],d[0],y,d[1]);v?b.i.push(k,k+2,k+1):b.i.push(k,k+1,k+2)};
/** Un tratto di strada fra due punti con le loro normali medie: in curva non restano spicchi vuoti. */
function tratto(b,a,na,c,nc,w,y){const k=b.p.length/3;for(const[q,n]of[[a,na],[c,nc]])b.p.push(q[0]+n[0]*w,y,q[1]+n[1]*w,q[0]-n[0]*w,y,q[1]-n[1]*w);b.i.push(k,k+2,k+1,k+1,k+2,k+3)}
const norma=p=>p.map((v,i)=>{const a=p[Math.max(0,i-1)],c=p[Math.min(p.length-1,i+1)],l1=Math.hypot(v[0]-a[0],v[1]-a[1]),l2=Math.hypot(c[0]-v[0],c[1]-v[1]),u=l1?[(v[0]-a[0])/l1,(v[1]-a[1])/l1]:[(c[0]-v[0])/(l2||1),(c[1]-v[1])/(l2||1)],w=l2?[(c[0]-v[0])/l2,(c[1]-v[1])/l2]:u;let x=-(u[1]+w[1]),z=u[0]+w[0];const q=Math.max(1,(x*x+z*z)/2);return[x/q,z/q]});
/** Le spezzate diventano curve; i punti in comune con altre strade restano dove sono. */
export function liscia(p,fisso){const o=[p[0]];for(let i=1;i<p.length-1;i++){const a=p[i-1],v=p[i],c=p[i+1],l1=Math.hypot(v[0]-a[0],v[1]-a[1]),l2=Math.hypot(c[0]-v[0],c[1]-v[1]);if(!l1||!l2)continue;const u=[(v[0]-a[0])/l1,(v[1]-a[1])/l1],w=[(c[0]-v[0])/l2,(c[1]-v[1])/l2],g=Math.acos(Math.max(-1,Math.min(1,u[0]*w[0]+u[1]*w[1])));
  if(g<.06||fisso(v)){o.push(v);continue}const d=Math.min(l1*.48,l2*.48,2.6/Math.sin(g/2)),n=Math.min(8,Math.ceil(g/.14)+1);for(let k=0;k<=n;k++){const t=k/n,A=(1-t)*(1-t),C=t*t;o.push([v[0]-u[0]*d*A+w[0]*d*C,v[1]-u[1]*d*A+w[1]*d*C])}}
 o.push(p.at(-1));return o}
/** Angolo raccordato fra due strade che si incontrano in v (direzioni ua, ub; mezze larghezze wa, wb). */
function angolo(b,v,ua,wa,ub,wb,R,y){const cr=ua[0]*ub[1]-ua[1]*ub[0],g=Math.acos(Math.max(-1,Math.min(1,ua[0]*ub[0]+ua[1]*ub[1])));if(cr<.35||g<.5)return;   // solo fra bracci ad angolo, dal lato interno
 const C=[v[0]+(ua[0]*wb+ub[0]*wa)/cr,v[1]+(ua[1]*wb+ub[1]*wa)/cr],t=Math.min(9,R/Math.tan(g/2));let q=null;for(let i=0;i<=6;i++){const k=i/6,c=[C[0]+ua[0]*t*(1-k)**2+ub[0]*t*k*k,C[1]+ua[1]*t*(1-k)**2+ub[1]*t*k*k];if(q)triSu(b,C,q,c,y);q=c}}
function tri(an){const pi=an.flat(),buchi=[];let n=0;an.forEach((r,i)=>{if(i)buchi.push(n);n+=r.length});const t=earcut(pi.flat(),buchi);
 for(let i=0;i<t.length;i+=3){const a=pi[t[i]],b=pi[t[i+1]],c=pi[t[i+2]];if((b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])>0){const z=t[i+1];t[i+1]=t[i+2];t[i+2]=z}}return[pi,t]}   // sempre verso l'alto
function poly(b,an,y){const k=b.p.length/3,[p,t]=tri(an);for(const q of p)b.p.push(q[0],y,q[1]);for(const i of t)b.i.push(k+i)}
function chiudi(b){const p=new Float32Array(b.p);const m=[1e9,1e9,1e9],M=[-1e9,-1e9,-1e9];for(let i=0;i<p.length;i++){const k=i%3;if(p[i]<m[k])m[k]=p[i];if(p[i]>M[k])M[k]=p[i]}
 return{p,i:new Uint32Array(b.i),s:p.length?[(m[0]+M[0])/2,(m[1]+M[1])/2,(m[2]+M[2])/2,Math.hypot(M[0]-m[0],M[1]-m[1],M[2]-m[2])/2]:null}}
const dentro=(x,z,an)=>{let c=false;for(const r of an)for(let i=0,j=r.length-1;i<r.length;j=i++)if((r[i][1]>z)!=(r[j][1]>z)&&x<(r[j][0]-r[i][0])*(z-r[i][1])/(r[j][1]-r[i][1])+r[i][0])c=!c;return c};
// [larghezza, corsie] a doppio senso e a senso unico
const LARGO={motorway:[[14,4],[12.5,3]],trunk:[[8.5,2],[8,2]],primary:[[7.6,2],[7,2]],secondary:[[7,2],[4.8,1]],tertiary:[[6.8,2],[4.6,1]],minor:[[5.8,2],[4.3,1]],service:[[3.6,1],[3.4,1]],track:[[2.8,1],[2.8,1]]};
const PAL=[[.72,.60,.42],[.74,.68,.56],[.66,.50,.38],[.70,.66,.60],[.60,.58,.55],[.76,.64,.48],[.62,.46,.36],[.72,.70,.66]];
const TETTI=[[.27,.265,.26],[.36,.33,.29],[.18,.19,.205],[.44,.43,.41],[.33,.20,.14],[.24,.25,.23]];
function costruisci(t,K,seme){
 const L=E*K,M=L/CELLE,ogni=(n,f)=>{const l=t.layers[n];if(l)for(let i=0;i<l.length;i++)f(l.feature(i),l.feature(i).properties)};
 const linee=f=>f.loadGeometry().map(r=>r.map(p=>[p.x*K,p.y*K]));
 const aree=f=>{const o=[];for(const r of f.loadGeometry()){const q=r.map(p=>[p.x*K,p.y*K]);q.pop();let a=0;q.forEach((p,i)=>{const s=q[(i+1)%q.length];a+=p[0]*s[1]-s[0]*p[1]});if(q.length<3)continue;if(a>0)o.push({an:[q],a:a/2});else if(o.length)o.at(-1).an.push(q)}return o};
 const celle=Array.from({length:CELLE*CELLE},()=>({strada:buf(),marcia:buf(),cordolo:buf(),linee:buf(),c:{p:[],n:[],a:[],b:[],c:[],i:[]},lamp:[],alberi:[],soste:[],piede:{p:[],i:[],o:[]}}));
 const cella=(x,z)=>celle[Math.max(0,Math.min(CELLE-1,Math.floor(x/M)))+CELLE*Math.max(0,Math.min(CELLE-1,Math.floor(z/M)))],mio=(x,z)=>x>=0&&z>=0&&x<L&&z<L;
 /* strade, prima passata: forma, incroci e larghezza vera (quanto spazio lasciano le case) */
 const case_=[],vicCase=new Map;ogni("building",(f,pr)=>{if(pr.hide_3d)return;for(const{an,a}of aree(f)){if(a<8)continue;const e={an,a,pr};case_.push(e);const p=an[0];for(let i=0;i<p.length;i++){const A=p[i],B=p[(i+1)%p.length];for(let x=Math.floor(Math.min(A[0],B[0])/20);x<=Math.floor(Math.max(A[0],B[0])/20);x++)for(let z=Math.floor(Math.min(A[1],B[1])/20);z<=Math.floor(Math.max(A[1],B[1])/20);z++){const k=x*4096+z,v=vicCase.get(k);v?v.push([A,B]):vicCase.set(k,[[A,B]])}}}});
 const alMuro=(q,max)=>{let m=max;const X=Math.floor(q[0]/20),Z=Math.floor(q[1]/20);for(let x=X-1;x<=X+1;x++)for(let z=Z-1;z<=Z+1;z++)for(const[A,B]of vicCase.get(x*4096+z)||[]){const dx=B[0]-A[0],dz=B[1]-A[1],t=Math.max(0,Math.min(1,((q[0]-A[0])*dx+(q[1]-A[1])*dz)/(dx*dx+dz*dz||1)));m=Math.min(m,Math.hypot(A[0]+dx*t-q[0],A[1]+dz*t-q[1]))}return m};
 const cammina=(p,passo,f)=>{let d=0;for(let i=1;i<p.length;i++){const a=p[i-1],b=p[i],l=Math.hypot(b[0]-a[0],b[1]-a[1]);if(!l)continue;const u=[(b[0]-a[0])/l,(b[1]-a[1])/l];for(let s=(passo-d%passo)%passo;s<l;s+=passo)f([a[0]+u[0]*s,a[1]+u[1]*s],u,d+s);d+=l}};
 const vie=[],nodo=new Map,kN=v=>Math.round(v[0]/K)*16384+Math.round(v[1]/K);
 ogni("transportation",(f,pr)=>{if(f.type!=2)return;const cl=String(pr.class).replace("_construction","");let q=LARGO[cl];if(cl=="path"&&pr.subclass=="pedestrian")q=LARGO.service;if(!q||/construction/.test(pr.class))return;
  const uno=pr.oneway?1:0;let[l,c]=q[uno];if(pr.ramp){l=5;c=1}for(const p of linee(f)){if(p.length<2)continue;if(pr.oneway==-1)p.reverse();const via={p,l,c,cl,uno,rampa:pr.ramp,giu:pr.brunnel=="tunnel"&&lunga(p)>60,id:vie.length};
   if(!/motorway|trunk/.test(cl)&&!via.giu){const m=[];cammina(p,4,v=>m.push(alMuro(v,l/2+2)));m.sort((a,b)=>a-b);via.l=Math.max(Math.min(l,uno||cl=="service"?3:4),Math.min(l,2*((m[m.length>>3]??9)-.4)))}
   vie.push(via);p.forEach((v,i)=>{const k=kN(v),n=nodo.get(k)||{v,br:[]};for(const j of[i-1,i+1])if(p[j])n.br.push({a:p[j],via});nodo.set(k,n)})}});
 for(const v of vie)v.p=liscia(v.p,q=>nodo.get(kN(q)).br.length>2);
 const segS=[],idS=[];for(const v of vie)if(!v.giu&&v.cl!="path")for(let i=1;i<v.p.length;i++){segS.push(...v.p[i-1],...v.p[i],v.l,v.uno,v.c);idS.push(v)}
 const aTerra=new Griglia(new Float32Array(segS));
 const vicine=(q,f)=>{const g=aTerra.s;for(const i of aTerra.m.get(Math.floor(q[0]/Q)*4096+Math.floor(q[1]/Q))||[]){const ax=g[i],az=g[i+1],dx=g[i+2]-ax,dz=g[i+3]-az,t=((q[0]-ax)*dx+(q[1]-az)*dz)/(dx*dx+dz*dz||1),c=Math.max(0,Math.min(1,t)),x=ax+dx*c,z=az+dz*c;if(f(Math.hypot(x-q[0],z-q[1]),idS[i/7],x,z,t,dx,dz))return true}return false};
 /** Il punto sta sull'asfalto di un'altra strada: lì niente linee. */
 const incrocia=(q,u,via)=>vicine(q,(d,v,x,z,t,dx,dz)=>v!=via&&!/service|track/.test(v.cl)&&d<v.l/2-.05&&!((t<0||t>1)&&Math.abs(u[0]*dx+u[1]*dz)/(Math.hypot(dx,dz)||1)>.93));
 /** I muri che invadono la carreggiata arretrano fino al bordo. */
 const arretra=r=>{if(!r.some(v=>vicine(v,d=>d<12)))return r;const o=[];let mosso=false;r.forEach((A,i)=>{const B=r[(i+1)%r.length],n=Math.max(1,Math.ceil(Math.hypot(B[0]-A[0],B[1]-A[1])/2.5));for(let k=0;k<n;k++){const q=[A[0]+(B[0]-A[0])*k/n,A[1]+(B[1]-A[1])*k/n];let m=0,P=q;vicine(q,(d,v,x,z)=>{const g=v.l/2+.35-d;if(g>m&&d>.01){m=g;P=[q[0]+(q[0]-x)/d*g,q[1]+(q[1]-z)/d*g]}});if(m)mosso=true;if(m||!k)o.push(P)}});return mosso?o:r};
 /** La strada passa sotto: il palazzo diventa un androne alto, la tettoia resta solo tetto. 2 = passa un'autostrada: è la pensilina di un casello, non una casa. */
 const sopraStrada=(p,a)=>{let c=0;const visti=new Set;p.forEach((A,i)=>{const B=p[(i+1)%p.length],l=Math.hypot(B[0]-A[0],B[1]-A[1]),u=[B[0]-A[0],B[1]-A[1]];for(let s=0;s<=l;s+=1.5)vicine([A[0]+u[0]*s/(l||1),A[1]+u[1]*s/(l||1)],(d,v)=>{if(d<.8&&!visti.has(v)&&(v.cl!="service"||a<1200)){visti.add(v);let n=0;cammina(v.p,1.5,q=>{if(dentro(q[0],q[1],[p]))n++});if(n>2)c=c==2||/motorway|trunk/.test(v.cl)?2:1}})});return c};
 /* edifici */
 const abitato=new Map,kA=(x,z)=>Math.floor(x/60)*512+Math.floor(z/60);const giardini=[],muri=new Map;let id=seme;
 case_.forEach(({an:grezzo,a,pr})=>{{id++;const passa=sopraStrada(grezzo[0],a),an=passa?grezzo:[arretra(grezzo[0]),...grezzo.slice(1)],p=an[0];let cx=0,cz=0;for(const q of p){cx+=q[0]/p.length;cz+=q[1]/p.length}if(!mio(cx,cz))return;
  for(let i=-1;i<2;i++)for(let j=-1;j<2;j++){const k=kA(cx+i*60,cz+j*60);abitato.set(k,(abitato.get(k)||0)+1)}
  let h=+pr.render_height||5;if(h<=5)h=a<45?3.2:a>900?8.5:(2+(rnd(id)*2|0))*3.15+.7;{let x0=1e9,x1=-1e9,z0=1e9,z1=-1e9;for(const q of p){x0=Math.min(x0,q[0]);x1=Math.max(x1,q[0]);z0=Math.min(z0,q[1]);z1=Math.max(z1,q[1])}const v=[cx,cz,an];for(let i=Math.floor((x0-2)/30);i<=Math.floor((x1+2)/30);i++)for(let j=Math.floor((z0-2)/30);j<=Math.floor((z1+2)/30);j++){const k=i*1024+j;muri.has(k)?muri.get(k).push(v):muri.set(k,[v])}if(a>60&&a<420)giardini.push([cx,cz,Math.sqrt(a)/2])}
  const pens=passa==2&&h<16;if(pens)h=5.7;const cel=cella(cx,cz),b=cel.c,tipo=pens?2:a>900&&h<12?1:a<45?2:0,s=rnd(id+1),c=pens?[.62,.63,.63]:PAL[id*7%8].map(v=>v*(.82+.3*rnd(id+9))),base=Math.max(+pr.render_min_height||0,pens?5.2:passa?(h>7?4.3:h-.35):0);
  const vert=(q,n,A,B,C)=>{b.p.push(...q);b.n.push(...n);b.a.push(...A);b.b.push(...B);b.c.push(...C);return b.p.length/3-1};
  for(const r of an)r.forEach((A,i)=>{const B=r[(i+1)%r.length],dx=B[0]-A[0],dz=B[1]-A[1],l=Math.hypot(dx,dz);if(l<.05)return;const n=[dz/l,0,-dx/l],q=[s,tipo,0];
   const k=vert([A[0],base,A[1]],n,[0,base,l,h],q,c);vert([B[0],base,B[1]],n,[l,base,l,h],q,c);vert([A[0],h,A[1]],n,[0,h,l,h],q,c);vert([B[0],h,B[1]],n,[l,h,l,h],q,c);b.i.push(k,k+2,k+1,k+1,k+2,k+3)});
  // ombra di contatto: una fascia sfumata attorno al muro
  if(base<.5&&a>30){const f=cel.piede,k=f.p.length/3,m=p.length,lar=Math.min(4.5,1.6+h*.16);p.forEach((v,i)=>{const u=p[(i+m-1)%m],w=p[(i+1)%m],l1=Math.hypot(v[0]-u[0],v[1]-u[1])||1,l2=Math.hypot(w[0]-v[0],w[1]-v[1])||1,n1=[(v[1]-u[1])/l1,-(v[0]-u[0])/l1],n2=[(w[1]-v[1])/l2,-(w[0]-v[0])/l2];let x=n1[0]+n2[0],z=n1[1]+n2[1];const q=Math.max(.5,(x*x+z*z)/2);x=x/q*lar;z=z/q*lar;
   f.p.push(v[0],.08,v[1],v[0]+x,.08,v[1]+z);f.o.push(1,0);const j=k+i*2,g=k+(i+1)%m*2;f.i.push(j,g,j+1,j+1,g,g+1)})}
  // asse del lato più lungo: tetti, pannelli e locali tecnici ci si allineano
  let lu=0,ux=1,uz=0;p.forEach((A,i)=>{const B=p[(i+1)%p.length],l=Math.hypot(B[0]-A[0],B[1]-A[1]);if(l>lu){lu=l;ux=(B[0]-A[0])/l;uz=(B[1]-A[1])/l}});
  const scatola=(x,z,A,B,y0,y1,col)=>{const P=[[-A,-B],[A,-B],[A,B],[-A,B]].map(([u,v])=>[x+ux*u-uz*v,z+uz*u+ux*v]),w=[s,tipo,1],A0=[0,0,0,h];P.forEach((p1,i)=>{const p2=P[(i+1)%4],dx=p2[0]-p1[0],dz=p2[1]-p1[1],l=Math.hypot(dx,dz),n=[dz/l,0,-dx/l],k=vert([p1[0],y0,p1[1]],n,A0,w,col);vert([p2[0],y0,p2[1]],n,A0,w,col);vert([p1[0],y1,p1[1]],n,A0,w,col);vert([p2[0],y1,p2[1]],n,A0,w,col);b.i.push(k,k+2,k+1,k+1,k+2,k+3)});
   const k=b.p.length/3;for(const q of P)vert([q[0],y1,q[1]],[0,1,0],A0,w,col);b.i.push(k,k+2,k+1,k,k+3,k+2)};
  if(p.length<=6&&a<420&&!tipo&&h<15&&an.length<2){const y2=h+Math.min(2.6,Math.sqrt(a)*.17),tc=[.40+.12*s,.20+.05*s,.13],q=p.map(v=>[cx+(v[0]-cx)*1.06,cz+(v[1]-cz)*1.06]);
   q.forEach((A,i)=>{const B=q[(i+1)%q.length],dx=B[0]-A[0],dz=B[1]-A[1],l=Math.hypot(dx,dz)||1,di=Math.abs((cx-A[0])*dz-(cz-A[1])*dx)/l||1,al=y2-h,m=Math.hypot(di,al),n=[dz/l*al/m,di/m,-dx/l*al/m],w=[s,tipo,2];
    const k=vert([A[0],h-.05,A[1]],n,[0,0,l,h],w,tc);vert([B[0],h-.05,B[1]],n,[l,0,l,h],w,tc);vert([cx,y2,cz],n,[l/2,6,l,h],w,tc);b.i.push(k,k+2,k+1)});if(a>60&&s>.25)scatola(cx+ux*1.6+uz*.9,cz+uz*1.6-ux*.9,.42,.32,h,y2+.75,[.34,.22,.16])}
  else{const[q,t]=tri(an),k=b.p.length/3;for(const v of q)vert([v[0],h,v[1]],[0,1,0],[(v[0]-cx)*ux+(v[1]-cz)*uz,(v[1]-cz)*ux-(v[0]-cx)*uz,1,h],[s,tipo,1],TETTI[id*5%TETTI.length]);for(const i of t)b.i.push(k+i);
   if(a>140&&h>6&&dentro(cx,cz,an))scatola(cx,cz,2.1,1.5,h,h+2.3,c.map(v=>v*.85));if(a>1400&&h>6)for(const[u,v]of[[14,3],[-13,-4]]){const x=cx+ux*u-uz*v,z=cz+uz*u+ux*v;if(dentro(x,z,an))scatola(x,z,1.3,1,h,h+1.2,[.55,.56,.57])}}}});
 const inPaese=p=>(abitato.get(kA(p[0],p[1]))||0)>=3;
 /* strade */
 const seg=[],strade=[],uso=new Map;
 for(const v of vie){if(v.cl!="path")for(let i=1;i<v.p.length;i++)seg.push(...v.p[i-1],...v.p[i],v.l,v.uno,v.c);if(!v.giu){strade.push(v);if(!/service|track|path/.test(v.cl))v.p.forEach((q,i)=>{const k=kN(q),u=uso.get(k)||{n:0,v:q};u.n+=i&&i<v.p.length-1?2:1;uso.set(k,u)})}}
 const nodi=new Map;for(const{n,v}of uso.values())if(n>2){const k=Math.floor(v[0]/9)*4096+Math.floor(v[1]/9);nodi.has(k)?nodi.get(k).push(v):nodi.set(k,[v])}
 const vicNodo=p=>{const X=Math.floor(p[0]/9),Y=Math.floor(p[1]/9);for(let a=X-1;a<=X+1;a++)for(let b=Y-1;b<=Y+1;b++)for(const n of nodi.get(a*4096+b)||[])if(Math.hypot(n[0]-p[0],n[1]-p[1])<9)return true;return false};
 const lat=(q,u,o)=>[q[0]-u[1]*o,q[1]+u[0]*o],griglia=new Griglia(new Float32Array(seg));
 for(const s of strade){const w=s.l/2,urb=!/motorway|trunk|service|track|path/.test(s.cl)&&!s.rampa;
  const n=norma(s.p),u=s.p.length-1;s.p.forEach((p,i)=>{const b=cella(...p),m=urb&&inPaese(p),o=(g,w,y)=>{if(i)tratto(g,s.p[i-1],n[i-1],p,n[i],w,y);if(!i||i==u)disco(g,p,w,y,18)};o(b.strada,w,.05);if(m){o(b.marcia,w+1.7,.03);o(b.cordolo,w+.17,.04)}});
  // linee: non sull'asfalto di un'altra strada, così agli incroci si interrompono come quelle vere
  if(!/minor|service|track|path/.test(s.cl))cammina(s.p,2,(q,u,d)=>{if(!mio(...q))return;const b=[q[0]+u[0]*2.03,q[1]+u[1]*2.03],m=cella(...q).linee,linea=(o,y)=>{const A=lat(q,u,o),B=lat(b,u,o);if(!incrocia(A,u,s)&&!incrocia(B,u,s))quad(m,A,B,.06,y)};
   for(const o of[-w+.22,w-.22])linea(o,.06);const passo=s.cl=="motorway"?12:8;if(d%passo<4)for(let k=1;k<s.c;k++)linea(-w+s.l*k/s.c,.065)});
  if(urb)cammina(s.p,30,(q,u,d)=>{if(vicNodo(q)||!mio(...q)||!inPaese(q))return;const k=Math.round(d/30)%2?1:-1,p=lat(q,u,k*(w+.7)),o=[u[1]*k,-u[0]*k],r=griglia.trova(...p,null,12);if(r&&r.d<r.w/2+.3)return;cella(...q).lamp.push(...p,...o)})}
/* auto in sosta lungo le vie di paese, dove fra strada e case c'è posto */
 for(const s of strade)if(/minor|tertiary|secondary/.test(s.cl)&&!s.rampa)cammina(s.p,6.2,(q,u,d)=>{if(!mio(...q)||!inPaese(q))return;for(const k of[1,-1]){const z=rnd(q[0]*1.7+q[1]*3.1+k*5);if(z>.34)continue;const p=lat(q,u,k*(s.l/2+1.02));if(alMuro(p,3)<1.25||vicine(p,(d,v)=>d<v.l/2+(v==s?.8:5))||vicine(p,(d,v,x,z,t,dx,dz)=>v!=s&&d<v.l/2+7&&Math.abs(u[0]*dx+u[1]*dz)/(Math.hypot(dx,dz)||1)<.8))continue;cella(...q).soste.push(p[0],p[1],Math.atan2(-u[0]*k,-u[1]*k)+(rnd(d)-.5)*.05,z*2.94)}});
 /* angoli degli incroci raccordati, come i cordoli veri */
 for(const{v,br}of nodo.values()){if(br.length<3||!mio(...v))continue;const l=br.filter(b=>!b.via.giu&&!/track|path/.test(b.via.cl)).map(b=>{const x=b.a[0]-v[0],z=b.a[1]-v[1],n=Math.hypot(x,z)||1;return{u:[x/n,z/n],w:b.via.l/2,an:Math.atan2(z,x),s:b.via.cl=="service",m:!/motorway|trunk|service|track|path/.test(b.via.cl)&&!b.via.rampa}}).sort((a,b)=>a.an-b.an),c=cella(...v),m=inPaese(v);
  l.forEach((a,i)=>{const b=l[(i+1)%l.length];if(a==b)return;const R=a.s||b.s?2.5:5.5;angolo(c.strada,v,a.u,a.w,b.u,b.w,R,.05);if(m&&a.m&&b.m){angolo(c.cordolo,v,a.u,a.w+.17,b.u,b.w+.17,R-.17,.04);angolo(c.marcia,v,a.u,a.w+1.7,b.u,b.w+1.7,Math.max(.6,R-1.7),.03)}})}
 /* alberi nei giardini: dove c'è posto, lontano da muri e strade */
 for(const[cx,cz,g]of giardini)for(let i=0;i<2;i++){const a=rnd(cx+i*7)*6.283,d=g+2.5+rnd(cz+i)*5,x=cx+Math.cos(a)*d,z=cz+Math.sin(a)*d;if(!mio(x,z))continue;const r=griglia.trova(x,z,null,14);if(r&&r.d<r.w/2+3.2||(muri.get(Math.floor(x/30)*1024+Math.floor(z/30))||[]).some(q=>dentro(x,z,q[2])))continue;cella(x,z).alberi.push(x,z)}
 /* verde, acqua, alberi */
 const urbano=buf(),verde=buf(),campi=buf(),acqua=buf();
 const pianta=(an,passo)=>{const r=an[0],x0=Math.max(0,Math.min(...r.map(q=>q[0]))),x1=Math.min(L,Math.max(...r.map(q=>q[0]))),z0=Math.max(0,Math.min(...r.map(q=>q[1]))),z1=Math.min(L,Math.max(...r.map(q=>q[1])));
  for(let x=Math.ceil(x0/passo)*passo;x<x1;x+=passo)for(let z=Math.ceil(z0/passo)*passo;z<z1;z+=passo){const j=x*7.3+z*3.1,X=x+(rnd(j)-.5)*passo*.8,Y=z+(rnd(j+1)-.5)*passo*.8;if(!dentro(X,Y,an))continue;const s=griglia.trova(X,Y,null,12);if(s&&s.d<s.w/2+3||abitato.has(kA(X,Y))&&passo<15)continue;if(mio(X,Y))cella(X,Y).alberi.push(X,Y)}};
 ogni("landcover",(f,pr)=>{if(/sand|ice|rock/.test(pr.class))return;for(const{an}of aree(f)){poly(pr.class=="farmland"?campi:verde,an,.015);if(pr.class=="wood")pianta(an,9.5);else if(/park|garden/.test(pr.subclass))pianta(an,20)}});
 ogni("landuse",(f,pr)=>{if(/residential|commercial|industrial|retail|railway|school|hospital|garages|parking/.test(pr.class))for(const{an}of aree(f))poly(urbano,an,.01);if(/cemetery|pitch|playground/.test(pr.class))for(const{an}of aree(f))poly(verde,an,.015)});
 ogni("water",(f,pr)=>{if(pr.brunnel!="tunnel")for(const{an}of aree(f))poly(acqua,an,.02)});
 const nomi=[];ogni("transportation_name",(f,pr)=>{if(f.type!=2||pr.subclass=="junction"||/path|rail/.test(pr.class))return;const n=pr.name||"",r=pr.ref||"",s=/motorway|trunk/.test(pr.class)&&r?(n?r+" "+n:r):n||r;if(s)for(const p of linee(f)){const q=[];for(let i=1;i<p.length;i++)q.push(...p[i-1],...p[i],6,0,2);nomi.push({n:s,s:new Float32Array(q)})}});
 return{seg:new Float32Array(seg),nomi,urbano:chiudi(urbano),verde:chiudi(verde),campi:chiudi(campi),acqua:chiudi(acqua),celle:celle.map((c,i)=>({x:(i%CELLE+.5)*M,z:(Math.floor(i/CELLE)+.5)*M,strada:chiudi(c.strada),marcia:chiudi(c.marcia),cordolo:chiudi(c.cordolo),linee:chiudi(c.linee),
  casa:{...chiudi(c.c),n:new Float32Array(c.c.n),a:new Float32Array(c.c.a),b:new Float32Array(c.c.b),c:new Float32Array(c.c.c)},piede:{...chiudi(c.piede),o:new Float32Array(c.piede.o)},lamp:new Float32Array(c.lamp),alberi:new Float32Array(c.alberi),soste:new Float32Array(c.soste)})),griglia}}
/** Strisce disegnate dove sono davvero, pericoli e alberi censiti, in metri dentro la tessera. */
function cartelli(el,tx,ty,K,g){const L=E*K,st=buf(),per=[],alb=[];for(const e of el){const[n,w]=inv(tx,ty),[s,o]=inv(tx+1,ty+1),x=(e.lon-w)/(o-w)*L,z=(e.lat-n)/(s-n)*L,t=e.tags||{};
  if(t.natural=="tree"){alb.push(x,z);continue}
  const tipo=t.highway=="speed_camera"?3:t.railway=="level_crossing"?4:t.highway=="traffic_signals"||t.crossing=="traffic_signals"?2:1,r=g.trova(x,z,null,tipo==3?25:5);if(!r)continue;if(tipo!=1||t.crossing!="unmarked")per.push(r.x,r.z,tipo);
  if(t.highway=="crossing"&&t.crossing!="unmarked"){const u=[-Math.sin(r.h),-Math.cos(r.h)],h=r.w/2;for(let k=-h+.45;k<h-.2;k+=1){const q=[r.x-u[1]*k,r.z+u[0]*k];quad(st,[q[0]-u[0]*1.5,q[1]-u[1]*1.5],[q[0]+u[0]*1.5,q[1]+u[1]*1.5],.25,.06)}}}
 return{strisce:chiudi(st),pericoli:new Float32Array(per),alberi:new Float32Array(alb)}}
const trasf=o=>{const l=[];const g=v=>{if(ArrayBuffer.isView(v))l.push(v.buffer);else if(v&&typeof v=="object")Object.values(v).forEach(g)};g(o);return[...new Set(l)]};
/* un "tunnel" corto è un androne o la pensilina di un casello: la strada lì si vede */
const lunga=p=>p.reduce((s,v,i)=>i?s+Math.hypot(v[0]-p[i-1][0],v[1]-p[i-1][1]):0,0);
let coda=Promise.resolve();
onmessage=async({data:{x,y,K}})=>{let g;try{const b=await(await tessera(x,y)).arrayBuffer(),{griglia,...m}=costruisci(new VectorTile(new PbfReader(new Uint8Array(b))),K,(x*31+y*17)%9973);g=griglia;postMessage({k:x+"/"+y,mappa:m},trasf(m))}catch(e){postMessage({k:x+"/"+y,errore:String(e)});return}
 // una richiesta alla volta e pause sempre più lunghe: i server Overpass sono gratuiti e spesso pieni
 const chiedi=n=>coda=coda.then(async()=>{try{const c=cartelli(await segnali(x,y),x,y,K,g);postMessage({k:x+"/"+y,segnali:c},trasf(c))}catch{if(n<7)setTimeout(chiedi,15000*2**n,n+1)}});chiedi(0)};
export{costruisci};
