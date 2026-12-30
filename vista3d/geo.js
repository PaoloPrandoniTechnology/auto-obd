// Conti puri (niente three, niente rete): coordinate, sole, strada sotto l'auto. Provati da prova.js.
export const E=4096,Z=14,N=2**Z,RAD=Math.PI/180;
/** lat/lon → coordinate in tessere z14 (con la parte decimale). */
export const tess=(lat,lon)=>[(lon+180)/360*N,(1-Math.asinh(Math.tan(lat*RAD))/Math.PI)/2*N];
export const inv=(tx,ty)=>[Math.atan(Math.sinh(Math.PI*(1-2*ty/N)))/RAD,tx/N*360-180];
/** Lato di una tessera in metri a quella latitudine. */
export const lato=lat=>40075016.686*Math.cos(lat*RAD)/N;
export const ang=a=>Math.atan2(Math.sin(a),Math.cos(a));
/** Sole: altezza e azimut (da nord, verso est) in radianti. Precisione sotto il grado: basta per la luce. */
export function sole(ms,lat,lon){const d=ms/864e5-10957.5,g=(357.529+.98560028*d)*RAD,q=280.459+.98564736*d,l=(q+1.915*Math.sin(g)+.02*Math.sin(2*g))*RAD,e=23.439*RAD;
 const ra=Math.atan2(Math.cos(e)*Math.sin(l),Math.cos(l)),de=Math.asin(Math.sin(e)*Math.sin(l)),H=((18.697374558+24.06570982441908*d)*15+lon)*RAD-ra,f=lat*RAD;
 return{alt:Math.asin(Math.sin(f)*Math.sin(de)+Math.cos(f)*Math.cos(de)*Math.cos(H)),az:Math.atan2(-Math.sin(H),Math.tan(de)*Math.cos(f)-Math.sin(f)*Math.cos(H))}}
export const momento=(alt,az)=>alt>9*RAD?"giorno":alt<-7*RAD?"notte":Math.sin(az)>0?"alba":"tramonto";
/** Segmenti di strada [ax,az,bx,bz,larghezza,senso unico,corsie]… con ricerca a quadretti. Direzione h: avanti = (-sin h, -cos h), 0 = nord. */
export const P=7,Q=25;
export class Griglia{
 constructor(s){this.s=s;this.m=new Map;for(let i=0;i<s.length;i+=P){const r=s[i+4]/2+3,a=Math.floor((Math.min(s[i],s[i+2])-r)/Q),b=Math.floor((Math.max(s[i],s[i+2])+r)/Q),c=Math.floor((Math.min(s[i+1],s[i+3])-r)/Q),d=Math.floor((Math.max(s[i+1],s[i+3])+r)/Q);
  const dx=s[i+2]-s[i],dz=s[i+3]-s[i+1],l=Math.hypot(dx,dz)||1;
  for(let x=a;x<=b;x++)for(let z=c;z<=d;z++){if(Math.abs(((x+.5)*Q-s[i])*dz-((z+.5)*Q-s[i+1])*dx)/l>Q*.71+r)continue;const k=x*4096+z;const v=this.m.get(k);v?v.push(i):this.m.set(k,[i])}}}
 /** Strada più vicina entro [max] m e allineata a h (h null = qualunque); [legale] = mai contromano. */
 trova(x,z,h,max=20,legale=false){const s=this.s;let o=null,m=1e9;const n=Math.ceil(max/Q),X=Math.floor(x/Q),Y=Math.floor(z/Q);
  for(let a=X-n;a<=X+n;a++)for(let b=Y-n;b<=Y+n;b++)for(const i of this.m.get(a*4096+b)||[]){const ax=s[i],az=s[i+1],dx=s[i+2]-ax,dz=s[i+3]-az,l2=dx*dx+dz*dz;if(!l2)continue;
   const t=Math.max(0,Math.min(1,((x-ax)*dx+(z-az)*dz)/l2)),px=ax+t*dx,pz=az+t*dz,d=Math.hypot(px-x,pz-z);if(d>max)continue;let hs=Math.atan2(-dx,-dz),p=d;
   if(h!=null){let e=ang(hs-h),contro=false;if(Math.abs(e)>Math.PI/2){e=ang(e+Math.PI);hs=ang(hs+Math.PI);contro=true}if(Math.abs(e)>.9||legale&&contro&&s[i+5])continue;p+=Math.abs(e)*14+(contro&&s[i+5]?6:0)}
   if(p<m){m=p;o={d,x:px,z:pz,h:hs,w:s[i+4],uno:s[i+5],c:s[i+6]}}}return o}
}
/** Metri a destra della mezzeria dove viaggia l'auto. */
export const corsia=r=>r.uno?(r.c>1?r.w/2-r.w/r.c*(r.c>2?1.5:.5):0):r.w/4;
/** Segmenti della griglia entro [max] m dal punto, con il piede della perpendicolare. */
export function vicini(g,x,z,max){const s=g.s,o=[],n=Math.ceil(max/Q),X=Math.floor(x/Q),Y=Math.floor(z/Q),visti=new Set;for(let a=X-n;a<=X+n;a++)for(let b=Y-n;b<=Y+n;b++)for(const i of g.m.get(a*4096+b)||[]){if(visti.has(i))continue;visti.add(i);const ax=s[i],az=s[i+1],dx=s[i+2]-ax,dz=s[i+3]-az,l=Math.hypot(dx,dz);if(!l)continue;
 const t=Math.max(0,Math.min(1,((x-ax)*dx+(z-az)*dz)/(l*l))),px=ax+dx*t,pz=az+dz*t,d=Math.hypot(px-x,pz-z);if(d<=max)o.push({i,d,x:px,z:pz,t,l,ax,az,bx:s[i+2],bz:s[i+3],w:s[i+4],uno:s[i+5],h:Math.atan2(-dx,-dz)})}return o}
