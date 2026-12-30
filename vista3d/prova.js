// node prova.js — controlli dei conti che non si vedono a occhio
import assert from "assert";import {tess,inv,lato,sole,momento,Griglia,corsia,ang,RAD} from "./geo.js";
const [x,y]=tess(41.9,12.5),[a,o]=inv(x,y);assert(Math.abs(a-41.9)<1e-9&&Math.abs(o-12.5)<1e-9);assert(Math.abs(lato(41.9)-1820.7)<1);
let s=sole(Date.UTC(2026,11,18,11,7),41.9,12.5);assert(Math.abs(s.alt/RAD-24.71)<.5,"mezzogiorno d'inverno "+s.alt/RAD);assert(Math.abs(Math.abs(s.az/RAD)-180)<2);
const m=(g,h)=>{const q=sole(Date.UTC(2026,11,g,h),41.9,12.5);return momento(q.alt,q.az)};
assert.deepEqual([m(18,7),m(18,11),m(18,15.75|0),m(18,16),m(18,20)],["alba","giorno","tramonto","tramonto","notte"]);
// incrocio: nord-sud a doppio senso, est-ovest a senso unico verso est
const g=new Griglia(new Float32Array([0,100,0,-100,7,0,2, -100,0,100,0,5,1,1]));
let r=g.trova(3,40,0);assert(r.w==7&&Math.abs(r.x)<1e-6&&Math.abs(r.h)<1e-6&&corsia(r)==1.75);
assert(Math.abs(Math.abs(g.trova(3,40,Math.PI).h)-Math.PI)<1e-6,"verso sud");
assert(g.trova(3,2,-Math.PI/2).w==5,"verso est prende l'altra strada");assert(g.trova(60,60,0)==null);
assert(g.trova(60,1,Math.PI/2,20).uno&&g.trova(60,1,Math.PI/2,20,true)==null,"contromano solo se permesso");
// aggancio: via principale verso nord e una parallela a 14 m; punti storti verso la parallela non spostano l'auto, una svolta vera sì
{const {Aggancio,vicini}=await import("./geo.js");const k=new Griglia(new Float32Array([0,300,0,0,6,0,2, 0,0,0,-300,6,0,2, 14,300,14,-300,6,0,2, 0,0,-200,0,6,0,2])),ag=()=>new Aggancio((x,z,m)=>vicini(k,x,z,m).map(b=>({...b,k:b.i+":"})));
 let a=ag(),q;for(let i=0;i<20;i++){q=a.punto(i%5==3?9:2,250-i*10,0,10,8);assert(Math.abs(q.x)<.1,"preso dalla parallela al punto "+i)}
 a=ag();for(let i=0;i<10;i++)q=a.punto(1,90-i*10,0,10,5);for(let i=1;i<5;i++)q=a.punto(-i*10,2,Math.PI/2,10,5);assert(Math.abs(q.z)<.1&&Math.abs(ang(q.h-Math.PI/2))<.01,"svolta seguita");
 a=ag();for(let i=0;i<6;i++)q=a.punto(80,90-i,0,1,5);assert(q==null,"parcheggio: fuori strada");
 a=ag();for(let i=0;i<6;i++)q=a.punto(1,90-i*10,0,10,5);a.sposta(0,100);assert(a.u[1]==-60)}
import {daCodice} from "./meteo.js";
assert.deepEqual(daCodice({weather_code:0,cloud_cover:10,precipitation:0,visibility:24000}),{n:.1,p:0,s:0,f:0,t:0});
let w=daCodice({weather_code:61,cloud_cover:90,precipitation:1,visibility:9000});assert(w.n==1&&w.p>.5&&!w.s&&!w.t);
assert(daCodice({weather_code:95,precipitation:9}).t==1&&daCodice({weather_code:95,precipitation:9}).p==1);assert(daCodice({weather_code:73,precipitation:1}).s>=.5);assert(daCodice({weather_code:45}).f==1);
// rotonda (raggio 15, senso antiorario) con quattro bracci: si arriva da sud; 1ª uscita est, 2ª nord, 3ª ovest, 4ª indietro
{const {rotonda}=await import("./geo.js"),s=[];for(let i=0;i<24;i++){const p=a=>[15*Math.sin(a),15*Math.cos(a)],a=i*Math.PI/12;s.push(...p(a),...p(a+Math.PI/12),7,1,1)}for(const[x,z]of[[1,0],[0,-1],[-1,0],[0,1]])s.push(x*15,z*15,x*120,z*120,7,0,2);
 const k=new Griglia(new Float32Array(s)),t=(...a)=>k.trova(...a),esci=n=>rotonda(t,0,40,0,n)?.at(-1)[2];
 for(const[n,h]of[[1,-Math.PI/2],[2,0],[3,Math.PI/2],[4,Math.PI]])assert(esci(n)&&Math.abs(ang(esci(n).h-h))<.1,"uscita "+n+" "+esci(n)?.h);assert(rotonda((...a)=>g.trova(...a),0,60,0,1)==null,"incrocio normale")}
console.log("geo e meteo ok");
