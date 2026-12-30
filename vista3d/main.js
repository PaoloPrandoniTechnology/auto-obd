import * as T from "three";
import {EffectComposer} from "three/addons/postprocessing/EffectComposer.js";
import {RenderPass} from "three/addons/postprocessing/RenderPass.js";
import {UnrealBloomPass} from "three/addons/postprocessing/UnrealBloomPass.js";
import {OutputPass} from "three/addons/postprocessing/OutputPass.js";
import {mergeGeometries} from "three/addons/utils/BufferGeometryUtils.js";
import {E,RAD,tess,inv,lato,ang,sole as sole_,momento,Griglia,corsia,vicini as viciniA,Aggancio,rotonda} from "./geo.js";
import {daCodice} from "./meteo.js";
// Vista di guida 3D. Il telefono chiama pos(), sensi(), dati(); i conti stanno in geo.js, le mappe in mappa.js (worker).
const $=s=>document.querySelector(s),V=(x,y,z)=>new T.Vector3(x,y,z),cl=T.MathUtils.clamp,mix=T.MathUtils.lerp;
const rnd=i=>{const x=Math.sin(i*12.9898)*43758.5453;return x-Math.floor(x)};
const R=new T.WebGLRenderer({canvas:$("#c"),antialias:false,powerPreference:"high-performance"});
R.shadowMap.enabled=true;R.shadowMap.type=T.PCFSoftShadowMap;R.shadowMap.autoUpdate=false;R.toneMapping=T.ACESFilmicToneMapping;
const S=new T.Scene(),cam=new T.PerspectiveCamera(46,1,1,2600),mondo=new T.Group(),terra=new T.Group();S.add(mondo,terra);
const U={t:{value:0},notte:{value:1},refl:{value:null},res:{value:new T.Vector2()},bagnato:{value:1},mia:{value:V(0,0,0)},luci:{value:1},plastico:{value:0},occhio:{value:0},mira:{value:new T.Vector3(.5,.4,1)},pioggia:{value:0},neve:{value:0},nebbia:{value:0},soleD:{value:V(0,1,0)},soleC:{value:new T.Color},lontC:{value:new T.Color},ombre:{value:0},alto:{value:0},lamp:{value:0},mosso:{value:0},fuori:{value:0}};
const ARIA=`
{float m=max(gl_FragColor.r,max(gl_FragColor.g,gl_FragColor.b)),e=max(0.,m-1.1);if(e>0.)gl_FragColor.rgb*=(1.1+e/(1.+e*.7))/m;}
#ifdef USE_FOG
{vec3 vd=(vec4(-vViewPosition,0.)*viewMatrix).xyz;vec2 wp=(cameraPosition+vd).xz+soleD.xz*60.;
 if(ombre>0.){float nu=vn(wp*.0042+t*vec2(.016,.009))*.68+vn(wp*.013+t*vec2(.03,.016))*.32;gl_FragColor.rgb*=1.-ombre*smoothstep(.50,.70,nu);}
 float verso=dot(normalize(vd.xz+1e-4),normalize(soleD.xz+1e-4))*.5+.5;vec3 fc=mix(mix(fogColor,lontC,.45*(1.-verso)),soleC,.75*verso*verso*verso*verso);
 gl_FragColor.rgb=mix(gl_FragColor.rgb,fc,1.-exp(-fogDensity*fogDensity*vFogDepth*vFogDepth));}
#endif
if(!(dot(gl_FragColor.rgb,vec3(1.))<1e4))gl_FragColor.rgb=vec3(.1);`;
const NOISE=`float h21(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h21(i),h21(i+vec2(1,0)),f.x),mix(h21(i+vec2(0,1)),h21(i+vec2(1,1)),f.x),f.y);}
float fbm(vec2 p){float a=.5,s=0.;for(int i=0;i<4;i++){s+=a*vn(p);p=p*2.03+7.1;a*=.5;}return s;}`;
function patch(m,{v="",vm="",f="",col="",rough="",emis="",out="",pre=""}){const ch=[v,f,col,rough,emis,out,pre].join("|");m.customProgramCacheKey=()=>ch;m.onBeforeCompile=s=>{for(const k in U)s.uniforms[k]=U[k];
 s.vertexShader=s.vertexShader.replace("#include <common>","#include <common>\n"+v).replace("#include <begin_vertex>","#include <begin_vertex>\n"+vm);
 s.fragmentShader=s.fragmentShader.replace("#include <common>",`#include <common>\nuniform float t,notte,bagnato,luci,plastico,occhio,pioggia,neve,nebbia,ombre,alto,lamp,mosso,fuori;uniform vec3 mia;uniform vec3 mira,soleD,soleC,lontC;uniform vec2 res;float b2(vec2 a){a=floor(a);return fract(a.x/2.+a.y*a.y*.75);}float ret(vec2 a){return b2(.5*a)*.25+b2(a)+.03;}float buco(){return length((gl_FragCoord.xy/res-mira.xy)*vec2(res.x/res.y,1.));}uniform vec3 auto_;uniform sampler2D refl;\n`.replace("uniform vec3 auto_;","")+NOISE+f)
 .replace("#include <map_fragment>","#include <map_fragment>\n"+pre+col).replace("#include <metalnessmap_fragment>","#include <metalnessmap_fragment>\n"+rough)
 .replace("#include <emissivemap_fragment>","#include <emissivemap_fragment>\n"+emis).replace("#include <opaque_fragment>",out+"\n#include <opaque_fragment>").replace("#include <fog_fragment>",ARIA);};return m}
/* ---------- cielo ---------- */
const CU={a:{value:new T.Color},b:{value:new T.Color},o:{value:new T.Color},sole:{value:V(0,1,0)},sc:{value:new T.Color},nubi:{value:0},stelle:{value:0}};U.soleD=CU.sole;
const cieloM=new T.ShaderMaterial({side:T.BackSide,depthWrite:false,fog:false,uniforms:CU,vertexShader:`varying vec3 d;void main(){d=position;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}`,
 fragmentShader:`varying vec3 d;uniform vec3 a,b,o,sole,sc;uniform float nubi,stelle;${NOISE}
 void main(){vec3 n=normalize(d);float h=max(n.y,0.);vec3 c=mix(b,a,pow(h,.45));c=mix(c,o,exp(-h*9.));float s=max(dot(n,sole),0.);c+=sc*(pow(s,900.)*7.+pow(s,24.)*.5+pow(s,4.)*.16);
 vec2 q=n.xz/(n.y+.12)*1.4;float k=smoothstep(.48,.85,fbm(q)+.25*fbm(q*3.1))*smoothstep(.02,.22,n.y);c=mix(c,mix(o,sc*.5+b,.45)*1.15,k*nubi);
 vec2 g=floor(n.xz/(n.y+.3)*210.);c+=stelle*step(.9972,h21(g))*smoothstep(.12,.5,n.y)*(1.-k)*.9*h21(g+3.);
 if(n.y<0.)c=mix(o,o*.35,min(1.,-n.y*6.));gl_FragColor=vec4(c,1.);}`});
const cielo=new T.Mesh(new T.SphereGeometry(2000,48,32),cieloM);cielo.renderOrder=2.5;S.add(cielo);
const pm=new T.PMREMGenerator(R),cs=new T.Scene();cs.add(new T.Mesh(new T.SphereGeometry(50,48,32),cieloM));
const sole=new T.DirectionalLight(0xffffff,1);sole.castShadow=true;sole.shadow.mapSize.set(1536,1536);Object.assign(sole.shadow.camera,{left:-75,right:75,top:75,bottom:-75,near:1,far:420});sole.shadow.bias=-.0004;sole.shadow.normalBias=.06;S.add(sole,sole.target);
const emi=new T.HemisphereLight(0xffffff,0x444444,1);S.add(emi);
/* ---------- terreno e strade ---------- */
const RIFL=`{vec2 uv=gl_FragCoord.xy/res;float dist=length(vViewPosition);float bump=((vn(vW.xz*6.)-.5)*.012+pioggia*(vn(vW.xz*11.+vec2(t*9.,-t*7.))-.5)*.03)*(1.-smoothstep(15.,60.,dist));vec3 r=vec3(0.);float k=0.;
 for(int i=-3;i<=3;i++){float w=1.-abs(float(i))*.22;r+=w*min(texture2D(refl,uv+vec2(bump*.5,bump+float(i)*.0065)).rgb,vec3(6.));k+=w;}r/=k;
 float fr=.05+.95*pow(1.-clamp(dot(normalize(vViewPosition),normalize(vNormal)),0.,1.),4.);float poz=smoothstep(.40,.66,fbm(vW.xz*.16));
 outgoingLight=outgoingLight*(1.-.25*bagnato*poz)+r*fr*bagnato*SPEC*(.45+.75*poz);}`;
const vW={v:"varying vec3 vW;",vm:"vW=(modelMatrix*vec4(transformed,1.)).xyz;"};
const suoloDi=(urb)=>patch(new T.MeshStandardMaterial({color:0x7d7a73,roughness:.95}),{...vW,f:"varying vec3 vW;",col:`float gg=fbm(vW.xz*.05),fi=fbm(vW.xz*1.7);float gm=fbm(vW.xz*.31+gg*3.),cort=smoothstep(${urb?".50,.60":".33,.50"},gg*.6+gm*.4);vec3 pav=${urb?"mix(vec3(.130,.126,.118),vec3(.205,.196,.180),vn(vW.xz*.07+9.))":"mix(vec3(.112,.104,.078),vec3(.172,.158,.122),vn(vW.xz*.09+9.))"};vec3 erba=mix(vec3(.052,.066,.026),vec3(.105,.104,.050),gm);diffuseColor.rgb=mix(pav,erba,cort)*(.72+.56*fi);{float vz=(1.-smoothstep(10.,38.,length(vViewPosition)))*(1.-.85*mosso);if(vz>0.)diffuseColor.rgb*=1.+vz*((vn(mat2(.80,.60,-.60,.80)*vW.xz*13.+2.*vn(vW.xz*3.1))-.5)*.55+(vn(mat2(.45,.89,-.89,.45)*vW.xz*41.+3.*vn(vW.zx*7.3))-.5)*.55);}diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.5),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.8),neve*.9);`});
const suoloM=suoloDi(false),urbanoM=suoloDi(true);Object.assign(urbanoM,{polygonOffset:true,polygonOffsetFactor:-.3,polygonOffsetUnits:-.5});
const marciaM=patch(new T.MeshStandardMaterial({color:0x8f8b84,roughness:.85,polygonOffset:true,polygonOffsetFactor:-1,polygonOffsetUnits:-2}),{...vW,f:"varying vec3 vW;",
 col:`vec2 pc=fract(vW.xz*1.25);vec2 pa=fwidth(vW.xz*1.25),pf=smoothstep(vec2(0.),pa+.03,min(pc,1.-pc));float fug=pf.x*pf.y;float vic=(1.-smoothstep(.12,.45,max(pa.x,pa.y)))*(1.-.6*mosso);diffuseColor.rgb=vec3(.31,.30,.285)*(.8+.35*fbm(vW.xz*.9))*mix(1.,mix(.72,1.,fug),vic);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.62),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.75),neve*.8);`,emis:`totalEmissiveRadiance+=vec3(1.,.52,.20)*lamp*alto*(.05+.12*vn(vW.xz*.05));`,out:RIFL.replace("SPEC",".28")});
const stradaM=patch(new T.MeshStandardMaterial({color:0x2b2c2e,roughness:.8,polygonOffset:true,polygonOffsetFactor:-3,polygonOffsetUnits:-6}),{...vW,f:"varying vec3 vW;",
 col:`float gr=vn(mat2(.57,.82,-.82,.57)*vW.xz*31.+2.*vn(vW.xz*5.3)),vc=(1.-smoothstep(5.,17.,length(vViewPosition)))*(1.-.85*mosso),us=fbm(vW.xz*.11);diffuseColor.rgb=mix(vec3(.050,.051,.054),vec3(.088,.086,.082),smoothstep(.3,.7,us))*(.80+.42*fbm(vW.xz*.55))*(1.+(gr-.5)*.55*vc);diffuseColor.rgb*=1.-.22*smoothstep(.60,.64,vn(vW.xz*.085+31.));diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.17,.172,.18),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.5),neve*smoothstep(.35,.7,fbm(vW.xz*.5)));`,
 rough:`roughnessFactor=mix(.86,.42,bagnato*.7);`,emis:`totalEmissiveRadiance+=vec3(1.,.50,.17)*lamp*alto*(.05+.16*smoothstep(.35,.75,vn(vW.xz*.045)));`,out:RIFL.replace("SPEC","1.")});
const cordoloM=patch(new T.MeshStandardMaterial({color:0xb9b4aa,roughness:.8,polygonOffset:true,polygonOffsetFactor:-2,polygonOffsetUnits:-4}),{...vW,f:"varying vec3 vW;",col:`diffuseColor.rgb=mix(vec3(.42,.41,.385)*(.75+.4*fbm(vW.xz*1.4)),vec3(.31),smoothstep(30.,110.,length(vViewPosition)));diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.62),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.75),neve*.8);`});
const linM=patch(new T.MeshStandardMaterial({color:0xd9d8d2,roughness:.6,polygonOffset:true,polygonOffsetFactor:-6,polygonOffsetUnits:-12}),{...vW,f:"varying vec3 vW;",col:`float lv=length(vViewPosition);float us=(1.-smoothstep(.16,.36,fbm(vW.xz*3.)))*(1.-smoothstep(18.,40.,lv));diffuseColor.rgb*=.62+.5*fbm(vW.xz*2.);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.10),us*.75);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.20),smoothstep(70.,260.,lv)*.8);`,emis:"totalEmissiveRadiance+=vec3(.05)*notte;"});
const verdeM=patch(new T.MeshStandardMaterial({color:0x32451f,roughness:1,polygonOffset:true,polygonOffsetFactor:-.5,polygonOffsetUnits:-1}),{...vW,f:"varying vec3 vW;",col:`float ga=fbm(vW.xz*.035),gb=fbm(vW.xz*.42+ga*4.);diffuseColor.rgb=mix(mix(vec3(.040,.062,.018),vec3(.085,.105,.036),gb),vec3(.135,.125,.062),smoothstep(.45,.75,ga)*.6)*(.72+.56*vn(vW.xz*6.));{float vz=(1.-smoothstep(10.,38.,length(vViewPosition)))*(1.-.85*mosso);if(vz>0.)diffuseColor.rgb*=1.+vz*((vn(mat2(.80,.60,-.60,.80)*vW.xz*13.+2.*vn(vW.xz*3.1))-.5)*.55+(vn(mat2(.45,.89,-.89,.45)*vW.xz*41.+3.*vn(vW.zx*7.3))-.5)*.55);}diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.42,.46,.38),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.82),neve*.95);`});
const campoM=patch(new T.MeshStandardMaterial({color:0x5a5236,roughness:1,polygonOffset:true,polygonOffsetFactor:-.5,polygonOffsetUnits:-1}),{...vW,f:"varying vec3 vW;",col:`vec2 p=mat2(.94,.34,-.34,.94)*vW.xz,lot=vec2(95.,170.);float rg=floor(p.y/lot.y);p.x+=h21(vec2(rg,3.))*60.;vec2 cc=vec2(floor(p.x/lot.x),rg),fp=fract(p/lot)*lot;float k=h21(cc+.5),k2=h21(cc+7.5);
 vec3 cA=k<.30?vec3(.155,.112,.072):k<.62?vec3(.060,.086,.026):k<.85?vec3(.185,.160,.088):vec3(.095,.108,.042);float an=k2>.5?p.x:p.y,ap=clamp(fwidth(an)*1.2,.0,1.),sol=mix(.5+.5*sin(an*(k<.30?4.2:2.6)),.5,ap);
 float bd=min(min(fp.x,lot.x-fp.x),min(fp.y,lot.y-fp.y));diffuseColor.rgb=cA*(.74+.26*sol+.40*fbm(vW.xz*.05)-.1)*(.9+.2*vn(vW.xz*1.3));diffuseColor.rgb=mix(vec3(.062,.075,.030),diffuseColor.rgb,smoothstep(.6,2.2,bd));
 diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.46,.48,.42),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.82),neve*.95);`});