/**
 * Su quale strada siamo: a ogni punto GPS si confrontano tutte le strade vicine per distanza, direzione e raggiungibilità da dove si era
 * prima (Viterbi in avanti), così una via parallela o una traversa non ruba l'auto per un punto storto.
 * cerca(x,z,max) = segmenti vicini nelle coordinate del mondo, con chiave k unica.
 */
export class Aggancio{
 constructor(cerca){this.cerca=cerca;this.c=[];this.u=null}
 sposta(dx,dz){for(const q of this.c){q.x-=dx;q.z-=dz}if(this.u){this.u[0]-=dx;this.u[1]-=dz}}
 /** Metri di strada da ogni tratto raggiungibile partendo da q nel suo verso. */
 raggiungi(q,lim){const o=new Map,m=new Map([[q.k+q.v,0]]),coda=[[q,0]];for(let n=0;coda.length&&n<500;n++){let j=0;for(let i=1;i<coda.length;i++)if(coda[i][1]<coda[j][1])j=i;const[a,s]=coda.splice(j,1)[0],e=a.v>0?[a.bx,a.bz]:[a.ax,a.az],f=s+Math.hypot(e[0]-a.x,e[1]-a.z),key=a.k+a.v;
   if(!o.has(key))o.set(key,{s,x:a.x,z:a.z});if(f>lim)continue;
   for(const b of this.cerca(e[0],e[1],1.2))for(const v of[1,-1]){if(v<0&&b.uno)continue;if((v>0?1-b.t:b.t)*b.l<.05)continue;const h=v>0?b.h:ang(b.h+Math.PI);if(Math.abs(ang(h-(a.v>0?a.h:ang(a.h+Math.PI))))>2.6)continue;const kk=b.k+v;if((m.get(kk)??1e9)<=f)continue;m.set(kk,f);coda.push([{...b,v},f])}}return o}
 /** h = direzione GPS o null, v m/s, prec m. Torna {x,z,h,w} sulla strada giusta, null se siamo fuori strada. */
 punto(x,z,h,v,prec,dt=1){const sig=Math.max(4,Math.min(20,prec*.8)),dg=this.u?Math.hypot(x-this.u[0],z-this.u[1]):0;if(dt>12||dg>400)this.c=[];this.u=[x,z];
  const c=[];for(const b of this.cerca(x,z,Math.min(45,sig*4)))for(const s of[1,-1]){let p=.5*(b.d/sig)**2;const hs=s>0?b.h:ang(b.h+Math.PI);if(s<0&&b.uno)p+=4;if(h!=null&&v>2)p+=Math.min(8,.5*(ang(hs-h)/.32)**2);c.push({...b,v:s,hs,e:p,p})}
  c.sort((a,b)=>a.e-b.e);c.length=Math.min(c.length,14);const fuori={fuori:true,e:9,p:9};
  if(this.c.length){const da=this.c.map(a=>a.fuori?[a,null]:[a,this.raggiungi(a,dg+50)]);for(const b of[...c,fuori]){let m=1e9;for(const[a,r]of da){let t=6;if(a.fuori||b.fuori)t=a.fuori&&b.fuori?0:4;else{const q=r.get(b.k+b.v);if(q){const s=q.s+((b.x-q.x)*-Math.sin(b.hs)+(b.z-q.z)*-Math.cos(b.hs));t=s<-6?6:Math.min(6,Math.abs(s-dg)/Math.max(5,dg*.2))}}m=Math.min(m,a.p+t)}b.p=b.e+m}}
  c.push(fuori);c.sort((a,b)=>a.p-b.p);const m=c[0].p;this.c=c.filter(q=>q.p<m+12).slice(0,8);for(const q of this.c)q.p-=m;const b=this.c[0];return b.fuori?null:{x:b.x,z:b.z,h:b.hs,w:b.w,uno:b.uno,c:1}}
}

