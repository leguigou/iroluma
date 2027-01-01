#!/usr/bin/env node
/* Dessin original du cadre « Ocean Drive » : carte à deux photos et étiquette de cartouche. Tout est tracé ici, rien n'est repris d'une image existante.
 *   node tools/gen_ocean_drive.js dossier        écrit carte.png (fenêtres transparentes) et etiquette.png
 * Pour changer le cadre en ligne : envoyer ces images dans l'administration. Le modèle livré est dans site/assets/modeles. */
const W=1600,H=2900;
function rng(s){return()=>((s=Math.imul(s^s>>>15,1|s)+0x6D2B79F5|0),((s^s>>>14)>>>0)/4294967296)}
const lerp=(a,b,t)=>a+(b-a)*t;
function lin(c,x0,y0,x1,y1,st){const g=c.createLinearGradient(x0,y0,x1,y1);st.forEach(([p,k])=>g.addColorStop(p,k));return g}
function frond(c,x,y,a,L,drop,dark,light,r){ // nervure courbe, folioles effilées qui retombent
  const ex=x+Math.cos(a)*L, ey=y-Math.sin(a)*L*.8+drop*L, mx=x+Math.cos(a)*L*.5, my=y-Math.sin(a)*L*.85-L*.16;
  const P=t=>[(1-t)**2*x+2*(1-t)*t*mx+t*t*ex,(1-t)**2*y+2*(1-t)*t*my+t*t*ey], T=t=>Math.atan2(2*(1-t)*(my-y)+2*t*(ey-my),2*(1-t)*(mx-x)+2*t*(ex-mx));
  const n=Math.round(L/6.5);
  for(const s of[-1,1]) for(let i=2;i<=n;i++){const t=i/n,[px,py]=P(t),d=T(t),l=L*.36*Math.pow(Math.sin(Math.PI*Math.min(1,.1+t*.86)),.7)*(.86+r()*.26),sp=lerp(1.15,.35,t)*s;
    let qx=px+Math.cos(d+sp)*l, qy=py+Math.sin(d+sp)*l+l*.34; const cx=px+Math.cos(d+sp*.7)*l*.55, cy=py+Math.sin(d+sp*.7)*l*.5, w=L*.0125*(1.1-t*.45);
    c.fillStyle=r()<.3?light:dark; c.beginPath(); c.moveTo(px-Math.cos(d)*w,py-Math.sin(d)*w); c.quadraticCurveTo(cx-Math.cos(d)*w*.5,cy-Math.sin(d)*w*.5,qx,qy); c.quadraticCurveTo(cx+Math.cos(d)*w*1.3,cy+Math.sin(d)*w*1.3,px+Math.cos(d)*w,py+Math.sin(d)*w); c.fill();}
  c.strokeStyle=light;c.lineWidth=L*.011;c.lineCap='round';c.beginPath();c.moveTo(x,y);c.quadraticCurveTo(mx,my,ex,ey);c.stroke();
}
function palm(c,x0,y0,x1,y1,bend,w,L,seed,tone){const r=rng(seed),mx=(x0+x1)/2+bend,my=(y0+y1)/2,P=t=>[(1-t)**2*x0+2*(1-t)*t*mx+t*t*x1,(1-t)**2*y0+2*(1-t)*t*my+t*t*y1];
  const N=Math.round(Math.hypot(x1-x0,y1-y0)/24); let A=[],B=[];
  for(let i=0;i<=N;i++){const t=i/N,[x,y]=P(t),h=w*lerp(1,.58,t)*(1+.35*Math.exp(-t*16))*(1+.05*(i%2)); A.push([x-h/2,y]);B.push([x+h/2,y]);}
  c.beginPath();A.forEach((p,i)=>i?c.lineTo(...p):c.moveTo(...p));B.reverse().forEach(p=>c.lineTo(...p));c.closePath();B.reverse();
  c.fillStyle=tone.trunk;c.fill();c.save();c.clip();
  for(let i=0;i<=N;i++){const k=tone.sun>0?B[i]:A[i],h=B[i][0]-A[i][0];c.fillStyle=tone.rim;c.globalAlpha=.85;c.beginPath();c.ellipse(k[0],k[1],h*.2,9,0,0,7);c.fill();c.globalAlpha=.5;c.strokeStyle=tone.ring;c.lineWidth=4;c.beginPath();c.ellipse((A[i][0]+B[i][0])/2,A[i][1]-7,h*.56,8,0,0,Math.PI);c.stroke();}
  c.restore();c.globalAlpha=1;
  const F=tone.angles||[[200,.5],[168,.52],[12,.5],[-18,.52],[145,.24],[36,.26],[118,.12],[62,.12],[92,.06],[-42,.42],[222,.42]];
  F.forEach(([a,d],i)=>frond(c,x1,y1,(a+(r()-.5)*9)*Math.PI/180,L*(.88+r()*.24),d,i<4?tone.back:tone.leaf,i<4?tone.leaf:tone.edge,r));
  for(const[dx,dy]of[[-.5,.3],[.45,.35],[0,.62]]){c.fillStyle=tone.trunk;c.beginPath();c.arc(x1+dx*w*.7,y1+dy*w*.6,w*.3,0,7);c.fill();}
}
function cloud(c,x,y,w,h,top,bot,r){ // nuages de crépuscule : bancs étirés, effilés aux deux bouts
  for(let k=0;k<5;k++){const ww=w*(.42+r()*.5),hh=h*(.16+r()*.2),xx=x+(w-ww)*r(),yy=y-h*.9+k*h*.21;c.fillStyle=lin(c,0,yy-hh,0,yy+hh*.5,[[0,top],[1,bot]]);c.globalAlpha=.55+r()*.4;c.beginPath();c.moveTo(xx,yy);
    c.bezierCurveTo(xx+ww*.14,yy-hh*.3,xx+ww*.2,yy-hh*(.9+r()*.4),xx+ww*.36,yy-hh*.8);c.bezierCurveTo(xx+ww*.46,yy-hh*(1.3+r()*.4),xx+ww*.6,yy-hh*1.1,xx+ww*.68,yy-hh*.55);c.bezierCurveTo(xx+ww*.8,yy-hh*.5,xx+ww*.9,yy-hh*.1,xx+ww,yy);
    c.bezierCurveTo(xx+ww*.7,yy+hh*.34,xx+ww*.3,yy+hh*.3,xx,yy);c.fill();}c.globalAlpha=1;}