const acquaM=patch(new T.MeshStandardMaterial({color:0x10262e,roughness:.07,metalness:.25}),{...vW,f:"varying vec3 vW;",
 emis:`{vec2 q=vW.xz*.55;float e=.12,a=vn(q+t*.5)+.5*vn(q*2.3-t*.7),bx=vn(q+vec2(e,0.)+t*.5)+.5*vn((q+vec2(e,0.))*2.3-t*.7),bz=vn(q+vec2(0.,e)+t*.5)+.5*vn((q+vec2(0.,e))*2.3-t*.7);vec3 nw=normalize(vec3((a-bx)*.35,1.,(a-bz)*.35));normal=normalize((viewMatrix*vec4(nw,0.)).xyz);}`});
/* ---------- edifici: i varying sono centroid perché sui muri visti di taglio i bordi estrapolano fino a NaN, e un NaN nel bloom annerisce mezzo schermo ---------- */
const casaM=patch(new T.MeshStandardMaterial({color:0xffffff,roughness:.9,side:T.DoubleSide}),{
 v:"attribute vec4 fa;attribute vec3 fb,fc;centroid varying vec4 vA;centroid varying vec3 vB,vC,vW;",vm:"vA=fa;vB=fb;vC=fc;vW=(modelMatrix*vec4(transformed,1.)).xyz;",
 f:`centroid varying vec4 vA;centroid varying vec3 vB,vC,vW;uniform vec3 auto3;float box(vec2 p,vec2 b,float a){vec2 d=abs(p)-b;return 1.-smoothstep(-a,a,max(d.x,d.y));}`.replace("uniform vec3 auto3;",""),
 pre:`float vet=0.,luce=0.,pers=0.,lucido=0.,tlu=0.,insT=0.;vec3 insC=vec3(0.);vec3 intc=vec3(0.);float dd=length(vViewPosition);
 if(occhio>0.){float far=length(vViewPosition);float m=(1.-smoothstep(mira.z*.35,mira.z,buco()))*(mira.z>.15?.97:.58)*(1.-smoothstep(occhio*.8,occhio*.98,far));if(fuori>0.)m=max(m,fuori*(1.-smoothstep(5.,11.,distance(vW.xz,mia.xz))));if(m>ret(gl_FragCoord.xy))discard;}`,
 col:`vec3 base=vC;if(vB.z<.5){float H=vA.w,L=vA.z,y=vA.y,x=vA.x;float piani=max(1.,floor(H/3.15)),ph=(H-.5)/piani,f=floor(y/ph),fy=y-f*ph;float bays=max(1.,floor(L/(vB.y>.5?4.2:2.75))),bw=L/bays,b=floor(x/bw),fx=x-(b+.5)*bw;
  float fw=fwidth(x)+fwidth(y),aa=clamp(fw,.01,.5),lf=smoothstep(.40,1.15,fw);float id=h21(vec2(b+floor(vB.x*991.),f+floor(vB.x*313.)));bool neg=f<.5&&vB.x>.45&&H>6.5&&vB.y<1.5;
  vec2 ws=neg?vec2(bw*.40,1.15):vec2(min(.58,bw*.3),vB.x>.6?.98:.76);float cy=neg?1.35:ph*.53;float ok=step(1.6,bw)*step(2.2,H)*step(vB.y,1.5);
  float tel=box(vec2(fx,fy-cy),ws+.11,aa)*ok;vet=box(vec2(fx,fy-cy),ws,aa)*ok;{float q=min(1.,4.*ws.x*ws.y/(bw*ph))*ok;vet=mix(vet,q,lf);tel=mix(tel,q,lf);}float mont=neg?0.:(1.-smoothstep(.02,.03+aa,abs(fx)))*vet;
  pers=(!neg&&vB.x<.62&&vB.y<.5)?box(vec2(abs(fx)-ws.x*1.55,fy-cy),vec2(ws.x*.48,ws.y+.03),aa)*ok:0.;pers=mix(pers,(!neg&&vB.x<.62&&vB.y<.5)?min(1.,3.84*ws.x*ws.y/(bw*ph))*ok:0.,lf);
  base*=.86+.28*fbm(vW.xz*.4+vW.y*.35);base*=mix(.62,1.,smoothstep(0.,1.5,y));base*=1.-.35*smoothstep(H-1.1,H-.35,y);
  float corn=smoothstep(H-.38-aa,H-.38,y);base=mix(base,vC*1.15+.04,corn);float fas=(1.-smoothstep(.07,.07+aa,abs(fy-.02)))*step(.5,f)*step(.35,vB.x)*(1.-lf);base=mix(base,vC*1.12+.03,fas*.7);
  base=mix(base,vC*1.2+.06,tel*(1.-vet));vec3 pc=mix(vec3(.07,.12,.08),vec3(.16,.09,.05),step(.5,fract(vB.x*17.)));base=mix(base,pc*(.75+.35*mix(smoothstep(.35,.65,fract(fy*9.)),.5,smoothstep(.02,.07,fwidth(y)))),pers*(1.-.2*lf));
  vec3 vv=vec3(.018,.024,.03);base=mix(base,vv,vet);base=mix(base,vec3(.5),mont*.8);base*=1.-.6*vet*smoothstep(ws.y-.20,ws.y-.02,fy-cy)*(1.-lf);
  if(!neg&&ok>0.&&lf<1.){float sy=fy-cy+ws.y;base=mix(base,vC*1.18+.05,box(vec2(fx,sy+.13),vec2(ws.x+.17,.045),aa)*.9*(1.-lf));base*=1.-.38*box(vec2(fx,sy+.27),vec2(ws.x+.15,.08),max(aa,.06))*(1.-lf);}
  if(neg&&ok>0.){vec2 vq=vec2(fx,fy-cy);float ser=step(h21(vec2(id,3.)),.26),fa_=fwidth(fy),st=mix(smoothstep(.3,.7,fract(fy*8.)),.5,smoothstep(.03,.08,fa_));float tl=(1.-smoothstep(.02,.03+aa,abs(abs(vq.x)-ws.x*.33)))*vet+(1.-smoothstep(.02,.03+aa,abs(vq.y-.62)))*vet;
   base=mix(base,vec3(.20,.205,.21)*(.75+.5*st),vet*ser);base=mix(base,vec3(.09),min(tl,1.)*(1.-ser)*.9);
   float ins=box(vec2(fx,fy-2.92),vec2(ws.x+.05,.24),aa)*step(.34,h21(vec2(id,11.)));vec3 ic=mix(vec3(.55,.06,.05),vec3(.05,.16,.34),step(.4,h21(vec2(id,12.))));ic=mix(ic,vec3(.05,.24,.13),step(.75,h21(vec2(id,13.))));ic=mix(ic,vec3(.62,.58,.48),step(.6,h21(vec2(id,14.))));
   float sc=step(.45,vn(vec2(fx*7.+id*90.,fy*3.)))*box(vec2(fx,fy-2.92),vec2(ws.x*.62,.10),aa);base=mix(base,mix(ic,vec3(.85),sc*.8),ins);insT=ins*(.35+.65*sc);insC=ic*1.6+.25*sc;vet*=1.-ser;}
  float acc=step(neg?.35:.60,id);vec2 wq=vec2(fx,fy-cy)/ws;vec3 w1=mix(vec3(1.,.62,.28),vec3(1.,.80,.55),h21(vec2(id,2.)));if(h21(vec2(id,5.))>.9)w1=vec3(.55,.75,1.);
  float tenda=mix(1.,.55,step(.55,abs(wq.x))*step(.4,h21(vec2(id,7.))));luce=acc*vet*(1.-mont*.8);intc=w1*(.35+.65*smoothstep(-1.,.9,wq.y))*tenda*(neg?.85:.40+.6*h21(vec2(id,9.)));intc*=.8+.4*vn(wq*3.+id*50.);{float lon=smoothstep(.9,2.6,fw);luce=mix(luce,.10*ok,lon);intc=mix(intc,vec3(.8,.58,.34),lon);}
 }else if(vB.z>1.5){{float tw=fwidth(vA.x*3.2),tf=fract(vA.x*3.2);base*=.7+mix(.5*smoothstep(.35-tw,.35+tw,tf)*(1.-smoothstep(1.-tw,1.,tf)),.32,smoothstep(.25,.6,tw));}base*=.8+.4*fbm(vW.xz*.8);}
 else if(vA.z>.5){base*=.82+.34*fbm(vW.xz*.45);float ax=clamp(fwidth(vA.x)+fwidth(vA.y),.02,.6);vec2 g=vA.xy/vec2(7.4,5.6),c=floor(g),q=(fract(g)-.5)*vec2(7.4,5.6);float k=h21(c+floor(vB.x*97.));
  if(vB.x>.84&&vA.w>6.){float pan=box(q,vec2(2.9,1.5),ax)*step(k,.62);vec2 m=abs(fract(q/vec2(1.16,1.5)+.5)-.5);base=mix(base,mix(vec3(.016,.024,.046),vec3(.13,.14,.15),smoothstep(.47-ax*.3,.48+ax*.3,max(m.x,m.y))*(1.-smoothstep(.2,.5,ax))),pan);lucido=pan;}
  else{float lu=box(q,vec2(.75,.75),ax)*step(k,.20);base=mix(base,vec3(.10,.14,.17),lu);lucido=lu;}}
 diffuseColor.rgb=mix(base,mix(vec3(.80,.79,.77),vec3(.30,.33,.36),vet)-pers*.06-vec3(.05)*step(1.5,vB.z),plastico);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.82),neve*.95*step(.5,vB.z));`,
 rough:`roughnessFactor=mix(roughnessFactor,.06,vet);roughnessFactor=mix(roughnessFactor,.22,lucido);metalnessFactor=mix(metalnessFactor,.55,vet*(1.-plastico));`,emis:`totalEmissiveRadiance+=intc*luce*notte*(1.25+.9*alto)*luci+insC*insT*notte*.8*luci;if(vB.z<.5)totalEmissiveRadiance+=vC*vec3(1.,.50,.18)*lamp*(.05+.10*alto)*exp(-max(vA.y,0.)*.30);`});
/* ---------- mondo a tessere: il worker prepara, qui si mostra solo quello che sta intorno ---------- */
const TERRA=[suoloM,urbanoM,campoM,verdeM,acquaM,marciaM,cordoloM,stradaM,linM];
// suolo dallo strato più alto al più basso: lo stencil calcola ogni punto una volta sola e toglie lo z-fighting
TERRA.forEach(m=>Object.assign(m,{stencilWrite:true,stencilRef:1,stencilFunc:T.NotEqualStencilFunc,stencilZPass:T.ReplaceStencilOp}));
const geo=b=>{const g=new T.BufferGeometry;g.setAttribute("position",new T.BufferAttribute(b.p,3));if(b.n){g.setAttribute("normal",new T.BufferAttribute(b.n,3));g.setAttribute("fa",new T.BufferAttribute(b.a,4));g.setAttribute("fb",new T.BufferAttribute(b.b,3));g.setAttribute("fc",new T.BufferAttribute(b.c,3))}
 else if(b.o)g.setAttribute("o",new T.BufferAttribute(b.o,1));else{const n=new Int8Array(b.p.length);for(let k=1;k<n.length;k+=3)n[k]=127;g.setAttribute("normal",new T.BufferAttribute(n,3,true))}
 g.setIndex(new T.BufferAttribute(b.i,1));g.boundingSphere=new T.Sphere(V(b.s[0],b.s[1],b.s[2]),b.s[3]);return g};
// ombra morbida dove i palazzi toccano terra
const contattoM=new T.ShaderMaterial({transparent:true,depthWrite:false,polygonOffset:true,polygonOffsetFactor:-9,polygonOffsetUnits:-18,uniforms:{f:{value:.5},dens:{value:0}},vertexShader:"attribute float o;uniform float dens;varying float a;void main(){vec4 m=modelViewMatrix*vec4(position,1.);a=o*exp(-dens*dens*dot(m.xyz,m.xyz)*.5);gl_Position=projectionMatrix*m;}",fragmentShader:"uniform float f;varying float a;void main(){gl_FragColor=vec4(0.,0.,0.,a*a*f);}"});
const strato=(gr,b,mat)=>{if(!b.s)return;const x=new T.Mesh(geo(b),mat);x.receiveShadow=true;x.renderOrder=2-TERRA.indexOf(mat)*.1;gr.add(x)};
const suolo=new T.Mesh(new T.PlaneGeometry(6000,6000).rotateX(-Math.PI/2),suoloM);suolo.receiveShadow=true;suolo.renderOrder=2;suolo.frustumCulled=false;terra.add(suolo);
let O=null,K=0,L=0;                       // origine (tessera), metri per unità, lato della tessera
const TE=new Map,daMostrare=[];
const operaio=new Worker(URL.createObjectURL(new Blob([$("#worker").textContent],{type:"text/javascript"})));
operaio.onmessage=({data:d})=>{const t=TE.get(d.k);if(!t)return;
 if(d.errore){t.riprova=performance.now()+15000;return}
 if(d.mappa){t.m=d.mappa;t.g=new Griglia(t.m.seg);t.nomi=t.m.nomi.map(n=>({n:n.n,g:new Griglia(n.s)}));strato(t.giu,t.m.urbano,urbanoM);strato(t.giu,t.m.verde,verdeM);strato(t.giu,t.m.campi,campoM);strato(t.giu,t.m.acqua,acquaM);t.flusso=flusso(t.m.seg);if(t.flusso)t.giu.add(t.flusso);mondoT=0}
 if(d.segnali){strato(t.giu,d.segnali.strisce,linM);t.per=d.segnali.pericoli;t.alberi=d.segnali.alberi;ux=1e9}
 if(d.mappa&&A.ok&&A.v<.6&&ultGps&&!film){const u=ultGps;A.ok=false;pos(...u)}};
