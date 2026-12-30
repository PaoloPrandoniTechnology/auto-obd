// Un solo file HTML per l'app: main.js + mappa.js (worker) dentro page.html → app/src/main/assets/vista3d.html
import {buildSync} from "esbuild";
import fs from "fs";
const js=f=>buildSync({entryPoints:[f],bundle:true,minify:true,format:"iife",write:false,target:"chrome110"}).outputFiles[0].text.replace(/<\/script/g,"<\\/script");
const out="../app/src/main/assets/vista3d.html";
fs.writeFileSync(out,fs.readFileSync("page.html","utf8").replace("/*WORKER*/",()=>js("mappa.js")).replace("/*JS*/",()=>js("main.js")));
console.log(out,Math.round(fs.statSync(out).size/1024),"KB");