/**
 * Dentro una rotonda fino all'uscita numero [n]: dal punto d'ingresso (x,z, direzione h d'arrivo) si gira in senso antiorario tenendo la
 * sinistra e si contano le strade che si aprono a destra. Ritorna [[x,z,strada]…] fin dentro la via d'uscita; null se l'anello non si
 * richiude (una traversa a senso unico non è una rotonda) o se le uscite non bastano.
 */
export function rotonda(trova,x,z,h,n){
 const giro=r0=>{const o=[[r0.x,r0.z,r0]];let r=r0,fatti=0,tot=0;for(let i=0;i<110;i++){const q=trova(r.x-Math.sin(r.h+.12)*3,r.z-Math.cos(r.h+.12)*3,r.h+.3,4,true);if(!q||!q.uno)return null;const d=Math.hypot(q.x-r.x,q.z-r.z);if(d<.8)return null;fatti+=d;tot+=ang(q.h-r.h);if(tot<-.9)return null;r=q;o.push([r.x,r.z,r]);
  if(fatti>18&&Math.hypot(r.x-r0.x,r.z-r0.z)<3.2)return tot>5&&tot<7.6?o:null}return null};
 let o=null;for(let a=0;a<46&&!o;a+=2){const px=x-Math.sin(h)*a,pz=z-Math.cos(h)*a;for(const d of[.8,1.2,.5]){const q=trova(px,pz,h-d,3,true);if(q&&q.uno&&ang(q.h-h)<-.25&&(o=giro(q)))break}}
 if(!o)return null;let viste=0,libero=true,fatti=0;
 for(let i=1;i<o.length;i++){const r=o[i][2];fatti+=Math.hypot(o[i][0]-o[i-1][0],o[i][1]-o[i-1][1]);let u=null;
  for(const[dh,l]of[[-.65,11],[-1,10],[-.4,13]]){const t=trova(r.x-Math.sin(r.h+dh)*l,r.z-Math.cos(r.h+dh)*l,r.h+dh,3.2,true),e=t&&ang(t.h-r.h);if(t&&e<-.2&&e>-1.75&&o.every(p=>Math.hypot(p[0]-t.x,p[1]-t.z)>2.5)){u=t;break}}
  if(u&&libero&&fatti>7){libero=false;if(++viste==n)return[...o.slice(0,i+1),[u.x,u.z,u]]}else if(!u)libero=true}
 return null}