const metti=t=>{t.giu.position.set((t.x-O[0])*L,0,(t.y-O[1])*L);t.su.position.copy(t.giu.position)};
const via_=gr=>{gr.traverse(o=>o.geometry?.dispose());gr.removeFromParent()};
const tessIn=(x,z)=>O&&TE.get(Math.floor(x/L+O[0])+"/"+Math.floor(z/L+O[1]));
const locale=(x,z)=>{const t=tessIn(x,z);return t?.g?[t,x-t.giu.position.x,z-t.giu.position.z]:null};
function trova(x,z,h,max,legale){const q=locale(x,z);if(!q)return null;const r=q[0].g.trova(q[1],q[2],h,max,legale);if(r){r.x+=q[0].giu.position.x;r.z+=q[0].giu.position.z}return r}
function nomeVia(x,z,h){const q=locale(x,z);if(!q)return"";let m=9,o="";for(const n of q[0].nomi){const r=n.g.trova(q[1],q[2],h,m);if(r&&r.d<m){m=r.d;o=n.n}}return o}
/** La strada davanti, passo per passo: a ogni incrocio si prosegue per la più dritta. */
function avanti(x,z,h,len){const o=[];for(let s=0;s<len;){const r=trova(x,z,h,s?7:5,s>0);if(!r)break;const u=o.at(-1);if(u){const d=Math.hypot(r.x-u[0],r.z-u[1]);if(d<2)break;s+=d}/* strada finita: non si avanza più */o.push([r.x,r.z,s,r]);h=r.h;x=r.x-Math.sin(h)*6;z=r.z-Math.cos(h)*6}return o}
let mondoT=0,RAG=850;
function aggiornaMondo(x,z,h){RAG=ca.y>90?1100:850;const av=ca.y>90?800:250,cx=x-Math.sin(h)*av,cz=z-Math.cos(h)*av,ora=performance.now();
 for(let a=Math.floor((cx-RAG)/L+O[0]);a<=Math.floor((cx+RAG)/L+O[0]);a++)for(let b=Math.floor((cz-RAG)/L+O[1]);b<=Math.floor((cz+RAG)/L+O[1]);b++){const k=a+"/"+b;let t=TE.get(k);
  if(!t){t={x:a,y:b,giu:new T.Group,su:new T.Group,celle:new Map,per:[],alberi:[]};metti(t);terra.add(t.giu);mondo.add(t.su);TE.set(k,t);operaio.postMessage({x:a,y:b,K})}
  else if(t.riprova&&ora>t.riprova){t.riprova=0;operaio.postMessage({x:a,y:b,K})}}
 daMostrare.length=0;
 for(const[k,t]of TE){if(Math.max(Math.abs((t.x+.5-O[0])*L-x),Math.abs((t.y+.5-O[1])*L-z))>L*2){via_(t.giu);via_(t.su);TE.delete(k);continue}
  t.m?.celle.forEach((c,i)=>{const d=Math.hypot(c.x+t.giu.position.x-cx,c.z+t.giu.position.z-cz),v=t.celle.get(i);if(d<RAG&&!v)daMostrare.push([d,t,i,c]);else if(d>RAG+250&&v){v.forEach(via_);t.celle.delete(i)}})}
 daMostrare.sort((a,b)=>b[0]-a[0])}
/** I palazzi nuovi salgono da terra, dal più vicino al più lontano. */
let crescono=[];function cresci(dt){crescono=crescono.filter(c=>{c.t+=dt/.9;const x=cl(c.t,0,1);c.s.scale.y=Math.max(.02,1-(1-x)**4);return x<1})}
function mostraCella(){const q=daMostrare.pop();if(!q)return;const[d,t,i,c]=q,g=new T.Group,s=new T.Group;strato(g,c.marcia,marciaM);strato(g,c.cordolo,cordoloM);strato(g,c.strada,stradaM);strato(g,c.linee,linM);
 if(c.piede.s){const p=new T.Mesh(geo(c.piede),contattoM);p.renderOrder=2.8;g.add(p)}
 if(c.casa.s){const e=new T.Mesh(geo(c.casa),casaM);e.castShadow=e.receiveShadow=true;s.add(e);s.scale.y=.02;crescono.push({s,t:-d/900})}t.giu.add(g);t.su.add(s);t.celle.set(i,[g,s]);ux=1e9}
/** Lontano dall'origine i decimali delle coordinate si consumano: si riparte da una tessera vicina. */
function ricentra(){const a=Math.round(A.x/L),b=Math.round(A.z/L);if(Math.max(Math.abs(a),Math.abs(b))<4)return;O=[O[0]+a,O[1]+b];A.x-=a*L;A.z-=b*L;agg.sposta(a*L,b*L);if(meta){meta.x-=a*L;meta.z-=b*L}TE.forEach(metti);ux=1e9;mondoT=0}
/* ---------- di notte, dall'alto: fari e fanali che scorrono sulle strade principali (decorazione, non traffico vero) ---------- */
const FL={t:U.t,forza:{value:0},px:{value:1},auto_:U.mia,dens:{value:0}};
const flussoM=new T.ShaderMaterial({transparent:true,depthWrite:false,blending:T.AdditiveBlending,uniforms:FL,vertexShader:`attribute vec4 ab;attribute vec4 q;uniform float t,px,dens;uniform vec3 auto_;varying vec3 c;
 void main(){float L=distance(ab.xy,ab.zw),G=38.,v=q.z,g=t*v-q.x,n=floor(g/G),s=g-n*G+q.y*G;vec2 d=(ab.zw-ab.xy)/max(L,.01);float id=n-q.y,h=fract(sin(id*12.9898+q.w*78.233)*43758.5453);
 vec4 w=modelMatrix*vec4(ab.x+d.x*s,.8,ab.y+d.y*s,1.),m=viewMatrix*w;float fr=dot(d,normalize(cameraPosition.xz-w.xz)),lon=length(m.xyz);
 float ok=step(s,L)*step(.72,h)*step(16.,distance(w.xz,auto_.xz))*exp(-dens*dens*lon*lon);c=mix(vec3(1.5,.05,.03),vec3(1.9,1.6,1.15),smoothstep(-.15,.15,fr))*ok;gl_PointSize=ok>.01?clamp(px*2.6/-m.z,1.5,14.):0.;gl_Position=ok>.01?projectionMatrix*m:vec4(2.,2.,2.,1.);}`,
 fragmentShader:`uniform float forza;varying vec3 c;void main(){float r=length(gl_PointCoord-.5)*2.;gl_FragColor=vec4(c*forza*exp(-r*r*3.5)*step(r,1.),1.);}`});
/** Ogni tratto porta i punti che gli servono: la posizione dipende solo da tempo e distanza percorsa, quindi da un tratto all'altro la luce continua. */
function flusso(seg){const ab=[],q=[];let s=0,px=NaN,pz=NaN,id=0;for(let i=0;i<seg.length;i+=7){const[x1,z1,x2,z2,l,uno]=seg.subarray(i,i+7),L=Math.hypot(x2-x1,z2-z1);if(l<(uno?4.55:6.5)){px=NaN;continue}if(x1!==px||z1!==pz){s=0;id++}px=x2;pz=z2;
  const nx=-(z2-z1)/(L||1)*l*.25,nz=(x2-x1)/(L||1)*l*.25,v=l>8?24:13;for(let k=0;k<=L/38;k++){if(uno){ab.push(x1,z1,x2,z2);q.push(s,k,v,id)}else{ab.push(x1+nx,z1+nz,x2+nx,z2+nz,x2-nx,z2-nz,x1-nx,z1-nz);q.push(s,k,v,id,-s-L,k,v,id+.5)}}s+=L}
 if(!q.length)return null;const g=new T.BufferGeometry;g.setAttribute("position",new T.BufferAttribute(new Float32Array(q.length/4*3),3));g.setAttribute("ab",new T.Float32BufferAttribute(ab,4));g.setAttribute("q",new T.Float32BufferAttribute(q,4));const p=new T.Points(g,flussoM);p.frustumCulled=false;p.renderOrder=5;p.visible=FL.forza.value>0;return p}
/* ---------- alberi e lampioni vicini ---------- */
const RAGGI={cS:{value:V(0,0,1)},cA:{value:V(0,0,1)},cL:{value:V(0,0,1)}};
/** Sul bordo del raggio l'oggetto è grande zero: gli elenchi si rifanno ogni 20 m senza che si veda. c = centro x,z e raggio. */
const sfuma=(m,k)=>{const prima=m.onBeforeCompile,ch=m.customProgramCacheKey?.()||"";m.customProgramCacheKey=()=>ch+k;m.onBeforeCompile=s=>{prima?.call(m,s);s.uniforms.cBordo=RAGGI[k];s.vertexShader=s.vertexShader.replace("#include <common>","#include <common>\nuniform vec3 cBordo;").replace("#include <project_vertex>","transformed*=1.-smoothstep(cBordo.z-50.,cBordo.z-22.,distance(instanceMatrix[3].xz,cBordo.xy));\n#include <project_vertex>")};return m};
const MAXA=900,MAXL=800;let chiome,ux=1e9,uz=1e9,tronchi,pali,teste,pozze,vicLamp=[],uA=90,uS=0,uC=1;
const foglia=(()=>{const c=document.createElement("canvas");c.width=c.height=256;const x=c.getContext("2d");for(let i=0;i<150;i++){const a=rnd(i)*6.28,r=Math.sqrt(rnd(i+500))*104,px=128+Math.cos(a)*r,py=128+Math.sin(a)*r,g=110+rnd(i+90)*130|0;x.save();x.translate(px,py);x.rotate(rnd(i+33)*6.28);x.fillStyle=`rgb(${g*.92|0},${g},${g*.8|0})`;x.beginPath();x.ellipse(0,0,15,6.5,0,0,7);x.fill();x.restore()}const t=new T.CanvasTexture(c);t.colorSpace=T.SRGBColorSpace;t.anisotropy=4;return t})();
{const q=[];for(let i=0;i<64;i++){const u=rnd(i+.3)*2-1,f=rnd(i+700)*6.28,r=1.75*Math.cbrt(.35+.65*rnd(i+40)),s=Math.sqrt(1-u*u),n=V(s*Math.cos(f),u*1.12,s*Math.sin(f)),pl=new T.PlaneGeometry(1.75,1.75);pl.rotateX(rnd(i+5)*3);pl.rotateY(rnd(i+6)*6.28);pl.translate(n.x*r,4.2+n.y*r,n.z*r);const nn=pl.attributes.normal;for(let k=0;k<4;k++)nn.setXYZ(k,n.x,n.y+.35,n.z);q.push(pl)}
 const fM=patch(new T.MeshStandardMaterial({map:foglia,alphaTest:.45,side:T.DoubleSide,roughness:.85}),{v:"varying vec3 vO;varying float vT;uniform float t;",vm:"vO=position;vT=fract(sin(dot(instanceMatrix[3].xz,vec2(12.9898,4.1414)))*43758.5453);transformed.x+=sin(t*1.3+vT*40.+position.y)*.05*smoothstep(2.4,6.,position.y);",f:"varying vec3 vO;varying float vT;",col:"diffuseColor.rgb*=mix(mix(vec3(.20,.31,.10),vec3(.42,.40,.13),vT*vT),vec3(.80,.84,.78),plastico)*(.55+.65*smoothstep(2.4,6.2,vO.y));diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.7),neve*smoothstep(3.6,5.6,vO.y));",pre:"if(occhio>0.){if((1.-smoothstep(mira.z*.35,mira.z,buco()))*(mira.z>.15?.97:.58)*(1.-smoothstep(occhio*.8,occhio*.98,length(vViewPosition)))>ret(gl_FragCoord.xy))discard;}",out:"outgoingLight*=1.;"});
 const tr=new T.CylinderGeometry(.11,.19,3.4,7).translate(0,1.7,0),tM=new T.MeshStandardMaterial({color:0x3a2f26,roughness:1});
 chiome=new T.InstancedMesh(mergeGeometries(q),sfuma(fM,"cA"),MAXA);tronchi=new T.InstancedMesh(tr,sfuma(tM,"cA"),MAXA);chiome.customDepthMaterial=sfuma(new T.MeshDepthMaterial({depthPacking:T.RGBADepthPacking,map:foglia,alphaTest:.45,side:T.DoubleSide}),"cA");tronchi.customDepthMaterial=sfuma(new T.MeshDepthMaterial({depthPacking:T.RGBADepthPacking}),"cA");chiome.castShadow=tronchi.castShadow=true}
const testaM=new T.MeshBasicMaterial({color:0xffd9a0}),pozzaM=new T.MeshBasicMaterial({transparent:true,depthWrite:false,blending:T.AdditiveBlending,polygonOffset:true,polygonOffsetFactor:-8,polygonOffsetUnits:-16,color:0xffb469,map:(()=>{const c=document.createElement("canvas");c.width=c.height=128;const x=c.getContext("2d"),g=x.createRadialGradient(64,64,0,64,64,64);g.addColorStop(0,"#fff");g.addColorStop(.35,"#777");g.addColorStop(.7,"#1c1c1c");g.addColorStop(1,"#000");x.fillStyle=g;x.fillRect(0,0,128,128);return new T.CanvasTexture(c)})()});
sfuma(testaM,"cL");sfuma(pozzaM,"cL");{const palo=mergeGeometries([new T.CylinderGeometry(.045,.075,7,8).translate(0,3.5,0),new T.CylinderGeometry(.035,.035,1.7,6).rotateZ(Math.PI/2).translate(.8,6.98,0)]),te=new T.BoxGeometry(.62,.05,.22).translate(1.6,6.93,0);
 pali=new T.InstancedMesh(palo,sfuma(new T.MeshStandardMaterial({color:0x22252a,roughness:.5,metalness:.6}),"cL"),MAXL);pali.castShadow=true;teste=new T.InstancedMesh(te,testaM,MAXL);pozze=new T.InstancedMesh(new T.PlaneGeometry(19,19).rotateX(-Math.PI/2),pozzaM,MAXL);pozze.renderOrder=3}
[chiome,tronchi,pali,teste,pozze].forEach(x=>{x.frustumCulled=false;x.count=0});mondo.add(chiome,tronchi,pali,teste);terra.add(pozze);
const pl=[0,1,2,3].map(()=>{const l=new T.PointLight(0xffc288,0,32,1.6);S.add(l);return l});
/* auto in sosta: stessa sagoma della Golf a poche facce, vetri e fanali nel colore dei vertici */
const MAXS=90,TINTE=[0xd8d9da,0x8e9297,0x3a3d42,0x9aa7b0,0x1d2f4e,0x7d1418,0xc9cbcc,0x55595e,0x3f5568,0xb9b2a2];let sosta;
/** Ogni 20 m rifà gli elenchi: alberi entro 190 m e lampioni entro 320 m. */
function vicini(x,z){const m=new T.Matrix4,q=new T.Quaternion,su=V(0,1,0),al=[],so=[],RA=ca.y>90?330:190,RL=ca.y>90?900:320;vicLamp=[];
 for(const t of TE.values()){const X=t.giu.position.x,Z=t.giu.position.z,f=a=>{for(let i=0;i<a.length;i+=2){const d=(a[i]+X-x)**2+(a[i+1]+Z-z)**2;if(d<RA*RA)al.push([d,a[i]+X,a[i+1]+Z,a[i]*3.7+a[i+1]])}};if(Math.abs(X+L/2-x)<L&&Math.abs(Z+L/2-z)<L)f(t.alberi);
  t.m?.celle.forEach(c=>{if(Math.hypot(c.x+X-x,c.z+Z-z)>RA+460)return;f(c.alberi);if(ca.y<90)for(let i=0;i<c.soste.length;i+=4){const a=c.soste[i]+X,b=c.soste[i+1]+Z,d=(a-x)**2+(b-z)**2;if(d<RA*RA)so.push([d,a,b,c.soste[i+2],c.soste[i+3]])}const l=c.lamp;for(let i=0;i<l.length;i+=4){const a=l[i]+X,b=l[i+1]+Z;const d=(a-x)**2+(b-z)**2;if(d<RL*RL)vicLamp.push({d,px:a,pz:b,ox:l[i+2],oz:l[i+3],x:a+l[i+2]*1.6,z:b+l[i+3]*1.6})}})}
 let rA=RA,rL=RL;if(al.length>MAXA){al.sort((a,b)=>a[0]-b[0]);al.length=MAXA;rA=Math.sqrt(al[MAXA-1][0])}if(vicLamp.length>MAXL){vicLamp.sort((a,b)=>a.d-b.d);vicLamp.length=MAXL;rL=Math.sqrt(vicLamp[MAXL-1].d)}let rS=RA;if(so.length>MAXS){so.sort((a,b)=>a[0]-b[0]);so.length=MAXS;rS=Math.sqrt(so[MAXS-1][0])}RAGGI.cS.value.z=rS;
 so.forEach(([,a,b,h,k],i)=>{m.compose(V(a,.04,b),q.setFromAxisAngle(su,h),V(1,.94+k*.22,.9+rnd(k*77)*.2));sosta.setMatrixAt(i,m);sosta.setColorAt(i,new T.Color(TINTE[k*997%TINTE.length|0]))});sosta.count=so.length;sosta.instanceMatrix.needsUpdate=true;sosta.instanceColor.needsUpdate=true;RAGGI.cA.value.z=rA;RAGGI.cL.value.z=rL;
 al.forEach(([,a,b,k],i)=>{const s=.85+rnd(k+3)*.65;m.compose(V(a,0,b),q.setFromAxisAngle(su,rnd(k)*6.28),V(s,s*(.9+.3*rnd(k+8)),s));chiome.setMatrixAt(i,m);tronchi.setMatrixAt(i,m)});
 vicLamp.forEach((l,i)=>{m.compose(V(l.px,0,l.pz),q.setFromAxisAngle(su,Math.atan2(-l.oz,l.ox)),V(1,1,1));pali.setMatrixAt(i,m);teste.setMatrixAt(i,m);m.makeTranslation(l.x,.07,l.z);pozze.setMatrixAt(i,m)});
 chiome.count=tronchi.count=al.length;pali.count=teste.count=pozze.count=vicLamp.length;[chiome,tronchi,pali,teste,pozze].forEach(x=>x.instanceMatrix.needsUpdate=true)}