function glow(c,draw,col,core,w){c.save();c.lineCap='round';c.lineJoin='round';for(const[b,l,a]of[[70,w*2.4,.35],[30,w*1.7,.6],[12,w*1.2,1]]){c.shadowColor=col;c.shadowBlur=b;c.strokeStyle=col;c.lineWidth=l;c.globalAlpha=a;draw(c);}c.globalAlpha=1;c.shadowBlur=0;c.strokeStyle=core;c.lineWidth=w*.5;draw(c);c.restore();}
function hotel(c,x,y,w,h,o){const r=rng(o.seed),base=y; // façade art déco en gradins
  c.fillStyle=lin(c,x,y-h,x,y,[[0,o.hi],[1,o.lo]]);c.fillRect(x,y-h,w,h);
  const t=w*.34,cx=x+w/2;c.fillRect(cx-t/2,y-h-w*.16,t,w*.2);c.fillRect(cx-t*.34,y-h-w*.27,t*.68,w*.2);
  c.fillStyle=o.fin;for(const k of[-1,0,1])c.fillRect(cx+k*t*.2-t*.045,y-h-w*.3,t*.09,h*.97);
  const rows=o.rows,rh=(h*.8)/rows;
  for(let i=0;i<rows;i++){const wy=y-h+h*.07+i*rh;for(const s of[0,1])for(let k=0;k<2;k++){const ww=w*.12,wx=s?cx+t*.62+k*ww*1.25:cx-t*.62-ww-k*ww*1.25;c.fillStyle=r()<.68?'#FFD987':'#5B2A72';c.fillRect(wx,wy+rh*.2,ww,rh*.5);c.fillStyle='rgba(60,18,80,.35)';c.fillRect(wx+ww*.46,wy+rh*.2,ww*.08,rh*.5);}
    c.fillStyle=o.brow;c.fillRect(x-w*.02,wy+rh*.1,w*.36,rh*.09);c.fillRect(x+w*.66,wy+rh*.1,w*.36,rh*.09);}
  c.fillStyle='#3A1650';c.fillRect(x+w*.08,y-h*.13,w*.84,h*.13);c.fillStyle='#FFC46B';for(let k=0;k<5;k++)c.fillRect(x+w*(.12+k*.16),y-h*.1,w*.11,h*.1);
  c.fillStyle=o.brow;c.fillRect(x-w*.03,y-h*.16,w*1.06,h*.035);
  glow(c,k=>{k.beginPath();k.moveTo(x,y-h);k.lineTo(cx-t/2,y-h);k.lineTo(cx-t/2,y-h-w*.16);k.lineTo(cx-t*.34,y-h-w*.16);k.lineTo(cx-t*.34,y-h-w*.27);k.lineTo(cx+t*.34,y-h-w*.27);k.lineTo(cx+t*.34,y-h-w*.16);k.lineTo(cx+t/2,y-h-w*.16);k.lineTo(cx+t/2,y-h);k.lineTo(x+w,y-h);k.stroke();k.beginPath();k.moveTo(x-w*.03,y-h*.17);k.lineTo(x+w*1.03,y-h*.17);k.stroke();},o.neon,'#FFF4FB',w*.018);}
