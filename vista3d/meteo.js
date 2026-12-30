/** Codice meteo WMO (Open-Meteo, "current") → cosa disegnare: n nuvole, p pioggia, s neve, f nebbia (0…1), t temporale. */
export function daCodice({weather_code:c,cloud_cover:n=0,precipitation:mm=0,visibility:v=1e5}){
 const o={n:n/100,p:0,s:0,f:0,t:0},forza=Math.min(1,.35+mm/4);
 if(c==45||c==48)o.f=1;else if(v<3000)o.f=1-v/3000;
 if(c>=71&&c<=77||c==85||c==86)o.s=Math.max(.5,forza);
 else if(c>=51&&c<=67||c>=80&&c<=82||c>=95){o.p=forza;if(c>=95)o.t=1}
 if(o.p||o.s)o.n=1;else if(o.f)o.n=Math.max(o.n,.7);
 return o}