/* ---------- Golf 7 ---------- */
const interp=K=>y=>{let i=1;while(i<K.length-1&&y>K[i][0])i++;const a=K[i-1],b=K[i],z=K[i-2]||a,c=K[i+1]||b,h=b[0]-a[0],t=cl((y-a[0])/h,0,1),m0=z==a?(b[1]-a[1])/h:(b[1]-z[1])/(b[0]-z[0]),m1=c==b?(b[1]-a[1])/h:(c[1]-a[1])/(c[0]-a[0]);return(2*t**3-3*t*t+1)*a[1]+(t**3-2*t*t+t)*h*m0+(-2*t**3+3*t*t)*b[1]+(t**3-t*t)*h*m1};
const fF=interp([[.17,1.96],[.3,2.09],[.5,2.13],[.64,2.08],[.74,1.9],[.83,1.52],[.91,1.12],[.965,.86],[1.1,.60],[1.25,.30],[1.36,.04],[1.42,-.16],[1.452,-.45],[1.47,-.8]]),
 fR=interp([[.17,1.95],[.3,2.09],[.5,2.125],[.7,2.115],[.88,2.065],[.965,2.02],[1.1,1.915],[1.25,1.785],[1.35,1.70],[1.405,1.66],[1.43,1.50],[1.452,1.2],[1.47,.9]]),
 fW=interp([[.17,.81],[.33,.875],[.52,.897],[.7,.898],[.85,.882],[.94,.858],[.985,.825],[1.1,.758],[1.25,.678],[1.36,.610],[1.415,.545],[1.45,.36],[1.47,.02]]);
const golf=new T.Group,scocca=new T.Group;golf.add(scocca);
const GU={freno:{value:0},fari:{value:1},frecS:{value:0},frecD:{value:0}};
const vern=new T.MeshPhysicalMaterial({color:0xb5a78e,metalness:.62,roughness:.34,clearcoat:1,clearcoatRoughness:.04,envMapIntensity:1.25});
{const ny=96,nt=150,p=[],ix=[];for(let j=0;j<=ny;j++){const y=.17+(1.47-.17)*(1-(1-j/ny)**1.15),f=fF(y),r=fR(y),w=fW(y),c=(f-r)/2,a=(f+r)/2;for(let i=0;i<nt;i++){const th=i/nt*Math.PI*2,C=Math.cos(th),Z=Math.sin(th),av=Z>0,n=av?mix(3.1,5,cl((y-.9)/.25,0,1)):mix(5.2,5.6,cl((y-.9)/.3,0,1));const sg=Math.sign;let X=w*sg(C)*Math.abs(C)**(2/n),s=c+a*sg(Z)*Math.abs(Z)**(2/n);
  const fianco=Math.exp(-(((y-.735)/.022)**2))*.010-Math.exp(-(((y-.60)/.10)**2))*.012;if(Math.abs(C)>.2)X+=sg(C)*fianco;p.push(X,y,-s)}}
 for(let j=0;j<ny;j++)for(let i=0;i<nt;i++){const a=j*nt+i,b=j*nt+(i+1)%nt;ix.push(a,b,a+nt,b,b+nt,a+nt)}
 const g=new T.BufferGeometry;g.setAttribute("position",new T.Float32BufferAttribute(p,3));g.setIndex(ix);g.computeVertexNormals();
 const gl=new T.Mesh(g,vern);gl.castShadow=true;scocca.add(gl);vern.side=T.DoubleSide;
 vern.customProgramCacheKey=()=>"golf";vern.onBeforeCompile=s=>{Object.assign(s.uniforms,GU);s.vertexShader=s.vertexShader.replace("#include <common>","#include <common>\nvarying vec3 vO,vN0;").replace("#include <begin_vertex>","#include <begin_vertex>\nvO=position;vN0=normal;");
 s.fragmentShader=s.fragmentShader.replace("#include <common>",`#include <common>
 varying vec3 vO,vN0;uniform float freno,fari,frecS,frecD;float aa;
 float rb(vec2 p,vec2 b,float r){vec2 d=abs(p)-b+r;return length(max(d,0.))+min(max(d.x,d.y),0.)-r;}float S_(float d){return 1.-smoothstep(-aa,aa,d);}float ln(float d,float w){return 1.-smoothstep(w,w+aa*1.5,abs(d));}
 float seg(vec2 p,vec2 a,vec2 b){vec2 q=p-a,c=b-a;return length(q-c*clamp(dot(q,c)/dot(c,c),0.,1.));}`)
 .replace("#include <map_fragment>",`float x=vO.x,ax=abs(vO.x),y=vO.y,sv=-vO.z;aa=max(length(fwidth(vO)),.0008)*.7;vec3 n0=normalize(vN0);
 if(ax>.58&&(length(vec2(sv-1.315,y-.325))<.372||length(vec2(sv+1.315,y-.325))<.372))discard;
 float lat=smoothstep(.55,.7,abs(n0.x)),die=step(.35,n0.z)*step(sv,-1.2),dav=step(.2,-n0.z)*step(-.5,sv);
 float vetro=0.,nero=0.,riga=0.,cromo=0.,fan=0.,bianco=0.;vec3 em=vec3(0.);
 {float fl=.86-(y-.965)*1.86,bl=-1.30+(y-.985)*.62;float v=S_(max(max(sv-fl+.15,bl-sv),max(.992-y,y-1.352)));vetro=max(vetro,v*lat);nero=max(nero,ln(sv+.16,.035)*v*lat);cromo=max(cromo,S_(max(abs(y-.984)-.007,max(sv-.72,-1.30-sv)))*lat);}
 {float v=S_(rb(vec2(x,y-1.168),vec2(.665-(y-1.0)*.42,.165),.06));vetro=max(vetro,v*die);nero=max(nero,S_(rb(vec2(x,y-1.005),vec2(.33,.006),.005))*die*1.);nero=max(nero,S_(rb(vec2(x,y-1.372),vec2(.50,.028),.02))*die);}
 {float v=S_(max(max(ax-fW_(y)+.075,.985-y),y-1.395));vetro=max(vetro,v*dav*step(.3,n0.y)*step(sv,.84));}
 riga=max(riga,ln(sv-.80,.0035)*step(.27,y)*step(y,.97)*lat);riga=max(riga,ln(sv+.17,.0035)*step(.27,y)*step(y,.98)*lat);riga=max(riga,ln(sv+1.02-(y-.5)*.12,.0035)*step(.62,y)*step(y,.98)*lat);riga=max(riga,ln(y-.27,.0035)*lat*step(abs(sv),.85));
 nero=max(nero,S_(y-.265));
 float ml=min(rb(vec2(sv-.02,y-.80),vec2(.10,.014),.012),rb(vec2(sv+.86,y-.80),vec2(.10,.014),.012));riga=max(riga,(S_(ml-.008)-S_(ml))*lat*.8);
 if(sv<-1.55){vec2 q=vec2(ax,y);
  riga=max(riga,ln(max(ax-.665,.585-y),.004)*step(y,1.0)*step(.58,y)*step(ax,.70));
  float L=max(max(y-(.905-.02*ax),(.742+.05*smoothstep(.62,.40,ax))-y),max(.415+(.90-y)*.18-ax,-1.60-.26+.0-sv+ (0.)));L=max(max(y-.903,.745-y),.40+(.903-y)*.22-ax);L=max(L,sv+1.74);fan=S_(L)*step(.4,ax);
  float sp=ln(ax-.655,.004)*fan;
  vec2 a1=vec2(.47,.868),b1=vec2(.625,.868),c1=vec2(.625,.800);float e1=min(seg(q,a1,b1),seg(q,b1,c1));vec2 a2=vec2(.70,.868),b2=vec2(.835,.868),c2=vec2(.70,.785);float e2=min(seg(q,a2,b2),seg(q,a2,c2));float e=min(e1,e2);
  float led=(1.-smoothstep(.009,.013+aa,e))*fan,alo=exp(-e*26.)*fan;vec3 rosso=vec3(1.,.015,.02);em+=rosso*(led*(1.6*fari+5.*freno)+alo*(.22*fari+.9*freno));riga=max(riga,sp);
  float fr=S_(rb(q-vec2(.775,.768),vec2(.06,.011),.01))*fan;em+=vec3(1.,.42,.02)*fr*(x<0.?frecS:frecD)*7.;bianco=max(bianco,fr*.35);
  float st=S_(rb(vec2(x,y-1.376),vec2(.17,.007),.005));em+=rosso*st*freno*6.*die;
  float bd=length(vec2(x,y-.828));float r1=ln(bd-.052,.0045),vw=min(min(seg(vec2(ax,y-.828),vec2(.012,.004),vec2(.030,.042)),seg(vec2(ax,y-.828),vec2(.012,-.004),vec2(0.,.006))),min(seg(vec2(ax,y-.828),vec2(.043,.022),vec2(.020,-.044)),seg(vec2(ax,y-.828),vec2(.020,-.044),vec2(.0,-.004))));
  cromo=max(cromo,max(r1,(1.-smoothstep(.0035,.005+aa,vw))*step(bd,.052)));nero=max(nero,S_(bd-.052)*.9*(1.-cromo));
  float tg=rb(vec2(x,y-.475),vec2(.26,.056),.008);nero=max(nero,S_(rb(vec2(x,y-.475),vec2(.33,.085),.03))*.0);bianco=max(bianco,S_(tg));riga=max(riga,(S_(tg-.008)-S_(tg)));em+=vec3(1.,.95,.85)*S_(tg)*.16*fari;
  float rf=S_(rb(vec2(ax-.67,y-.335),vec2(.095,.014),.01));fan=max(fan,rf);em+=rosso*rf*.05;nero=max(nero,S_(max(y-.30,-.1)));
 }
 if(sv>1.55){float H=max(max(y-.735+.10*(.86-ax),.615-y),.46-ax);float fh=S_(H);nero=max(nero,fh*.8);em+=vec3(1.,.97,.9)*fari*fh*(exp(-length(vec2(ax-.60,y-.665))*45.)*9.+exp(-length(vec2(ax-.74,y-.66))*45.)*6.);nero=max(nero,S_(rb(vec2(x,y-.665),vec2(.46,.042),.01)));nero=max(nero,S_(rb(vec2(x,y-.36),vec2(.62,.08),.03)));}
 vec3 pc=diffuseColor.rgb;pc=mix(pc,vec3(.012),max(nero,0.));pc=mix(pc,vec3(.008,.010,.012),vetro*(1.-nero*.0));pc=mix(pc,vec3(.20,.006,.010),fan);pc=mix(pc,vec3(.85),cromo);pc=mix(pc,vec3(.82),bianco);pc*=1.-.86*riga;diffuseColor.rgb=pc;`)
 .replace("#include <metalnessmap_fragment>","#include <metalnessmap_fragment>\nmetalnessFactor=mix(mix(mix(metalnessFactor,0.,max(max(nero,fan),bianco)),.35,vetro),1.,cromo);roughnessFactor=mix(mix(mix(roughnessFactor,.42,nero),.04,max(vetro,fan*.8)),.12,cromo);")
 .replace("#include <emissivemap_fragment>","#include <emissivemap_fragment>\ntotalEmissiveRadiance+=em;").replace("#include <opaque_fragment>","outgoingLight=mix(min(outgoingLight,vec3(1.35)),outgoingLight,step(.5,max(em.r,em.g)));\n#include <opaque_fragment>").replace("float aa;",`float aa;float fW_(float y){return y<1.1?mix(.825,.758,(y-.985)/.115):y<1.25?mix(.758,.678,(y-1.1)/.15):mix(.678,.56,(y-1.25)/.15);}`)}
 const nM=new T.MeshStandardMaterial({color:0x08090a,roughness:.6}),sp=new T.Mesh(new T.BoxGeometry(1.36,.5,3.1).translate(0,.46,0),nM);scocca.add(sp);
 const bo=new T.Mesh(new T.BoxGeometry(1.3,.1,3.6).translate(0,.3,0),nM);scocca.add(bo);
 for(const k of[-1,1]){const m=new T.Mesh(new T.SphereGeometry(1,24,16).scale(.115,.075,.075),new T.MeshPhysicalMaterial({color:0xb5a78e,metalness:.62,roughness:.34,clearcoat:1}));m.position.set(k*.915,1.02,-.56);m.castShadow=true;const g=new T.Mesh(new T.CircleGeometry(1,24).scale(.095,.06,1),new T.MeshStandardMaterial({color:0x223,metalness:1,roughness:.05}));g.position.set(k*.915,1.02,-.484);scocca.add(m,g)}
 const pi=new T.Mesh(new T.ConeGeometry(.05,.11,12).scale(.45,1,1.5).rotateX(.5),vern.clone());pi.material=new T.MeshPhysicalMaterial({color:0xb5a78e,metalness:.6,roughness:.35});pi.position.set(0,1.5,1.28);scocca.add(pi)}
{const ny=13,nt=32,p=[],c=[],ix=[];for(let j=0;j<=ny;j++){const y=.17+1.3*(j/ny),f=fF(y),q=fR(y),w=fW(y),m=(f-q)/2,a=(f+q)/2;for(let i=0;i<nt;i++){const th=i/nt*Math.PI*2,C=Math.cos(th),Z=Math.sin(th),n=Z>0?mix(3.1,5,cl((y-.9)/.25,0,1)):5.3,X=w*Math.sign(C)*Math.abs(C)**(2/n),z=-(m+a*Math.sign(Z)*Math.abs(Z)**(2/n));p.push(X,y,z);
   const vetro=y>.98&&y<1.37,giu_=y<.25,lato_=Math.abs(C)>.55;const g=vetro?.02:giu_?.03:lato_&&y<.6&&(Math.abs(z-1.315)<.33||Math.abs(z+1.315)<.33)?.025:1;c.push(...(y>.7&&y<.92&&z>1.9&&Math.abs(X)>.5?[.45,.02,.02]:y>.55&&y<.75&&z<-1.75&&Math.abs(X)>.5?[.9,.9,.88]:[g,g,g]))}}
 for(let j=0;j<ny;j++)for(let i=0;i<nt;i++){const a=j*nt+i,b=j*nt+(i+1)%nt;ix.push(a,b,a+nt,b,b+nt,a+nt)}const g=new T.BufferGeometry;g.setAttribute("position",new T.Float32BufferAttribute(p,3));g.setAttribute("color",new T.Float32BufferAttribute(c,3));g.setIndex(ix);g.computeVertexNormals();const n=g.toNonIndexed();n.computeVertexNormals();g.computeVertexNormals();
 const w=new T.CylinderGeometry(.315,.315,.2,14).rotateZ(Math.PI/2),pz=[g.toNonIndexed()];for(const[x,z]of[[-.79,-1.315],[.79,-1.315],[-.79,1.315],[.79,1.315]]){const k=w.clone().translate(x,.315,z).toNonIndexed();k.deleteAttribute("uv");k.setAttribute("color",new T.Float32BufferAttribute(new Float32Array(k.attributes.position.count*3).fill(.03),3));pz.push(k)}
 sosta=new T.InstancedMesh(mergeGeometries(pz),sfuma(new T.MeshStandardMaterial({vertexColors:true,metalness:.45,roughness:.32,side:T.DoubleSide,envMapIntensity:1.2}),"cS"),MAXS);sosta.castShadow=sosta.receiveShadow=true;sosta.frustumCulled=false;sosta.count=0;sosta.setColorAt(0,new T.Color(1,1,1));mondo.add(sosta)}