function flamingo(c,x,y,s,flip){c.save();c.translate(x,y);c.scale(flip?-s:s,s); // origine : aux pieds
  c.strokeStyle='#C2285F';c.lineWidth=7;c.lineCap='round';c.lineJoin='round';c.beginPath();c.moveTo(6,0);c.lineTo(2,-92);c.lineTo(8,-190);c.stroke();c.beginPath();c.moveTo(30,-186);c.lineTo(64,-112);c.lineTo(6,-96);c.stroke();c.beginPath();c.moveTo(-16,0);c.lineTo(22,0);c.stroke();
  c.fillStyle=lin(c,0,-330,0,-170,[[0,'#FF9AAE'],[.5,'#FF5F8F'],[1,'#D92C72']]);c.beginPath();c.moveTo(-62,-262);c.bezierCurveTo(-40,-322,50,-326,96,-268);c.bezierCurveTo(118,-240,140,-222,158,-214);c.bezierCurveTo(118,-196,84,-178,34,-176);c.bezierCurveTo(-26,-174,-76,-206,-62,-262);c.fill();
  c.lineWidth=25;c.strokeStyle=lin(c,0,-470,0,-240,[[0,'#FFA6B4'],[1,'#FF6A95']]);c.beginPath();c.moveTo(-46,-246);c.bezierCurveTo(-128,-292,-20,-362,-52,-418);c.bezierCurveTo(-64,-442,-92,-446,-110,-430);c.stroke();
  c.fillStyle='#FFA6B4';c.beginPath();c.ellipse(-112,-428,25,20,-.5,0,7);c.fill();c.fillStyle='#FFE9DA';c.beginPath();c.moveTo(-126,-440);c.quadraticCurveTo(-166,-432,-160,-392);c.quadraticCurveTo(-142,-398,-120,-412);c.fill();c.fillStyle='#35103F';c.beginPath();c.moveTo(-157,-414);c.quadraticCurveTo(-166,-396,-154,-380);c.quadraticCurveTo(-144,-390,-140,-404);c.fill();c.beginPath();c.arc(-114,-433,4.5,0,7);c.fill();
  for(const[a,b,k]of[[-14,-272,'#FFB3BF'],[14,-252,'#F7477F'],[40,-236,'#E0306F']]){c.fillStyle=k;c.beginPath();c.moveTo(a-22,b);c.bezierCurveTo(a+20,b-34,a+76,b-12,a+116-a*.5,b+34-(b+236)*-.1);c.bezierCurveTo(a+56,b+34,a+4,b+32,a-22,b);c.fill();}
  c.restore();}