const ruote=[];{const tp=[[.205,-.1],[.30,-.112],[.318,-.095],[.322,0],[.318,.095],[.30,.112],[.205,.1]].map(([r,x])=>new T.Vector2(r,x)),go=new T.LatheGeometry(tp,48).rotateZ(Math.PI/2),gM=new T.MeshStandardMaterial({color:0x0c0c0d,roughness:.85}),cM=new T.MeshStandardMaterial({color:0xb9bcc0,metalness:.95,roughness:.22}),sM2=new T.MeshStandardMaterial({color:0x050505,roughness:.7});
 const ra=[new T.TorusGeometry(.212,.012,10,48).rotateY(Math.PI/2).translate(.1,0,0),new T.CylinderGeometry(.035,.04,.03,20).rotateZ(Math.PI/2).translate(.092,0,0)];for(let i=0;i<5;i++)for(const d of[-.16,.16])ra.push(new T.BoxGeometry(.022,.205,.026).translate(.088,.108,0).rotateX(i/5*6.2832+d));
 for(const[x,z]of[[-1,-1],[1,-1],[-1,1],[1,1]]){const s=new T.Group,g=new T.Group;const a=new T.Mesh(go,gM),b=new T.Mesh(mergeGeometries(ra.map(q=>q.index?q.toNonIndexed():q)),cM),c=new T.Mesh(new T.CylinderGeometry(.21,.21,.14,32).rotateZ(Math.PI/2),sM2);a.castShadow=true;if(x<0)b.rotation.y=Math.PI;g.add(a,b,c);s.add(g);s.position.set(x*.775,.322,z*1.315);s.ant=z<0;golf.add(s);ruote.push({s,g})}}
const ombra=new T.Mesh(new T.PlaneGeometry(2.7,5.3).rotateX(-Math.PI/2),new T.MeshBasicMaterial({transparent:true,depthWrite:false,polygonOffset:true,polygonOffsetFactor:-9,polygonOffsetUnits:-20,map:(()=>{const c=document.createElement("canvas");c.width=128;c.height=256;const x=c.getContext("2d");x.filter="blur(13px)";x.fillStyle="rgba(0,0,0,.93)";x.fillRect(24,28,80,200);return new T.CanvasTexture(c)})()}));ombra.position.y=.08;
const autoG=new T.Group;autoG.add(golf);mondo.add(autoG);const ombG=new T.Group;ombG.add(ombra);ombra.renderOrder=4;terra.add(ombG);
const faro=new T.SpotLight(0xfff4e2,0,95,.46,.85,1.25);faro.castShadow=false;S.add(faro,faro.target);const rossa=new T.PointLight(0xff1a10,0,9,1.6);S.add(rossa);
/* ---------- alone sotto l'auto nelle viste alte ---------- */
const alone=new T.Mesh(new T.PlaneGeometry(9.5,9.5).rotateX(-Math.PI/2),new T.MeshBasicMaterial({transparent:true,depthWrite:false,blending:T.AdditiveBlending,fog:false,color:new T.Color(.5,1.1,2.2),polygonOffset:true,polygonOffsetFactor:-12,polygonOffsetUnits:-30,map:(()=>{const c=document.createElement("canvas");c.width=c.height=256;const x=c.getContext("2d"),g=x.createRadialGradient(128,128,0,128,128,128);for(const[p,v]of[[0,.3],[.45,.16],[.72,.12],[.78,.8],[.83,.12],[1,0]])g.addColorStop(p,`rgb(${v*255},${v*255},${v*255})`);x.fillStyle=g;x.fillRect(0,0,256,256);return new T.CanvasTexture(c)})()}));alone.position.y=.1;alone.renderOrder=3.8;ombG.add(alone);
/* ---------- atmosfere e meteo ---------- */
const AT={notte:{a:0x050a18,b:0x101a30,o:0x2a2a38,sc:0x31415e,sole:[-.4,.5,.6],nubi:.35,st:1,si:.35,sC:0x9db4e8,em:[0x4a5f92,0x241d18,1.75],env:.95,neb:[0x161a26,.0030],notte:1,bag:.6,esp:1.28,bloom:[.42,.5,.9],lam:1,pl:0,gr:0x14181f,gra:[1,1.12,1]},
 tramonto:{a:0x2c4a78,b:0xc98a6a,o:0xffb073,sc:0xffa050,sole:[-.62,.16,-.5],nubi:.8,st:0,si:2.5,sC:0xffa56a,em:[0x9aa6d0,0x5a4636,.75],env:.8,neb:[0xb07a5e,.0021],notte:.75,bag:.55,esp:.92,bloom:[.20,.5,1.0],lam:.55,pl:0,gra:[1,1.08,1.2],gr:0x6b6670},
 alba:{a:0x3b5f92,b:0xd9a3a0,o:0xffd0a8,sc:0xffbe90,sole:[.62,.15,-.5],nubi:.6,st:0,si:2.3,sC:0xffc09a,em:[0xa9b8dc,0x5e4e44,.85],env:.85,neb:[0xc9a39a,.0026],notte:.6,bag:.5,esp:.88,bloom:[.18,.5,1.0],lam:.4,pl:0,gra:[.9,1.1,1],gr:0x7b7c88},
 giorno:{a:0x2b66ad,b:0x8fbbe2,o:0xd3e3ef,sc:0xfff2d6,sole:[.45,.72,.35],nubi:.45,st:0,si:3.1,sC:0xfff1dc,em:[0xbdd3ee,0x6d665b,.85],env:.8,neb:[0xc6d6e3,.0015],notte:0,bag:.2,esp:1.04,bloom:[.10,.5,1.1],lam:0,pl:0,om:.42,gra:[.9,1.12,.35],gr:0x8f989f},
 plastico:{a:0x8fa6bf,b:0xdde3e8,o:0xf1efe9,sc:0xfff1d8,sole:[.45,.72,.35],nubi:.25,st:0,si:2.7,sC:0xfff0da,em:[0xdfe8f2,0xb3aca0,.9],env:.75,neb:[0xeceae5,.0034],notte:0,bag:.35,esp:.82,bloom:[.10,.5,.97],lam:0,pl:1,om:.10,gra:[.8,1,.5],gr:0xcfd1d2}};
const ME={sereno:{n:.1},nuvoloso:{n:.8},pioggia:{n:1,p:.75},neve:{n:1,s:.8},nebbia:{n:.9,f:1}};
let at,comp,bloom,rt,envRT,scelta=localStorage.atm||"auto",sceltaM=localStorage.meteo||"vero",vero={n:.35},lampo=0;
let nebbiaB=.003,scala=1;const M={n:0,p:0,s:0,f:0,t:0};             // nuvole, pioggia, neve, nebbia (0…1), temporale
const premi=(d,v)=>document.querySelectorAll(`[data-${d}]`).forEach(b=>b.setAttribute("aria-pressed",b.dataset[d]==v));
function luce(){const[la,lo]=A.lat?[A.lat,A.lon]:[41.9,12.5],s=sole_(oraFinta||Date.now(),la,lo),n=scelta=="auto"?momento(s.alt,s.az):scelta;at={...AT[n]};Object.assign(M,{n:0,p:0,s:0,f:0,t:0},sceltaM=="vero"?vero:ME[sceltaM]);
 const g=Math.max(0,(M.n-.35)/.65)*.9,grigio=new T.Color(at.gr),c=(x,q=g)=>new T.Color(x).lerp(grigio,q);
 U.notte.value=Math.max(at.notte,at.pl?0:M.f*.5,at.pl?0:g*.28);U.bagnato.value=Math.max(at.bag,M.p?1:0);U.plastico.value=at.pl;U.pioggia.value=M.p;U.neve.value=M.s;
 CU.a.value.copy(c(at.a));CU.b.value.copy(c(at.b));CU.o.value.copy(c(at.o));CU.sc.value.set(at.sc).multiplyScalar(1-g);CU.nubi.value=mix(at.nubi,1,M.n)*Math.min(1,M.n*2.5+.1);CU.stelle.value=at.st*(1-g);
 // in automatico la luce arriva da dove sta davvero il sole (mai sotto 9°: le ombre coprirebbero tutto)
 if(scelta=="auto"&&n!="notte"){const a=Math.max(s.alt,9*RAD);CU.sole.value.set(Math.sin(s.az)*Math.cos(a),Math.sin(a),-Math.cos(s.az)*Math.cos(a))}else CU.sole.value.set(...at.sole).normalize();
 envRT?.dispose();envRT=pm.fromScene(cs,0,.1,100);S.environment=envRT.texture;S.environmentIntensity=at.env;sole.color.set(at.sC);sole.intensity=at.si*(1-g*.93);emi.color.copy(c(at.em[0]));emi.groundColor.set(at.em[1]);emi.intensity=at.em[2]*(1+g*(at.notte==1?.9:.5));
 nebbiaB=at.neb[1]+M.p*.0022+M.s*.004+M.f*.013;S.fog=new T.FogExp2(c(at.neb[0],Math.max(g,M.f*.9)),nebbiaB);if(at.lam)S.fog.color.add(new T.Color(.055,.036,.022).multiplyScalar(at.lam*M.f));U.nebbia.value=M.f;U.lamp.value=at.lam;U.ombre.value=(at.om||0)*(1-g);U.soleC.value.copy(c(at.sc)).multiplyScalar(at.notte==1?.12:.8*(1-g)+.2);U.lontC.value.copy(c(at.b)).lerp(S.fog.color,.25+.75*Math.max(g,M.f));contattoM.uniforms.f.value=at.pl?.28:.55;
 COL.value.set(at.gra[0],at.gra[1],at.gra[2]).lerp(new T.Vector3(1,1,.4),g*.6);
 R.toneMappingExposure=at.esp;pozzaM.opacity=.2*at.lam;testaM.color.set(0xffd9a0).multiplyScalar(at.lam?3.2*at.lam:.6);GU.fari.value=at.notte||g>.5||M.f?1:.25;if(bloom)[bloom.strength,bloom.radius,bloom.threshold]=at.bloom;
 gocce.visible=M.p>0;fiocchi.visible=M.s>0;gocce.geometry.setDrawRange(0,Math.round(GOCCE*(.25+.75*M.p))*2);document.body.dataset.at=at.pl?"giorno":n=="giorno"?"pieno":n;premi("a",scelta);premi("m",sceltaM)}
/** Meteo del posto da Open-Meteo, ogni 10 minuti o 10 km. Posizione arrotondata a circa 10 km. */
let meteoT=-1e9,meteoP="";async function meteo(){if(A.lat==null)return;const p=A.lat.toFixed(1)+"&longitude="+A.lon.toFixed(1),ora=performance.now();if(p==meteoP?ora-meteoT<6e5:ora-meteoT<6e4)return;meteoT=ora;meteoP=p;
 try{const c=(await(await fetch(`https://api.open-meteo.com/v1/forecast?latitude=${p}&current=weather_code,cloud_cover,precipitation,visibility,temperature_2m`)).json()).current;vero=daCodice(c);if(D.est==null)D.temp=c.temperature_2m;luce()}catch{meteoT=ora-54e4}}
const CA={vicino:{d:9.6,y:3.3,g:12,gy:-.75,f:44,o:0},panorama:{d:245,y:195,g:42,gy:0,f:48,o:1}};/* addosso alla svolta */const CS={vicino:{d:15,y:8.2,g:17,gy:0,f:48},panorama:{d:140,y:128,g:34,gy:0,f:48}};let ca=CA[localStorage.cam]||CA.panorama,cv={...ca};
function camera(n){if(!CA[n])n=n=="lontano"?"vicino":"panorama";ca=CA[n];localStorage.cam=n;mondoT=0;ux=1e9;premi("c",n)}
function atm(n){scelta=n;localStorage.atm=n;luce()}function tempo(n){sceltaM=n;localStorage.meteo=n;luce()}
let dpr=+(new URLSearchParams(location.search).get("dpr"))||2;
// tocco finale da sala colore: contrasto, ombre fredde e luci calde, angoli più scuri, grana contro le fasce nei cieli
const COL={value:new T.Vector3(1,1,1)};
function finale(){const o=new OutputPass;Object.assign(o.uniforms,{gra:COL});o.material.fragmentShader=o.material.fragmentShader.replace("varying vec2 vUv;","varying vec2 vUv;uniform vec3 gra;").replace(/\}\s*$/,`
 vec3 x=clamp(gl_FragColor.rgb,0.,1.);float l=dot(x,vec3(.2126,.7152,.0722));x=mix(vec3(l),x,gra.y);x=mix(x,x*x*(3.-2.*x),.38*gra.x);
 x+=(vec3(-.020,.002,.034)*(1.-smoothstep(0.,.5,l))+vec3(.030,.010,-.026)*smoothstep(.45,1.,l))*gra.z*smoothstep(0.,.12,l);
 vec2 k=vUv-.5;x*=1.-.18*smoothstep(.20,.60,dot(k,k));x+=(fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453)-.5)*.005;gl_FragColor.rgb=x;}`);return o}
function misura(){const w=innerWidth,h=innerHeight,d=Math.min(devicePixelRatio,dpr);R.setPixelRatio(d);R.setSize(w,h,false);cam.aspect=w/h;cam.updateProjectionMatrix();U.res.value.set(w*d,h*d);rt?.dispose();rt=new T.WebGLRenderTarget(w*d*.5|0,h*d*.5|0,{type:T.HalfFloatType});U.refl.value=rt.texture;
 comp?.passes.forEach(p=>p.dispose?.());comp?.dispose();const base=new T.WebGLRenderTarget(w*d,h*d,{type:T.HalfFloatType,samples:4,stencilBuffer:true});comp=new EffectComposer(R,base);comp.setPixelRatio(1);comp.setSize(w*d,h*d);comp.addPass(new RenderPass(S,cam));bloom=new UnrealBloomPass(new T.Vector2(w*d/2,h*d/2),.5,.5,.8);{const h=bloom.materialHighPassFilter;h.fragmentShader=h.fragmentShader.replace(/(vec4 texel = texture2D\([^;]*;)/,"$1texel=dot(texel.rgb,vec3(1.))<1e4?min(texel,vec4(8.)):vec4(0.);");h.needsUpdate=true}comp.addPass(bloom);comp.addPass(finale());FL.px.value=h*d;if(at)[bloom.strength,bloom.radius,bloom.threshold]=at.bloom}
/* ---------- pioggia e neve: scie in una scatola che segue la telecamera ---------- */
const GOCCE=2600,PU={t:U.t,vel:{value:V(0,0,0)},occ:{value:V(0,0,0)},col:{value:new T.Color(0xbfd0e6)}};
const scatola=`uniform float t;uniform vec3 vel,occ;attribute vec3 s;const vec3 B=vec3(46.,22.,46.);`;
const gocce=(()=>{const s=new Float32Array(GOCCE*6),e=new Float32Array(GOCCE*2);for(let i=0;i<GOCCE;i++){for(let k=0;k<3;k++)s[i*6+k]=s[i*6+3+k]=rnd(i*3+k+.7);e[i*2+1]=1}
 const g=new T.BufferGeometry;g.setAttribute("position",new T.BufferAttribute(s.slice(),3));g.setAttribute("s",new T.BufferAttribute(s,3));g.setAttribute("e",new T.BufferAttribute(e,1));
 return new T.LineSegments(g,new T.ShaderMaterial({transparent:true,depthWrite:false,uniforms:PU,vertexShader:scatola+`attribute float e;varying float a;void main(){vec3 c=vec3(.6,-11.-4.*s.x,.3);vec3 p=mod(s*B+c*t-occ,B)-B*.5+occ;p+=(c-vel)*.03*e;a=(1.-e)*.34+.05;gl_Position=projectionMatrix*viewMatrix*vec4(p,1.);}`,fragmentShader:`uniform vec3 col;varying float a;void main(){gl_FragColor=vec4(col,a);}`}))})();
const fiocchi=(()=>{const n=3200,s=new Float32Array(n*3).map((_,i)=>rnd(i+.2)),g=new T.BufferGeometry;g.setAttribute("position",new T.BufferAttribute(s,3));g.setAttribute("s",new T.BufferAttribute(s,3));
 return new T.Points(g,new T.ShaderMaterial({transparent:true,depthWrite:false,uniforms:PU,vertexShader:scatola+`void main(){vec3 c=vec3(.5,-1.6-s.x,.2);vec3 p=mod(s*B+c*t+vec3(sin(t+s.y*40.),0.,cos(t*.8+s.x*40.))*.6-occ,B)-B*.5+occ;vec4 q=viewMatrix*vec4(p,1.);gl_PointSize=min(14.,62./-q.z);gl_Position=projectionMatrix*q;}`,fragmentShader:`void main(){float d=length(gl_PointCoord-.5);gl_FragColor=vec4(vec3(.95),smoothstep(.5,.15,d)*.8);}`}))})();
gocce.frustumCulled=fiocchi.frustumCulled=false;gocce.renderOrder=fiocchi.renderOrder=6;S.add(gocce,fiocchi);
/* ---------- auto: velocità da OBD o GPS, direzione dal giroscopio, posizione dal GPS agganciata alla strada ---------- */
const A={x:0,z:0,h:0,v:0,acc:0,yaw:0,ok:false,lat:null,lon:null},D={};
let vT=0,vObd=-1e9,corr=[0,0],hGps=null,gx=null,gy=0,sT=-1e9,accS=0,bias=0,accD=0,oraFinta=0,film=null;
function pos(lat,lon,v,dir,prec,eta=0){A.lat=lat;A.lon=lon;const q=tess(lat,lon);if(!O){O=q.map(Math.floor);L=lato(lat);K=L/E}   // shortcut: scala fissa alla latitudine di partenza, oltre 300 km verso nord o sud sbaglia del 5%
 const x=(q[0]-O[0])*L,z=(q[1]-O[1])*L;hGps=dir==null?null:-dir*RAD;if(performance.now()-vObd>3000)vT=v;
 const h=hGps??A.h,ora=performance.now(),dt=film?1:(ora-gpsT)/1000,fermo_=A.ok&&v<.6&&A.v<.6;gpsT=ora;if(prec>(A.ok?40:120)||fermo_&&Math.hypot(x-A.x,z-A.z)<45)return;
 const r=agg.punto(x,z,hGps,v,prec,dt),av=v*eta;meta=r?{...r,x:r.x-Math.sin(r.h)*av,z:r.z-Math.cos(r.h)*av}:null;
 const ax=meta?meta.x:x-Math.sin(h)*av,az=meta?meta.z:z-Math.cos(h)*av,dx=ax-A.x,dz=az-A.z,d=Math.hypot(dx,dz),s=Math.sin(A.h),c=Math.cos(A.h);fuori=!r;
 if(!A.ok||d>90){A.x=ax;A.z=az;if(hGps!=null)A.h=hGps;sposta();chS=null;A.ok=true;document.body.classList.add("pronto");mondoT=0;luce();meteo();return}
 if(!r){corr=[dx,dz];stona=0;return}
 // stessa strada: si corregge solo avanti e indietro; altra strada per due punti di fila: ci si sposta con una dissolvenza, mai attraverso le case
 const la=dx*c-dz*s,dh=Math.abs(ang(r.h-A.h));if(Math.abs(la)<r.w/2+2.5&&dh<.8){corr=[dx,dz];stona=0}else if(++stona>=2&&!saltoT){if(ca.y>90)sposta();else{$("#c").style.opacity=0;saltoT=.18}}}
/** Porta l'auto nella sua corsia sul punto di strada trovato. */
function sposta(){stona=0;saltoT=0;corr=[0,0];stradaT=0;if(!meta)return;const q=trova(meta.x,meta.z,meta.h,9)||{...meta,c:2},o=corsia(q);A.h=q.h;A.x=q.x+Math.cos(q.h)*o;A.z=q.z-Math.sin(q.h)*o;if(ca.y<90)chS=null}
let agg=new Aggancio((x,z,max)=>{const q=locale(x,z);if(!q)return[];const X=q[0].giu.position.x,Z=q[0].giu.position.z,k=q[0].x+"/"+q[0].y+"/";return viciniA(q[0].g,q[1],q[2],max).map(b=>({...b,k:k+b.i+":",x:b.x+X,z:b.z+Z,ax:b.ax+X,az:b.az+Z,bx:b.bx+X,bz:b.bz+Z}))}),meta=null,fuori=false,stona=0,saltoT=0,gpsT=0;
/** yaw = rotazione attorno alla verticale (rad/s, + a sinistra); acc = spinta in avanti (m/s²), null se il telefono non è sul supporto. */
function sensi(yaw,acc){gx=yaw;sT=performance.now();accS=acc}
let ultGps=null;const posGps=(...a)=>{ultGps=a;if(!film)pos(...a)},sensiGps=(...a)=>{if(!film)sensi(...a)};
function dati(o){if(o.v!=null&&film)fine();if(o.v!=null){vT=o.v/3.6;vObd=performance.now()}if("metri"in o&&o.metri!==D.metri)resta=o.metri;Object.assign(D,o);hudDati()}
let chS=null,tt=0,giro=0,ster=0,becc=0,roll=0,freno=0,strada=null,stradaT=0,via="",davanti=[],senzaStrada=0;
function muovi(dt){const v0=A.v;A.v+=cl((vT-A.v)*(1-Math.exp(-dt*2.2)),-9*dt,5*dt);if(vT<.3&&A.v<.4)A.v=0;accD=mix(accD,(A.v-v0)/dt,1-Math.exp(-dt*4));
 const vivi=performance.now()-sT<600;if(vivi&&accS!=null&&A.v>1){bias=mix(bias,accS-accD,1-Math.exp(-dt/8));A.acc=mix(A.acc,cl(accS-bias,-9,6),1-Math.exp(-dt*6))}else A.acc=mix(A.acc,accD,1-Math.exp(-dt*6));
 const gir=vivi&&A.v>.5?gx:0,hPrima=A.h;A.h+=gir*dt;A.x-=Math.sin(A.h)*A.v*dt;A.z-=Math.cos(A.h)*A.v*dt;
 // se la direzione del GPS non torna (incrocio preso male) comanda lei, e si riaggancia la strada che va da quella parte
 if(hGps!=null)hGps+=gir*dt;const eG=hGps!=null&&A.v>2.5?ang(hGps-A.h):0,perso=Math.abs(eG)>.45;
 stradaT-=dt;if(stradaT<0){stradaT=.1;const hr=perso?hGps:A.h;strada=trova(A.x,A.z,hr,14);senzaStrada=strada?0:senzaStrada+.1}
 const f=1-Math.exp(-dt*1.1),s=Math.sin(A.h),c=Math.cos(A.h);let av=-(corr[0]*s+corr[1]*c),la=corr[0]*c-corr[1]*s;if(strada&&!perso&&!fuori)la=0;av=Math.max(av*f,-A.v*dt*.6);la=cl(la*f,-A.v*dt*.5,A.v*dt*.5);A.x+=-s*av+c*la;A.z+=-c*av-s*la;corr=[corr[0]*(1-f),corr[1]*(1-f)];
 if(strada&&A.v>.3){const o=corsia(strada),hs=strada.h,cs_=Math.cos(hs),ss=Math.sin(hs),e=(A.x-strada.x)*cs_-(A.z-strada.z)*ss,m=cl((o-e)*(1-Math.exp(-dt*1.1)),-.22*A.v*dt,.22*A.v*dt);A.x+=cs_*m;A.z-=ss*m;
  if(perso)A.h+=eG*(1-Math.exp(-dt*3));else A.h+=ang(hs-A.h)*(1-Math.exp(-dt*(vivi&&Math.abs(gx)>.08?.5:2.4)*Math.min(1,A.v/4)))}
 else A.h+=eG*(1-Math.exp(-dt*(vivi?1:2.5)));
 if(!fuori){const q=trova(A.x,A.z,null,14);if(q&&q.d>q.w/2-.9){const k=strada&&!perso?trova(A.x,A.z,strada.h,14)||q:q,m=Math.min(k.d-(k.w/2-.9),Math.max(A.v*.9,1)*dt);if(m>0&&k.d>.01){A.x+=(k.x-A.x)/k.d*m;A.z+=(k.z-A.z)/k.d*m}}}
 U.fuori.value=mix(U.fuori.value,fuori||senzaStrada>1?1:0,1-Math.exp(-dt*3));
 A.yaw=mix(A.yaw,ang(A.h-hPrima)/dt,1-Math.exp(-dt*7))}
/* rivedere un viaggio: i punti salvati (uno ogni 5 s) diventano una curva e rifanno la strada davanti al GPS finto */
function replay(testo){const p=testo.split("\n").map(r=>r.split(",").map(Number)).filter(r=>r.length==4&&r.every(isFinite));const q=[];let t=0;for(const r of p){const u=q.at(-1);if(u){const d=(r[0]-u.o)/1000,m=Math.hypot((r[1]-u.la)*110540,(r[2]-u.lo)*78000);if(d<=0)continue;t+=m<4&&r[3]<3?Math.min(d,.02):Math.min(d,15)}q.push({o:r[0],t,la:r[1],lo:r[2],v:r[3]/3.6})}if(q.length<4)return false;
 film={q,t:0,i:0,gps:-1};oraFinta=q[0].o;vObd=-1e9;A.ok=false;agg.c=[];agg.u=null;document.body.classList.add("film");return true}
function fine(){film=null;oraFinta=0;A.ok=false;agg.c=[];agg.u=null;vT=0;document.body.classList.remove("film");if(ultGps)pos(...ultGps.slice(0,2),0,null,20);luce()}
function proietta(dt){const f=film;f.t+=dt;while(f.i<f.q.length-2&&f.q[f.i+1].t<f.t)f.i++;if(f.t>f.q.at(-1).t)return fine();const[a,b,c,d]=[-1,0,1,2].map(k=>f.q[cl(f.i+k,0,f.q.length-1)]),u=cl((f.t-b.t)/(c.t-b.t||1),0,1);
 const h=k=>{const g=(a,b,c,d,u)=>.5*(2*b+(c-a)*u+(2*a-5*b+4*c-d)*u*u+(3*b-a-3*c+d)*u**3);return[g(a.la,b.la,c.la,d.la,k),g(a.lo,b.lo,c.lo,d.lo,k)]};
 const r=k=>{const[p1,o1]=h(k),[p2,o2]=h(k+.03);return Math.atan2((o2-o1)*Math.cos(p1*RAD),p2-p1)},T5=c.t-b.t||1;if(b.v>1&&c.v>1){const r0=r(u),r1=r(Math.min(1,u+.05));sensi(-ang(r1-r0)/(.05*T5),null)}
 if(f.t-f.gps>=1){f.gps=f.t;oraFinta=b.o;const[p,o]=h(u),[p1,o1]=h(u+.04),y=p1-p,x=(o1-o)*Math.cos(p*RAD),v=mix(b.v,c.v,u),dir=v>1?(Math.atan2(x,y)/RAD+360)%360:null;pos(p,o,v,dir,4);window.Casa?.posizione(p,o,dir??-1,v)}}
/* ---------- indicazioni del navigatore disegnate sulla strada ---------- */
const NU={t:U.t,mia:{value:V(0,0,0)},av:{value:V(0,0,-1)},col:{value:new T.Color()},lungo:{value:100},larg:{value:1},punta:{value:1e6},forte:{value:0}},BLU=new T.Color(.16,.62,1.5),AMB=new T.Color(1.7,.82,.12);
const nastro=new T.Mesh(new T.BufferGeometry,new T.ShaderMaterial({transparent:true,depthWrite:false,polygonOffset:true,polygonOffsetFactor:-14,polygonOffsetUnits:-40,uniforms:{...NU,velo:{value:1}},vertexShader:`attribute vec2 q;varying vec2 vq;varying vec3 vP;void main(){vq=q;vP=position;gl_Position=projectionMatrix*viewMatrix*vec4(position,1.);}`,
 fragmentShader:`uniform float t,lungo,larg,punta,forte,velo;uniform vec3 auto,av,col;varying vec2 vq;varying vec3 vP;void main(){float da=dot(vP-auto,av),d=distance(vP,auto),x=abs(vq.x);if(d<9.&&da<2.6)discard;
 float f=fract((vq.y/larg+x*1.5)/5.-t*1.1),ch=smoothstep(.0,.08,f)*(1.-smoothstep(.34,.46,f)),bordo=smoothstep(.80,.88,x)*(1.-smoothstep(.95,1.,x));if(vq.y>punta)ch=1.;float a=(.20+.45*forte+(.62-.30*forte)*ch)*(1.-smoothstep(.9,1.,x))+(.5-.2*forte)*bordo;
 a*=smoothstep(2.6,7.,d)*(1.-smoothstep(lungo-22.,lungo,vq.y));gl_FragColor=vec4(col*(.62+.63*ch),a*mix(.85,.95,forte)*velo);}`.replace(/\bauto\b/g,"mia")}));
nastro.frustumCulled=false;nastro.renderOrder=3.5;nastro.visible=false;terra.add(nastro);
// la stessa traccia in trasparenza sopra a tutto: un palazzo davanti non nasconde mai la via da prendere
const velato=new T.Mesh(nastro.geometry,nastro.material.clone());Object.assign(velato.material.uniforms,NU,{velo:{value:.30}});velato.material.depthTest=false;velato.frustumCulled=false;velato.renderOrder=7;velato.visible=false;terra.add(velato);
const frecce=new T.Group;{const s=new T.Shape;[[-.55,1.1],[.15,1.1],[.85,0],[.15,-1.1],[-.55,-1.1],[.15,0]].forEach(([x,y],i)=>i?s.lineTo(x,y):s.moveTo(x,y));const g=new T.ExtrudeGeometry(s,{depth:.16,bevelEnabled:true,bevelSize:.04,bevelThickness:.04,bevelSegments:2});
 for(let i=0;i<3;i++){const m=new T.Mesh(g,new T.MeshBasicMaterial({transparent:true,fog:false}));m.position.x=(i-1)*1.75;frecce.add(m)}}frecce.visible=false;mondo.add(frecce);
let resta=null;
const alto=()=>ca.y>90;let gs=0,svoltaOra=false,hSv=0;                 // 0…1 quanto siamo addosso alla svolta: la telecamera si alza e guarda la via da prendere
/** Il giro della rotonda si cerca una volta, arrivandoci, e si tiene fino all'uscita: da dentro non si saprebbe più contarle. */
let rot=null;function giroRotonda(p,dentro){if(rot&&(rot.usc!=D.usc||resta>rot.resta+60))rot=null;
 if(!rot&&resta<(scala>2?670:200)&&resta>3){const prove=p.filter(q=>q[2]<=resta+12&&q[2]>=resta-60).reverse();for(const k of prove){const q=rotonda(trova,k[0],k[1],k[3].h,D.usc);if(!q)continue;const u=q.at(-1)[2];rot={usc:D.usc,O:[...O],r:u,k,q:[...q,...avanti(u.x-Math.sin(u.h)*6,u.z-Math.cos(u.h)*6,u.h,190).map(e=>[e[0],e[1],e[3]])]};break}}
 if(!rot)return null;rot.resta=resta;const dx=(rot.O[0]-O[0])*L,dz=(rot.O[1]-O[1])*L,q=rot.q.map(([x,z,r])=>[x+dx,z+dz,0,r]),e=q[0];let n=0,m=1e9;q.forEach((c,i)=>{const d=Math.hypot(c[0]-A.x,c[1]-A.z)+i*.02;if(d<m){m=d;n=i}});
 const entrato=m<7&&(n>0||Math.hypot(e[0]-A.x,e[1]-A.z)<5),dist=p.map(c=>Math.hypot(c[0]-e[0],c[1]-e[1])),pr=dist.indexOf(Math.min(...dist));if(!entrato&&!(dist[pr]<18))return rot=null;
 let len=0,l=entrato?q.slice(n):q;l=l.filter((c,i)=>{if(i&&c[3]!==undefined)len+=Math.hypot(c[0]-l[i-1][0],c[1]-l[i-1][1]);return len<140+dentro});
 return{q:[e[0],e[1],0,rot.k[3]],r:{...rot.r,x:rot.r.x+dx,z:rot.r.z+dz},l:entrato?l:p.slice(0,Math.max(1,pr)).concat(l)}}
/** Dove va la strada fino alla svolta e dentro la via giusta: si cerca l'incrocio più vicino ai metri detti da Maps. */
function tracciaGuida(){svoltaOra=false;const via=()=>{nastro.visible=velato.visible=frecce.visible=false};if(resta==null||D.ang===undefined||!A.ok)return via();
 const alto_=scala>2,p=avanti(A.x,A.z,A.h,Math.min(resta+30,alto_?700:230));let fine_=p.filter(q=>q[2]<=resta),svolta=null;const dentro=alto_?190:85;
 const tondo=D.usc?giroRotonda(p,dentro):(rot=null);if(tondo){svolta={q:tondo.q,r:tondo.r,tondo:true};fine_=tondo.l}
 else if(D.ang&&resta<(alto_?670:200)){let m=32;for(const q of p){const e=Math.abs(q[2]-resta);if(e>=m)continue;const h=q[3].h+D.ang,r=trova(q[0],q[1],h,9,true);if(r&&Math.abs(ang(r.h-h))<.75&&Math.abs(ang(r.h-q[3].h))>.22){m=e;svolta={q,r}}}
  if(svolta)fine_=p.filter(q=>q[2]<svolta.q[2]-3).concat(avanti(svolta.r.x-Math.sin(svolta.r.h)*6,svolta.r.z-Math.cos(svolta.r.h)*6,svolta.r.h,dentro))}
 let l=fine_.map(([x,z,,r])=>{const o=corsia(r);return[x+Math.cos(r.h)*o,z-Math.sin(r.h)*o]});if(l.length<3)return via();
 svoltaOra=!!svolta;if(svolta)hSv=ang(svolta.r.h-A.h);
 for(let k=0;k<3;k++){const n=[l[0]];for(let i=1;i<l.length;i++){const a=l[i-1],b=l[i];n.push([a[0]*.75+b[0]*.25,a[1]*.75+b[1]*.25],[a[0]*.25+b[0]*.75,a[1]*.25+b[1]*.75])}n.push(l.at(-1));l=n}
 // vicino alla svolta il nastro si allarga a tutta la corsia e finisce con una punta di freccia dentro la via da prendere
 const ala=Math.max(1,scala*.75),mezzo=(svolta?mix(1.45,.95,cl((resta-60)/140,0,1)):.95)*ala,S_=[0];for(let i=1;i<l.length;i++)S_.push(S_[i-1]+Math.hypot(l[i][0]-l[i-1][0],l[i][1]-l[i-1][1]));const tot=S_.at(-1),punta=svolta?7*ala:0;
 if(punta){const i=S_.findIndex(s=>s>tot-punta);if(i>0){const f=(tot-punta-S_[i-1])/(S_[i]-S_[i-1]||1),c=[mix(l[i-1][0],l[i][0],f),mix(l[i-1][1],l[i][1],f)];l.splice(i,0,c,c.slice());S_.splice(i,0,tot-punta,tot-punta+.001)}}
 const P=new Float32Array(l.length*6),Q=new Float32Array(l.length*4),I=[];l.forEach((c,i)=>{let a=i,b=i;while(a>0&&S_[i]-S_[a]<.3)a--;while(b<l.length-1&&S_[b]-S_[i]<.3)b++;const s=S_[i],d=Math.hypot(l[b][0]-l[a][0],l[b][1]-l[a][1])||1,w=s>tot-punta?mezzo*2*(tot-s)/punta:mezzo,nx=-(l[b][1]-l[a][1])/d*w,nz=(l[b][0]-l[a][0])/d*w;
  P.set([c[0]-nx,.1,c[1]-nz,c[0]+nx,.1,c[1]+nz],i*6);Q.set([-1,s,1,s],i*4);if(i){const k=i*2;I.push(k-2,k-1,k,k-1,k+1,k)}});
 nastro.geometry.dispose();const g=nastro.geometry=velato.geometry=new T.BufferGeometry;g.setAttribute("position",new T.BufferAttribute(P,3));g.setAttribute("q",new T.BufferAttribute(Q,2));g.setIndex(I);NU.lungo.value=svolta?1e6:tot;NU.punta.value=svolta?tot-punta:1e6;NU.larg.value=ala;nastro.visible=true;velato.visible=!!svolta;
 frecce.visible=!!svolta&&!svolta.tondo&&resta<(alto_?670:170);if(svolta){const{q}=svolta,h=q[3].h,k=D.ang<0?1:-1;frecce.position.set(q[0]-Math.sin(h)*(q[3].w/2+5),2.3*scala,q[1]-Math.cos(h)*(q[3].w/2+5));frecce.rotation.y=h;frecce.scale.set(k*scala,scala,scala)}}
function animaGuida(dt){gs=mix(gs,svoltaOra&&resta!=null?1-T.MathUtils.smoothstep(resta,alto()?130:45,alto()?330:130):0,1-Math.exp(-dt*1.6));NU.forte.value=gs;$("#sv").classList.toggle("ora",resta!=null&&resta<150&&!!(D.svolta||D.usc));if(resta!=null)resta=Math.max(0,resta-A.v*dt);NU.mia.value.set(A.x,.1,A.z);NU.av.value.set(-Math.sin(A.h),0,-Math.cos(A.h));NU.col.value.lerp(resta!=null&&resta<100?AMB:BLU,1-Math.exp(-dt*4));
 frecce.children.forEach((m,i)=>{const f=(tt*1.5-i*.22)%1,l=.35+.65*Math.max(0,1-Math.abs(((f+1)%1)-.3)*2.6);m.material.color.copy(NU.col.value).multiplyScalar(l*1.15);m.material.opacity=.55+.45*l})}
const LZ=V(0,0,0),LY=V(0,0,0);
/* ---------- caselli: porta a pensilina (o portale) di traverso alla strada, con il nome, e cartellino con il prezzo ---------- */
const PORTE=new Map,cemM=new T.MeshStandardMaterial({color:0xb4b2ab,roughness:.75}),pensM=new T.MeshStandardMaterial({color:0xd8dadb,roughness:.45,metalness:.3}),vetM=new T.MeshStandardMaterial({color:0x18222b,roughness:.1,metalness:.5}),semM=new T.MeshBasicMaterial({color:0x2bff8a,fog:false}),filoM=new T.MeshBasicMaterial({color:0xffc21c,fog:false});
function scritta(w,h,f){const c=document.createElement("canvas");c.width=w;c.height=h;f(c.getContext("2d"),w,h);const t=new T.CanvasTexture(c);t.colorSpace=T.SRGBColorSpace;t.anisotropy=8;return t}
const euro=e=>e.toFixed(2).replace(".",",")+" €",stringi=(x,t,max,px,peso=600)=>{do{x.font=`${peso} ${px}px Roboto,system-ui,sans-serif`;px-=2}while(x.measureText(t).width>max&&px>12)};
/** Quelli nei dintorni: {n:nome,e:prezzo o null,portale,p:[[lat,lon]…]}. */
function caselli(l){const nuovi=new Map(l.map(c=>[c.n+c.p[0]+c.e,c]));for(const[k,c]of PORTE)if(!nuovi.has(k)){smonta(c);PORTE.delete(k)}for(const[k,c]of nuovi)if(!PORTE.has(k))PORTE.set(k,c);mondoT=0}
const smonta=c=>{c.g?.traverse(o=>{o.geometry?.dispose();if(o.material?.map){o.material.map.dispose();o.material.dispose()}});c.g?.removeFromParent();c.g=null};
function costruisciPorta(c,P){const m=[0,1].map(k=>P.reduce((a,p)=>a+p[k],0)/P.length),r=trova(m[0],m[1],null,30);if(!r)return;
 const ex=Math.cos(r.h),ez=-Math.sin(r.h),lat=p=>(p[0]-m[0])*ex+(p[1]-m[1])*ez,[a,b]=[Math.min(...P.map(lat)),Math.max(...P.map(lat))],L_=Math.max(b-a+9,r.w+6),cx=(a+b)/2,g=new T.Group,largo=c.portale?1.2:9;
 const box=(w,h,d,x,y,z,mat)=>{const q=new T.Mesh(new T.BoxGeometry(w,h,d),mat);q.position.set(x,y,z);q.castShadow=q.receiveShadow=true;g.add(q);return q};
 // la carreggiata resta libera: pilastri, isole e casse solo dove non passa nessuna strada
 const su=x=>{const q=trova(m[0]+ex*(cx+x),m[1]+ez*(cx+x),null,14);return q&&q.d<q.w/2+.7};
 box(L_,c.portale?.9:.75,largo,0,c.portale?6.6:6.1,0,pensM);for(const z of[-1,1])box(L_+.1,.14,.12,0,c.portale?6.1:5.75,z*(largo/2+.02),filoM).castShadow=false;
 for(let x=-L_/2+.5;x<=L_/2-.4;x+=1){const lato_=x<-L_/2+1||x>L_/2-1.4;if(su(x))continue;const u=g.userData.u??-99;if(!lato_&&x-u<4)continue;g.userData.u=x;box(.45,6.2,.45,x,3.1,0,cemM);if(!c.portale){box(1.5,.22,13,x,.11,0,cemM);box(1.3,2.4,2.6,x,1.4,1.8,vetM);box(1.4,.12,2.8,x,2.66,1.8,pensM)}}
 for(let x=-L_/2+1.8;x<L_/2-1;x+=3.6)if(su(x))for(const z of[-1,1]){const q=box(.7,.7,.1,x,5.2,z*(largo/2+.1),semM);q.castShadow=false}
 const t=scritta(1024,128,(x,w,h)=>{x.fillStyle="#0b5d34";x.fillRect(0,0,w,h);x.strokeStyle="#fff";x.lineWidth=6;x.strokeRect(8,8,w-16,h-16);x.fillStyle="#fff";x.textAlign="center";x.textBaseline="middle";const n=c.n.toUpperCase();stringi(x,n,w-60,78,700);x.fillText(n,w/2,h/2+4)}),lw=Math.min(11,L_-1);
 for(const z of[1,-1]){const q=new T.Mesh(new T.PlaneGeometry(lw,lw/8),new T.MeshBasicMaterial({map:t,color:0xc8c8c8}));q.position.set(0,7.5,z*(largo/2+.15));if(z<0)q.rotation.y=Math.PI;g.add(q)}
 g.position.set(m[0]+ex*cx,0,m[1]+ez*cx);g.rotation.y=r.h;mondo.add(g);c.m=m;c.g=g;
 const et=new T.Sprite(new T.SpriteMaterial({map:scritta(640,176,(x,w,h)=>{x.fillStyle="rgba(10,12,18,.88)";x.beginPath();x.roundRect(4,4,w-8,h-8,40);x.fill();x.lineWidth=5;x.strokeStyle="#ffc21c";x.stroke();x.fillStyle="#f3efe8";x.textAlign="center";x.textBaseline="middle";stringi(x,c.n,w-60,56);x.fillText(c.n,w/2,c.e==null?h/2+3:60);if(c.e!=null){x.fillStyle="#ffc21c";stringi(x,euro(c.e),w-60,60,700);x.fillText(euro(c.e),w/2,126)}}),depthTest:false,fog:false,toneMapped:false}));et.renderOrder=9;c.et=et;g.add(et)}
function aggiornaCaselli(){for(const c of PORTE.values()){const P=c.p.map(([la,lo])=>{const q=tess(la,lo);return[(q[0]-O[0])*L,(q[1]-O[1])*L]}),d=Math.hypot(P[0][0]-A.x,P[0][1]-A.z);if(c.g&&(d>1600||Math.hypot(c.p0[0]-P[0][0],c.p0[1]-P[0][1])>1))smonta(c);if(!c.g&&d<1400){c.p0=P[0];costruisciPorta(c,P)}}}
function animaCaselli(){for(const c of PORTE.values())if(c.g){const d=Math.hypot(c.m[0]-A.x,c.m[1]-A.z),k=cam.position.distanceTo(c.g.position)*(alto()?.13:.17);c.et.scale.set(k,k*.275,1);c.et.position.y=alto()?9.5+k*.2:8.8+k*.15;c.et.visible=d<(alto()?1200:450)&&d>(alto()?0:22)}}
/** Passati al casello: nome e prezzo per dieci secondi. */
let casT=0;function passaggio(o){testo("#cas b",o.nome);testo("#cas strong",o.euro==null?"":euro(o.euro));testo("#cas small",o.nota);$("#cas").classList.add("on");clearTimeout(casT);casT=setTimeout(()=>$("#cas").classList.remove("on"),10000)}
/* ---------- un fotogramma ---------- */
const NOMI=["","Attraversamento pedonale","Semaforo","Autovelox","Passaggio a livello"];
const ICO=["",'<path d="M12 3.2a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4zM9 21l1.6-5.6L9 13.2l.9-4.6L7.6 10v3H6V9.1l4.6-2.2c.8-.3 1.5 0 1.9.6l1 1.6c.7 1 1.8 1.7 3.1 1.8v1.7c-1.700-.1-3.100-.8-4-1.900l-.5 2.500 2 2V21h-1.700v-4.600l-1.700-1.600L10.700 21z"/>','<path d="M8 2h8v20H8zM12 4a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 6a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 6a2 2 0 1 0 0 4 2 2 0 0 0 0-4z" fill-rule="evenodd"/>','<path d="M3 7h13v8H3zM17 9l4-2v8l-4-2zM8 16h2v6H8z"/>','<path d="M4 5l16 14M20 5L4 19" stroke="currentColor" stroke-width="3"/>'];
function passo(dt){tt+=dt;U.t.value=tt;if(film)proietta(dt);if(!A.ok)return;if(saltoT>0){saltoT-=dt;if(saltoT<=0){sposta();$("#c").style.opacity=1}}if(meta){meta.x-=Math.sin(meta.h)*A.v*dt;meta.z-=Math.cos(meta.h)*A.v*dt}muovi(dt);ricentra();
 becc=mix(becc,cl(A.acc*.0085,-.045,.028),1-Math.exp(-dt*6));roll=mix(roll,cl(A.v*A.yaw*.011,-.05,.05),1-Math.exp(-dt*5));ster=mix(ster,cl(A.v>1?A.yaw/A.v*3:0,-.6,.6),1-Math.exp(-dt*9));giro+=A.v*dt/.322;
 freno=A.acc<-.9||A.v<.3?1:A.acc>-.45?0:freno;GU.freno.value=mix(GU.freno.value,freno,1-Math.exp(-dt*22));
 // la centralina non dice le frecce: si accendono vicino alla svolta del navigatore o mentre si gira piano
 const on=Math.floor(tt*2.9)%2==0?1:0,sv=D.svolta&&D.metri!=null&&D.metri<90?D.svolta:D.usc&&resta!=null&&resta<15?1:0,gv=A.v<11&&Math.abs(A.yaw)>.2?Math.sign(-A.yaw):0;GU.frecS.value=(sv||gv)<0?on:0;GU.frecD.value=(sv||gv)>0?on:0;
 const s=Math.sin(A.h),c=Math.cos(A.h);autoG.position.set(A.x,.05,A.z);U.mia.value.set(A.x,0,A.z);autoG.rotation.y=A.h;ombG.position.set(A.x,0,A.z);ombG.rotation.y=A.h;scocca.rotation.set(becc,0,roll);scocca.position.y=Math.sin(tt*9)*.0016*Math.min(1,A.v/8);for(const r of ruote){if(r.s.ant)r.s.rotation.y=ster;r.g.rotation.x=-giro}
 const k=1-Math.exp(-dt*2.6);{const a=CS[alto()?"panorama":"vicino"];for(const c in cv)cv[c]=mix(cv[c],mix(ca[c],a[c]??ca[c],gs),k)}
 // dall'alto si guarda lontano: meno foschia, ombre su un'area più grande, auto e nastro ingranditi perché restino visibili
 const su=Math.max(1,Math.hypot(cv.y,cv.d)/60);autoG.scale.setScalar(su);ombG.scale.set(su,1,su);scala=su;S.fog.density=nebbiaB/(1+Math.max(0,cv.y-15)/(M.f?16:45));const om=Math.max(75,cv.y*1.9);if(Math.abs(om-sole.shadow.camera.right)>4){Object.assign(sole.shadow.camera,{left:-om,right:om,top:om,bottom:-om,far:om>80?om*5:420});sole.shadow.normalBias=.06*Math.max(1,om/110);sole.shadow.camera.updateProjectionMatrix()}U.alto.value=cl((cv.y-40)/60,0,1);FL.forza.value=U.alto.value*cl((U.notte.value-.45)*2.4,0,1)*(1-M.f*.7);FL.dens.value=contattoM.uniforms.dens.value=S.fog.density;for(const t of TE.values())if(t.flusso)t.flusso.visible=FL.forza.value>0;const dV=cv.d*(1+(cv.y>50?cl(A.v/90,0,.35):0))+cl(A.v*.06,0,1.6)-cl(A.acc,-6,4)*.10;if(chS==null)chS=A.h;chS+=ang(A.h-chS)*(1-Math.exp(-dt*2.6));
 const cs_=Math.cos(chS),ss=Math.sin(chS),largo=cam.aspect>1;cam.position.set(A.x+ss*dV,cv.y,A.z+cs_*dV);{const hg=chS+cl(hSv,-1,1)*(alto()?.12:.24)*gs;cam.lookAt(A.x-Math.sin(hg)*cv.g,cv.gy,A.z-Math.cos(hg)*cv.g)}cam.fov=(largo?cv.f*.8:cv.f)+A.v*.18;cam.updateProjectionMatrix();U.mosso.value=cl(A.v/9,0,1)*(1-U.alto.value);U.occhio.value=cam.position.distanceTo(autoG.position);{cam.updateMatrixWorld();const p=V(A.x,1,A.z).project(cam);U.mira.value.set(p.x*.5+.5,p.y*.5+.5,cv.y>50?.095:.2)}alone.material.opacity=cl((cv.y-40)/50,0,1)*(.55+.2*Math.sin(tt*2.4));
 cielo.position.copy(cam.position).setY(0);suolo.position.set(A.x,0,A.z);{const om=sole.shadow.camera.right,av=om>80?om*.45:35,p=V(A.x-s*av,0,A.z-c*av),D=CU.sole.value;LZ.set(-D.z,0,D.x).normalize();LY.crossVectors(D,LZ);const q=om*2/sole.shadow.mapSize.x,a=p.dot(LZ),b=p.dot(LY);p.addScaledVector(LZ,Math.round(a/q)*q-a).addScaledVector(LY,Math.round(b/q)*q-b);sole.target.position.copy(p);sole.position.copy(p).addScaledVector(D,om>80?om*2.5:190)}
 const f=U.notte.value;faro.intensity=f*170;faro.position.set(A.x-s*2.1,.72,A.z-c*2.1);const hf=A.h+ster*.25;faro.target.position.set(A.x-Math.sin(hf)*26,-1.2,A.z-Math.cos(hf)*26);rossa.position.set(A.x+s*3.5,.45,A.z+c*3.5);rossa.intensity=f*(.8+GU.freno.value*6);
 PU.occ.value.copy(cam.position);PU.vel.value.set(-s*A.v,0,-c*A.v);if(M.t&&lampo<=0&&Math.random()<dt/9)lampo=.5;if(lampo>0){lampo-=dt;const l=lampo>.4||lampo<.28&&lampo>.18?1:0;emi.intensity=at.em[2]+l*5}
 const vv=[];for(const l of vicLamp){const d=(l.x-A.x)**2+(l.z-A.z)**2;if(d<1600)vv.push([d,l])}vv.sort((a,b)=>a[0]-b[0]);const lm=vv[4]?.[0]??1600;pl.forEach((p,i)=>{const l=vv[i];p.intensity=l?at.lam*62*(1-l[0]/1600)**2*Math.min(1,(1-l[0]/lm)*4):0;if(l)p.position.set(l[1].x,6.8,l[1].z)});
 if((ux-A.x)**2+(uz-A.z)**2>400){ux=A.x;uz=A.z;uA=ca.y>90?300:90;uS=s;uC=c;vicini(ux-s*uA,uz-c*uA)}for(const k in RAGGI)RAGGI[k].value.setX(A.x-uS*uA).setY(A.z-uC*uA);
 mondoT-=dt;if(mondoT<0){mondoT=.5;aggiornaMondo(A.x,A.z,A.h);cerca();tracciaGuida();aggiornaCaselli()}animaGuida(dt);animaCaselli();mostraCella();cresci(dt);hud()}
/** Due volte al secondo: nome della via e primo pericolo sulla strada davanti. */
let peric=null;function cerca(){const n=nomeVia(A.x,A.z,A.h);if(n)via=n;else if(senzaStrada>3)via="";davanti=avanti(A.x,A.z,A.h,Math.max(90,A.v*8));peric=null;
 let m=1e9;for(const t of TE.values())for(let i=0;i<t.per.length;i+=3){const x=t.per[i]+t.giu.position.x,z=t.per[i+1]+t.giu.position.z,q=t.per[i+2],r=q==3?18:4.5;if(Math.abs(x-A.x)+Math.abs(z-A.z)>700)continue;for(const[a,b,s]of davanti){const d=Math.hypot(a-x,b-z);if(d<r+1&&s>2&&(q>2||s<100)&&s-(q>2?500:0)<m){m=s-(q>2?500:0);peric={x,z,q,s};break}}}if(peric){peric.s0=A.v;peric.d=peric.s}}
let ultV=null,ultP=null;function testo(id,t){const e=$(id);if(e.textContent!=t)e.textContent=t}
function hud(){testo("#vel",String(Math.round(A.v*3.6)));if(via!==ultV){ultV=via;testo("#via",via)}$("#pot").style.setProperty("--p",cl(A.acc/2.5,-1,1).toFixed(2));document.body.classList.toggle("oltre",D.lim!=null&&A.v*3.6>D.lim+4);
 const al=D.allarme;$("#per").classList.toggle("on",!!(peric||al));$("#per").classList.toggle("male",!!al);const t=al||peric?.q;if(t&&t!==ultP){ultP=t;$("#per .n").textContent=al||NOMI[t];$("#per svg").innerHTML=al?'<path d="M12 3L1 21h22zM11 10h2v5h-2zm0 6.500h2v2h-2z" fill-rule="evenodd"/>':ICO[t]}
 if(peric&&!al){const d=Math.round(Math.hypot(peric.x-A.x,peric.z-A.z)/10)*10;testo("#per .d",d?d+" m":"ora")}else testo("#per .d","")}
function hudDati(){const l=$("#lim");l.hidden=D.lim==null;testo("#lim b",String(D.lim??""));const t=D.est??D.temp;$("#est").hidden=t==null;if(t!=null)testo("#est b",Math.round(t)+" °C");$("#est").classList.toggle("gelo",t!=null&&t<=3);$("#aut").hidden=D.aut==null;if(D.aut!=null)testo("#aut b",D.aut+" km");$("#cos").hidden=!D.costo;if(D.costo)testo("#cos b",D.costo);
 const s=$("#sv");s.classList.toggle("on",!!(D.icona||D.metri!=null));if(D.metri!=null)testo("#sv b",(D.icona?"":D.svolta>0?"→ ":D.svolta<0?"← ":"↑ ")+D.metriT);else testo("#sv b","");if(D.icona)$("#sv i").style.setProperty("--i",`url(${D.icona})`);$("#sv i").hidden=!D.icona}
let specchioCielo=false;const sfondo=new T.Color;
function disegna(){const nas=[terra,chiome,gocce,fiocchi],era=nas.map(x=>x.visible),o=U.occhio.value;if(U.bagnato.value>0&&U.alto.value>=1){if(!specchioCielo){R.getClearColor(sfondo);R.setRenderTarget(rt);R.setClearColor(CU.b.value,1);R.clear();R.setClearColor(sfondo,1);R.setRenderTarget(null);specchioCielo=true}}else if(U.bagnato.value>0){specchioCielo=false;nas.forEach(x=>x.visible=false);mondo.scale.y=-1;mondo.updateMatrixWorld(true);U.occhio.value=0;R.setRenderTarget(rt);R.clear();R.render(S,cam);R.setRenderTarget(null);mondo.scale.y=1;mondo.updateMatrixWorld(true);nas.forEach((x,i)=>x.visible=era[i]);U.occhio.value=o}
 R.shadowMap.needsUpdate=true;comp.render()}
/* ---------- comandi ---------- */
let menuT=0;const menu=v=>{document.body.classList.toggle("menu",v);clearTimeout(menuT);if(v)menuT=setTimeout(()=>menu(false),8000)};
$("#c").onclick=()=>menu(!document.body.classList.contains("menu"));
$("nav").onclick=e=>{const b=e.target.closest("button");if(!b)return;menu(true);const d=b.dataset;if(d.a)atm(d.a);if(d.c)camera(d.c);if(d.m)tempo(d.m)};
$("#film").onclick=()=>{if(film)return fine();const p=window.Casa?.ultimoViaggio();if(!p||!replay(p))testo("#film","Nessun viaggio salvato");menu(false)};$("#esci").onclick=()=>window.Casa?.esci();
/** Le voci sono quelle del menu del telefono: quella accesa in grande, sotto tutte in fila. */
let modoT=0;function avvisaModo(k){const e=$("#modo"),l=[...document.querySelectorAll(`nav [data-${k}]`)],ora=l.find(b=>b.getAttribute("aria-pressed")=="true");e.firstChild.textContent=ora?.textContent||"";
 e.lastChild.replaceChildren(...l.map(b=>{const s=document.createElement("span");s.textContent=b.textContent;s.className=b==ora?"ora":"";return s}));e.classList.add("on");clearTimeout(modoT);modoT=setTimeout(()=>e.classList.remove("on"),4000)}
const gira=(l,v)=>l[(l.indexOf(v)+1)%l.length];        // pulsanti sul display dell'auto: si passa alla voce dopo
Object.assign(window,{caselli,passaggio,pos,sensi,posGps,sensiGps,dati,replay,camera,atm,tempo,comando:k=>{if(k=="c")camera(gira(Object.keys(CA),localStorage.cam||"panorama"));else if(k=="a")atm(gira(["auto",...Object.keys(AT)],scelta));else tempo(gira(["vero",...Object.keys(ME)],sceltaM));avvisaModo(k)},
 margini:(l,t,r,b)=>{for(const[k,v]of Object.entries({l,t,r,b}))document.body.style.setProperty("--m"+k,v/devicePixelRatio+"px")}});
addEventListener("resize",misura);misura();camera(localStorage.cam||"panorama");luce();setInterval(()=>{if(!film)luce();meteo()},60000);
if(location.search.includes("auto"))document.body.classList.add("display");else{menu(true)}
// 60 fotogrammi bastano (a 120 il telefono scalda il doppio); se non ci arriva si abbassa la risoluzione
let u=performance.now(),lenti=0,tot=0,fermo=false;window.G={A,D,agg,locale,tess:(x,z)=>inv(x/L+O[0],z/L+O[1]),fuori:()=>fuori,cam,comp:()=>comp,avanti,PORTE,trova,rotonda,guida:()=>({resta,gs,svoltaOra,nastro:nastro.visible,frecce:frecce.visible&&Math.round(Math.hypot(frecce.position.x-A.x,frecce.position.z-A.z))}),orig:()=>O,strada:()=>strada,S,R,U,M,TE,passo,disegna,luce,muovi,vero:v=>{vero=v;luce()},ora:v=>{oraFinta=v;luce()},ferma:v=>fermo=v,info:()=>({fps,dpr,tri:R.info.render.triangles,calls:R.info.render.calls,tessere:[...TE.values()].map(t=>[t.celle.size,t.per.length/3,t.alberi.length/2])})};let fps=60;R.info.autoReset=false;
R.setAnimationLoop(n=>{const d=n-u;if(d<14||fermo)return;u=n;if(d<250){fps=mix(fps,1000/d,.04);tot++;if(d>21)lenti++;if(tot>240){if(lenti>120&&dpr>.9){dpr-=.3;misura()}tot=lenti=0}}R.info.reset();passo(Math.min(.05,d/1000));if(A.ok)disegna()});