function car(c,x,y,s){c.save();c.translate(x,y);c.scale(s,s); // coupé décapotable sans marque, vu de côté ; origine : sol, au centre
  c.fillStyle='rgba(30,6,50,.55)';c.beginPath();c.ellipse(0,2,300,15,0,0,7);c.fill();
  c.fillStyle='#2A0D42';c.beginPath();c.moveTo(-96,-92);c.lineTo(-34,-96);c.lineTo(-10,-124);c.lineTo(10,-124);c.lineTo(16,-94);c.lineTo(112,-92);c.lineTo(112,-80);c.lineTo(-96,-80);c.fill(); // sièges
  c.strokeStyle='#F9D7E6';c.lineWidth=6;c.lineCap='round';c.beginPath();c.moveTo(-112,-92);c.lineTo(-52,-140);c.stroke();c.fillStyle='rgba(120,230,235,.45)';c.beginPath();c.moveTo(-112,-92);c.lineTo(-52,-140);c.lineTo(-58,-92);c.fill();
  c.fillStyle=lin(c,0,-100,0,-14,[[0,'#FFFFFF'],[.42,'#FFD3E2'],[.5,'#F58CB4'],[1,'#B23A86']]);c.beginPath();c.moveTo(-286,-40);c.bezierCurveTo(-284,-66,-250,-76,-118,-94);c.lineTo(120,-96);c.bezierCurveTo(200,-98,262,-96,276,-84);c.bezierCurveTo(288,-70,286,-40,280,-28);c.lineTo(-272,-24);c.quadraticCurveTo(-288,-26,-286,-40);c.fill();
  c.strokeStyle='#35E0DC';c.lineWidth=5;c.beginPath();c.moveTo(-270,-46);c.lineTo(278,-52);c.stroke();c.strokeStyle='rgba(90,20,90,.5)';c.lineWidth=3;c.beginPath();c.moveTo(-64,-90);c.lineTo(-70,-32);c.moveTo(70,-92);c.lineTo(64,-32);c.stroke();
  c.fillStyle='#FFE27A';c.fillRect(-276,-62,26,11);c.fillStyle='#FF2C55';c.fillRect(262,-76,18,13);
  for(const k of[-178,182]){c.fillStyle='#1B0830';c.beginPath();c.arc(k,-34,43,0,7);c.fill();c.fillStyle='#14061F';c.beginPath();c.arc(k,-32,36,0,7);c.fill();c.fillStyle='#F4DDEA';c.beginPath();c.arc(k,-32,22,0,7);c.fill();c.strokeStyle='#8E4C86';c.lineWidth=4;for(let i=0;i<5;i++){const a=i*Math.PI*.4;c.beginPath();c.moveTo(k,-32);c.lineTo(k+Math.cos(a)*20,-32+Math.sin(a)*20);c.stroke();}}
  c.restore();}
const SHOTS=[{x:800,y:925,w:1240,h:930,t:-2.2},{x:800,y:1905,w:1240,h:930,t:1.9}];
function sky(c,w,h,hz){const r=rng(11);
  c.fillStyle=lin(c,0,0,0,hz,[[0,'#24104F'],[.16,'#4A1C79'],[.36,'#9A2C8C'],[.58,'#E8488A'],[.78,'#FF7F6B'],[.92,'#FFB562'],[1,'#FFE08C']]);c.fillRect(0,0,w,hz+4);
  for(let i=0;i<150;i++){const y=r()**1.7*hz*.3;c.fillStyle=`rgba(255,240,250,${.25+r()*.6})`;c.beginPath();c.arc(r()*w,y,1+r()*2.2,0,7);c.fill();}}
function card(c){const hz=2530;sky(c,W,H,hz);let r=rng(5);
  for(const[x,y,w,h,a,b]of[[-260,640,900,120,'#C23C97','#6E2385'],[1050,470,820,95,'#A2338F','#5A1F7C'],[900,1180,1000,150,'#FF7C9C','#C63A8C'],[-300,1520,1050,170,'#FF9A93','#DE4788'],[980,1800,900,140,'#FFB08A','#F0628A'],[-240,2130,900,130,'#FFC58C','#FF7D78'],[1000,2330,800,105,'#FFD796','#FF9470']])cloud(c,x,y,w,h,a,b,r);
  const sx=640;c.save();c.shadowColor='#FFE9A8';c.shadowBlur=140;c.fillStyle=lin(c,0,hz-190,0,hz,[[0,'#FFF6C9'],[1,'#FFC15E']]);c.beginPath();c.arc(sx,hz-20,185,Math.PI,0);c.lineTo(sx+185,hz);c.lineTo(sx-185,hz);c.fill();c.restore();
  c.fillStyle=lin(c,0,hz,0,hz+190,[[0,'#FF9D7E'],[.16,'#C0598F'],[.5,'#2C8FA8'],[1,'#12607F']]);c.fillRect(0,hz,W,200);
  for(let i=0;i<190;i++){const t=r(),y=hz+4+t*176,w=(24+r()*120)*(.5+t),x=i<110?sx+(r()-.5)*(330+t*260):r()*W;c.fillStyle=i<110?`rgba(255,228,150,${.35+r()*.5})`:`rgba(120,240,232,${.15+r()*.35})`;c.beginPath();c.ellipse(x,y,w/2,1.6+t*3,0,0,7);c.fill();}
  hotel(c,1000,2712,205,230,{seed:2,rows:4,hi:'#FFC7B0',lo:'#E8699A',fin:'#FFF0DC',brow:'#FFE7D2',neon:'#FF4FA3'});
  hotel(c,1410,2712,230,260,{seed:9,rows:4,hi:'#FFE1A8',lo:'#F08A86',fin:'#FFF7E2',brow:'#FFF0D0',neon:'#FF6AD0'});
  hotel(c,1196,2716,224,330,{seed:5,rows:6,hi:'#9CEBE2',lo:'#4D9DB8',fin:'#FFF3EA',brow:'#E9FFFB',neon:'#2FF0E4'});
  c.fillStyle=lin(c,0,2690,0,2752,[[0,'#FFD0A0'],[1,'#DB7A93']]);c.beginPath();c.moveTo(0,2704);c.bezierCurveTo(300,2680,700,2726,1000,2708);c.lineTo(W,2706);c.lineTo(W,2760);c.lineTo(0,2760);c.fill();
  c.fillStyle=lin(c,0,2748,0,H,[[0,'#6A2C83'],[.25,'#4A1D6B'],[1,'#220B41']]);c.fillRect(0,2748,W,H-2748);c.fillStyle='#F7A7BD';c.fillRect(0,2744,W,8);
  for(let i=-1;i<9;i++){c.fillStyle='#FFC46B';c.beginPath();c.moveTo(i*210+40,2848);c.lineTo(i*210+150,2848);c.lineTo(i*210+142,2858);c.lineTo(i*210+28,2858);c.fill();}
  for(const[x,k]of[[1100,'255,90,170'],[1308,'60,240,228'],[1520,'255,110,205']]){const g=c.createRadialGradient(x,2770,5,x,2790,130);g.addColorStop(0,`rgba(${k},.5)`);g.addColorStop(1,`rgba(${k},0)`);c.fillStyle=g;c.fillRect(x-130,2752,260,140);}
  // palmiers lointains
  const far={trunk:'#7A2A80',rim:'#FF9C8C',ring:'#54196A',back:'#6B2379',leaf:'#7F2B82',edge:'#A83B8A',sun:-1};palm(c,965,2712,978,2530,8,13,74,31,far);palm(c,330,2712,352,2486,-10,14,86,32,{...far,sun:1});
  // fenêtres : ombre, liseré crème, puis découpe
  for(const s of SHOTS){c.save();c.translate(s.x,s.y);c.rotate(s.t*Math.PI/180);c.save();c.shadowColor='rgba(30,4,56,.65)';c.shadowBlur=46;c.shadowOffsetY=20;c.fillStyle='#FFF6E6';c.beginPath();c.roundRect(-s.w/2-20,-s.h/2-20,s.w+40,s.h+40,12);c.fill();c.restore();
    c.globalCompositeOperation='destination-out';c.beginPath();c.roundRect(-s.w/2,-s.h/2,s.w,s.h,5);c.fill();c.restore();}
  sign(c,752,262,272);
  flamingo(c,318,2746,.66,true);flamingo(c,462,2750,.5,false);car(c,830,2842,.9);
  const near={trunk:'#3A1157',rim:'#FF7FA0',ring:'#230738',back:'#2A0C48',leaf:'#3D1260',edge:'#B8387F',sun:-1};
  palm(c,1548,2960,1540,640,58,54,345,7,{...near,angles:[[205,.5],[176,.5],[-20,.5],[10,.5],[150,.22],[124,.1],[92,.06],[60,.1],[32,.22],[226,.34],[-46,.3]]});
  palm(c,58,2960,62,1452,-54,52,315,23,{...near,sun:1,angles:[[-22,.48],[8,.5],[200,.5],[172,.5],[34,.22],[62,.1],[92,.06],[122,.1],[150,.2],[-46,.3],[226,.3]]});
  r=rng(77);for(const[a,d,l]of[[-62,.1,300],[-38,.16,360],[-12,.2,340],[-86,.02,250]])frond(c,-30,-20,a*Math.PI/180,l,d,near.leaf,near.edge,r);
}
function sign(c,x,y,size,words='Ocean Drive',bar=1){c.save();c.translate(x,y);c.rotate(-.06);c.font=`${size}px Yell`;c.textAlign='center';c.textBaseline='middle';const s=k=>k.strokeText(words,0,0);
  c.fillStyle='rgba(38,8,70,.55)';c.fillText(words,9,13);
  for(const[b,l,a]of[[90,26,.35],[40,18,.55],[14,12,1]]){c.shadowColor='#FF2E93';c.shadowBlur=b;c.strokeStyle='#FF3D9A';c.lineWidth=l*size/300;c.lineJoin='round';c.globalAlpha=a;s(c);}
  c.globalAlpha=1;c.shadowBlur=18;c.fillStyle=lin(c,0,-size*.4,0,size*.4,[[0,'#FFF6D8'],[.5,'#FFD0DE'],[1,'#FF8FC0']]);c.fillText(words,0,0);c.restore();
  if(bar)glow(c,k=>{k.beginPath();k.moveTo(x-size*1.55,y+size*.52);k.quadraticCurveTo(x,y+size*.34,x+size*1.62,y+size*.3);k.stroke();},'#22E3DD','#E9FFFD',size*.03);}

function label(k){const w=900,h=1080;k.width=w;k.height=h;const c=k.getContext('2d'),hz=760;const r=rng(3);
  c.fillStyle=lin(c,0,0,0,hz,[[0,'#3B1568'],[.3,'#9A2C8C'],[.6,'#F0508A'],[.85,'#FF9562'],[1,'#FFD27E']]);c.fillRect(0,0,w,hz);
  c.fillStyle=lin(c,0,hz-300,0,hz,[[0,'#FFF6C9'],[1,'#FFC15E']]);c.beginPath();c.arc(450,hz-60,210,0,7);c.fill();
  c.fillStyle=lin(c,0,hz,0,h,[[0,'#FF9D7E'],[.2,'#B85593'],[.55,'#2C8FA8'],[1,'#12507A']]);c.fillRect(0,hz,w,h-hz);
  for(let i=0;i<60;i++){const t=r();c.fillStyle=`rgba(255,228,150,${.4+r()*.5})`;c.beginPath();c.ellipse(450+(r()-.5)*(360+t*260),hz+8+t*290,(30+r()*110)*(.5+t)/2,3+t*5,0,0,7);c.fill();}
  const t={trunk:'#3A1157',rim:'#FF7FA0',ring:'#230738',back:'#2A0C48',leaf:'#3D1260',edge:'#B8387F',sun:-1};palm(c,790,1120,770,660,36,48,250,7,t);palm(c,120,1120,140,740,-36,42,220,23,{...t,sun:1});
  c.textAlign='center';c.textBaseline='middle';c.fillStyle='#FFF3DC';c.font='74px Bar';c.letterSpacing='14px';c.fillText('IROLUMA',457,110);c.letterSpacing='0px';sign(c,400,300,270,'Ocean',0);sign(c,500,510,270,'Drive',0);}

if(typeof require==='function'&&typeof document==='undefined'){
  const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),out=process.argv[2];
  if(!out){console.error('Dossier de sortie attendu.');process.exit(1);}
  const font=f=>fs.readFileSync(path.join(__dirname,'../ui/src/commonMain/composeResources/font',f)).toString('base64');
  (async()=>{const b=await chromium.launch(),p=await b.newPage();
    await p.setContent(`<style>@font-face{font-family:Yell;src:url(data:font/ttf;base64,${font('yellowtail.ttf')})}@font-face{font-family:Bar;src:url(data:font/ttf;base64,${font('barlow_semibold.ttf')})}</style>`);
    await p.addScriptTag({content:fs.readFileSync(__filename,'utf8').replace(/^#!.*/,'')});
    const made=await p.evaluate(async()=>{await document.fonts.load('40px Yell');await document.fonts.load('40px Bar');const k=document.createElement('canvas'),l=document.createElement('canvas');k.width=W;k.height=H;card(k.getContext('2d'));label(l);return[k,l].map(c=>c.toDataURL('image/png'));});
    fs.mkdirSync(out,{recursive:true});made.forEach((u,i)=>fs.writeFileSync(path.join(out,['carte.png','etiquette.png'][i]),Buffer.from(u.split(',')[1],'base64')));await b.close();})();
}
