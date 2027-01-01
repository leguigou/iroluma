#!/usr/bin/env node
/* Dessin original du cadre remis aux bêta-testeurs : photos déchirées posées de travers sur du cuir, objectif et grue de papier qui dépassent. Quatre cuirs, un par période.
 *   node tools/gen_beta_frame.js        écrit les images et les quatre modèles « beta-… » dans site/assets/modeles
 * Les mots ne sont pas dans l'image : l'éditeur les peint, dans chaque langue. */
const fs=require('fs'),path=require('path'),crypto=require('crypto'),{chromium}=require('playwright');
const ROOT=path.join(__dirname,'..'),OUT=path.join(ROOT,'site/assets/modeles');
const asset=(f,t)=>`data:${t};base64,`+fs.readFileSync(path.join(ROOT,'site/assets',f)).toString('base64');
const W=1600,H=2900;
/** Fenêtres des photos, un peu de travers : quatre coins chacune, puis un bord déchiré. */
const PRINTS=[[[172,506],[1444,436],[1416,1404],[140,1440]],[[190,1562],[1460,1626],[1420,2424],[152,2470]]];
const LEATHERS=[['noir','Cuir noir','#1b1a1a'],['bordeaux','Cuir bordeaux','#5a1218'],['vert','Cuir vert anglais','#12382b'],['bleu','Cuir bleu nuit','#14284a']];
const logo=fs.readFileSync(path.join(ROOT,'site/assets/logo.svg'),'utf8').match(/<path[^>]*>/g);
const screw=(x,y,a,r=25)=>`<g transform="translate(${x} ${y})"><circle r="${r+4}" fill="#1a1206" opacity=".55" cy="3"/><circle r="${r}" fill="url(#screw)"/><circle r="${r-2}" fill="none" stroke="#fff3cf" stroke-opacity=".55" stroke-width="2"/><g transform="rotate(${a})"><rect x="${-r+4}" y="-4" width="${2*r-8}" height="8" rx="2" fill="#2b1d08"/><rect x="${-r+4}" y="4" width="${2*r-8}" height="2" fill="#fff0c4" opacity=".7"/></g></g>`;
const plate=(x,y,w,h)=>`<g filter="url(#drop)"><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="22" fill="url(#brass)"/></g><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="22" fill="url(#brushed)" style="mix-blend-mode:soft-light" opacity=".95"/><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="22" fill="url(#sheen)"/><rect x="${x+2}" y="${y+2}" width="${w-4}" height="${h-4}" rx="20" fill="none" stroke="#fff3cf" stroke-opacity=".75" stroke-width="3"/><rect x="${x+14}" y="${y+14}" width="${w-28}" height="${h-28}" rx="12" fill="none" stroke="#3a290c" stroke-opacity=".7" stroke-width="3"/><rect x="${x+16}" y="${y+17}" width="${w-32}" height="${h-32}" rx="11" fill="none" stroke="#fff3cf" stroke-opacity=".45" stroke-width="2"/>`;
const rng=s=>()=>((s=Math.imul(s^s>>>15,1|s)+0x6D2B79F5|0),((s^s>>>14)>>>0)/4294967296);
/** Contour déchiré d'un quadrilatère, écarté de [out] points vers l'extérieur : de longues vagues, des dents, et quelques accrocs. */
function torn(quad,out,seed,rough=1){const r=rng(seed),pts=[],cx=quad.reduce((a,p)=>a+p[0],0)/4,cy=quad.reduce((a,p)=>a+p[1],0)/4;
  const wave=()=>{const k=[...Array(7)].map(()=>[r()*6.28,.6+r()*.8]);return d=>Math.sin(d/118+k[0][0])*7*k[0][1]+Math.sin(d/47+k[1][0])*4*k[1][1]+Math.sin(d/19+k[2][0])*2.4*k[2][1]};
  for(let e=0;e<4;e++){const[a,b]=[quad[e],quad[(e+1)%4]],L=Math.hypot(b[0]-a[0],b[1]-a[1]),dx=(b[0]-a[0])/L,dy=(b[1]-a[1])/L;let nx=dy,ny=-dx;if((a[0]+b[0])/2*nx+(a[1]+b[1])/2*ny<cx*nx+cy*ny){nx=-nx;ny=-ny}
    const w=wave(),O=i=>Array.isArray(out)?out[(i+4)%4]:out,o=O(e),nicks=[...Array(4)].map(()=>[L*(.08+r()*.84),14+r()*22,6+r()*12]);
    for(let d=-O(e-1);d<L+O(e+1);d+=6+r()*7){const n=nicks.reduce((t,[at,wide,deep])=>t-deep*Math.max(0,1-Math.abs(d-at)/wide),0),k=o+(w(d)+(r()-.5)*5+n)*rough;pts.push([a[0]+dx*d+nx*k,a[1]+dy*d+ny*k])}}
  return'M'+pts.map(q=>q.map(v=>v.toFixed(1)).join(' ')).join('L')+'Z'}
/** Tirage sur papier : la déchirure laisse voir l'épaisseur claire du papier, plus large en bas. */
function print(quad,i){const hole=torn(quad,0,31+i*7),edge=torn(quad,[30,34,i?104:46,34],77+i*13,1.25),mid=torn(quad,[13,15,18,14],53+i*5);
  return `<g filter="url(#drop)"><path fill-rule="evenodd" d="${edge}${hole}" fill="#efe5d0"/></g><path fill-rule="evenodd" d="${edge}${hole}" fill="url(#paper)"/><path fill-rule="evenodd" d="${mid}${hole}" fill="#fffaf0" opacity=".85"/><path d="${hole}" fill="none" stroke="#5b4630" stroke-opacity=".5" stroke-width="2"/><path d="${edge}" fill="none" stroke="#fffdf6" stroke-opacity=".7" stroke-width="2"/>`}
/** Objectif vu de face, posé à cheval sur les deux photos. */
function lens(cx,cy,R){const ring=(r,f,x='')=>`<circle r="${r}" fill="${f}" ${x}/>`,N=[...Array(96)].map((_,i)=>`<rect x="-3.4" y="${-R}" width="6.8" height="17" rx="2" transform="rotate(${i*3.75})"/>`).join('');
  return `<g transform="translate(${cx} ${cy})"><circle r="${R}" cy="16" cx="6" fill="#000" opacity=".6" filter="url(#soft)"/>${ring(R,'#15110c')}<g fill="url(#brassR)">${N}</g>${ring(R-17,'url(#brass)')}${ring(R-17,'none','stroke="#fff3cf" stroke-opacity=".8" stroke-width="2.5"')}${ring(R-46,'#0d0c0b','stroke="#3a290c" stroke-width="3"')}
  <path id="arc" d="M0 ${R-66}A${R-66} ${R-66} 0 1 1 .1 ${R-66}" fill="none"/><text font-size="24" letter-spacing="5" fill="#f0d285"><textPath href="#arc" startOffset="6%">IROLUMA   50 mm   1:1,4   検査済   Ø 52   IROLUMA   検査済</textPath></text>
  ${ring(R-84,'#050505','stroke="#6d5a33" stroke-width="2.5"')}${ring(R-96,'url(#glass)')}${ring(R-118,'none','stroke="#c9a4ff" stroke-opacity=".25" stroke-width="5"')}${ring(R-142,'url(#iris)')}
  <g fill="#fff"><path d="M${-R*.36} ${-R*.17}Q${-R*.3} ${-R*.37} ${-R*.08} ${-R*.43}L${-R*.05} ${-R*.3}Q${-R*.2} ${-R*.26} ${-R*.24} ${-R*.13}Z" opacity=".62"/><ellipse cx="${R*.22}" cy="${R*.27}" rx="${R*.11}" ry="${R*.055}" transform="rotate(-42 ${R*.22} ${R*.27})" opacity=".3"/><circle cx="${R*.12}" cy="${R*.12}" r="${R*.028}" opacity=".5"/></g><circle cx="0" cy="${-R+31}" r="9" fill="#c8100e" stroke="#5a0a06" stroke-width="2"/></g>`}
/** Grue en papier plié, rouge du soleil : elle se pose sur le coin d'une photo. */
function crane(x,y,k){const f=(c,...p)=>`<path d="M${p.map(q=>q.join(' ')).join('L')}Z" fill="${c}"/>`;
  return `<g transform="translate(${x} ${y}) scale(${k})" filter="url(#drop)"><g stroke="#7a0b08" stroke-opacity=".35" stroke-width="1.2" stroke-linejoin="round">
  ${f('#a50d0b',[20,10],[96,-176],[60,34])}${f('#8f0a09',[96,-176],[60,34],[84,18])}
  ${f('#d8201a',[62,26],[176,-58],[92,44])}${f('#9c0c0a',[176,-58],[92,44],[74,40])}
  ${f('#c8160f',[-34,30],[-112,-70],[-6,44])}${f('#e63a2c',[-112,-70],[-34,30],[-52,22])}${f('#ef5240',[-112,-70],[-168,-34],[-100,-52])}${f('#a50d0b',[-112,-70],[-100,-52],[-118,-52])}
  ${f('#e2291f',[-38,26],[24,-10],[86,30],[24,78])}${f('#b3110d',[24,78],[86,30],[24,46])}
  ${f('#f2604c',[-22,26],[-66,-214],[24,6])}${f('#d8201a',[-66,-214],[24,6],[58,24])}${f('#c5150f',[24,6],[58,24],[26,44],[-22,26])}</g>
  <path d="M-66 -214L24 6M-34 30L-112 -70M62 26L176 -58" stroke="#ffb7a8" stroke-opacity=".55" stroke-width="1.6" fill="none"/></g>`}
function optics(cx,cy){ // coupe d'un objectif imaginaire, à la feuille d'or
  const L=(x,h,a,t,b)=>`<path d="M${x} ${-h}Q${x-a*2} 0 ${x} ${h}H${x+t}Q${x+t+b*2} 0 ${x+t} ${-h}Z"/>`;
  return `<g transform="translate(${cx} ${cy})" fill="#d9b566" fill-opacity=".12" stroke="url(#foil2)" stroke-width="4" stroke-linejoin="round">
  <g stroke-width="2.5" stroke-dasharray="18 7 4 7" fill="none"><path d="M-330 0H330"/></g>
  <g stroke-width="2" opacity=".75" fill="none"><path d="M-330 -78H-196L-92 -62L-8 -40L96 -62L150 -58L322 0L150 58L96 62L-8 40L-92 62L-196 78H-330"/></g>
  ${L(-214,112,17,26,-6)}${L(-150,98,18,44,0)}${L(-106,98,0,14,-20)}${L(28,74,-20,12,0)}${L(40,74,0,46,16)}${L(108,82,3,26,15)}
  <path d="M-10 -104V-34M-10 104V34" stroke-width="7"/>
  <g fill="none"><path d="M-252 -138H-200V-124H150V-108H196V-122H212M-252 138H-200V124H150V108H196V122H212M-252 -138V-112M-252 138V112"/><path d="M322 -96V96" stroke-width="5"/></g>
  <g stroke-width="2.5">${[...Array(13)].map((_,i)=>`<path d="M${-180+i*13} -138V-124M${-180+i*13} 138V124"/>`).join('')}</g></g>`;}
const engravedLogo=(x,y,k)=>`<g transform="translate(${x} ${y}) scale(${k})">${logo[0].replace('#F1F0EE','#fff4d2').replace('<path','<path opacity=".7" transform="translate(0 6)"')}${logo[0].replace('#F1F0EE','#2c1e08')}${logo[1].replace('<path','<path stroke="#5a0a06" stroke-width="5"')}</g>`;
/** Le mot du milieu manque : il est peint par l'éditeur. Les caractères disent « contrôlé », comme sur les appareils japonais. */
const sticker=(x,y)=>`<g transform="translate(${x} ${y}) rotate(-11)"><ellipse rx="196" ry="112" cy="7" cx="3" fill="#000" opacity=".5" filter="url(#soft)"/><ellipse rx="196" ry="112" fill="url(#gold)"/><ellipse rx="196" ry="112" fill="url(#sheen2)"/><ellipse rx="184" ry="100" fill="none" stroke="#5b3c06" stroke-width="3.5"/><ellipse rx="176" ry="92" fill="none" stroke="#5b3c06" stroke-width="1.6"/>
  <g text-anchor="middle" fill="#4a2f04"><text y="-46" font-size="28" letter-spacing="9" x="4">IROLUMA</text><text y="70" font-size="30" letter-spacing="12" font-family="WenQuanYi Zen Hei" stroke="#4a2f04" stroke-width="1.2" x="6">検査済</text></g></g>`;
const defs=leather=>`<defs>
 <pattern id="hide" width="760" height="760" patternUnits="userSpaceOnUse"><image href="${asset('boitier/leather_pebble.webp','image/webp')}" width="760" height="760"/></pattern>
 <pattern id="brushed" width="900" height="900" patternUnits="userSpaceOnUse"><image href="${asset('boitier/metal_brushed.webp','image/webp')}" width="900" height="900"/></pattern>
 <linearGradient id="brass" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#eccb7d"/><stop offset=".3" stop-color="#c8943a"/><stop offset=".52" stop-color="#f0d285"/><stop offset=".75" stop-color="#bb862e"/><stop offset="1" stop-color="#e2bb66"/></linearGradient>
 <linearGradient id="sheen" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".35"/><stop offset=".4" stop-color="#fff" stop-opacity="0"/><stop offset="1" stop-color="#2a1804" stop-opacity=".35"/></linearGradient>
 <linearGradient id="foil" gradientUnits="userSpaceOnUse" x1="200" y1="0" x2="1400" y2="0"><stop offset="0" stop-color="#b98b3c"/><stop offset=".35" stop-color="#f3dc9e"/><stop offset=".6" stop-color="#c79a48"/><stop offset=".85" stop-color="#f0d592"/><stop offset="1" stop-color="#b98b3c"/></linearGradient>
 <linearGradient id="foil2" gradientUnits="userSpaceOnUse" x1="-320" y1="-140" x2="320" y2="140"><stop offset="0" stop-color="#b98b3c"/><stop offset=".4" stop-color="#f6e2ab"/><stop offset=".65" stop-color="#c79a48"/><stop offset="1" stop-color="#f0d592"/></linearGradient>
 <radialGradient id="screw" cx=".38" cy=".3"><stop offset="0" stop-color="#fff0c4"/><stop offset=".5" stop-color="#cda352"/><stop offset="1" stop-color="#7d5a1c"/></radialGradient>
 <linearGradient id="gold" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffe9a6"/><stop offset=".3" stop-color="#e2b23f"/><stop offset=".5" stop-color="#fff3c4"/><stop offset=".72" stop-color="#d9a22c"/><stop offset="1" stop-color="#ffe08a"/></linearGradient>
 <radialGradient id="sheen2" cx=".3" cy=".15" r=".8"><stop offset="0" stop-color="#fff" stop-opacity=".5"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>
 <radialGradient id="vig" gradientUnits="userSpaceOnUse" cx="640" cy="500" r="2500"><stop offset="0" stop-color="#fff" stop-opacity=".13"/><stop offset=".35" stop-color="#000" stop-opacity=".02"/><stop offset="1" stop-color="#000" stop-opacity=".6"/></radialGradient>
 <filter id="drop" x="-10%" y="-20%" width="120%" height="150%"><feDropShadow dx="0" dy="9" stdDeviation="9" flood-opacity=".7"/></filter><filter id="soft"><feGaussianBlur stdDeviation="7"/></filter>
 <linearGradient id="paper" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fbf4e4"/><stop offset=".5" stop-color="#efe3ca"/><stop offset="1" stop-color="#e4d4b4"/></linearGradient>
 <linearGradient id="brassR" gradientUnits="userSpaceOnUse" x1="-200" y1="-200" x2="200" y2="200"><stop offset="0" stop-color="#f1d58e"/><stop offset=".5" stop-color="#9a6d22"/><stop offset="1" stop-color="#e2bb66"/></linearGradient>
 <radialGradient id="glass" cx=".4" cy=".34" r=".75"><stop offset="0" stop-color="#7d5bb8"/><stop offset=".28" stop-color="#2c3f8f"/><stop offset=".6" stop-color="#10163d"/><stop offset=".86" stop-color="#3b1a4d"/><stop offset="1" stop-color="#050509"/></radialGradient>
 <radialGradient id="iris" cx=".45" cy=".4"><stop offset="0" stop-color="#05050d"/><stop offset=".55" stop-color="#0b1030"/><stop offset="1" stop-color="#283a86" stop-opacity=".2"/></radialGradient>
 <clipPath id="c"><path clip-rule="evenodd" d="M0 0H${W}V${H}H0Z${PRINTS.map((q,i)=>torn(q,0,31+i*7)).join('')}"/></clipPath></defs>`;
const hide=(leather,w,h)=>`<rect width="${w}" height="${h}" fill="${leather}"/><rect width="${w}" height="${h}" fill="url(#hide)" style="mix-blend-mode:hard-light"/><rect width="${w}" height="${h}" fill="${leather}" opacity=".35"/>`;
const svg=(w,h,body)=>`<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}" font-family="Bar">${body}</svg>`;
const card=leather=>svg(W,H,`${defs(leather)}<g clip-path="url(#c)" style="isolation:isolate">${hide(leather,W,H)}<rect width="${W}" height="${H}" fill="url(#vig)"/></g>
 <g fill="none" stroke="url(#foil)"><rect x="36" y="36" width="${W-72}" height="${H-72}" rx="40" stroke-width="6"/><rect x="52" y="52" width="${W-104}" height="${H-104}" rx="28" stroke-width="2"/></g>
 ${plate(90,92,1420,292)}${screw(142,144,28)}${screw(1458,144,-50)}${screw(142,332,74)}${screw(1458,332,8)}${engravedLogo(420,134,.487)}
 <path d="M240 278H1360" stroke="#3a290c" stroke-width="3" opacity=".7"/><path d="M240 281H1360" stroke="#fff3cf" stroke-width="2" opacity=".6"/>
 ${PRINTS.map(print).join('')}${lens(212,1504,212)}${crane(1378,474,1.16)}
 ${plate(90,2568,760,246)}${screw(134,2612,40,19)}${screw(806,2612,-20,19)}${screw(134,2770,-65,19)}${screw(806,2770,15,19)}
 <g transform="translate(1186 2700) scale(.8)">${optics(0,0)}</g>${sticker(1330,2474)}`);
const label=leather=>svg(900,1080,`${defs(leather)}<g style="isolation:isolate">${hide(leather,900,1080)}</g><g fill="none" stroke="url(#foil)"><path d="M0 40H900M0 1040H900" stroke-width="10"/><path d="M0 62H900M0 1018H900" stroke-width="4"/></g>
 ${plate(70,190,760,620)}${screw(130,250,28)}${screw(770,250,-50)}${screw(130,750,74)}${screw(770,750,8)}${engravedLogo(190,300,.333)}
 <g text-anchor="middle" font-size="270" letter-spacing="26"><text x="463" y="686" fill="#fff4d2" opacity=".75">VIP</text><text x="463" y="680" fill="#2c1e08">VIP</text></g>
 <g transform="translate(450 920) scale(.9)">${optics(0,0)}</g>`);

const INK='#2C1E08',all=w=>({en:w});
const TEXTS=[
 {words:{en:'VIP BETA TESTER',fr:'BÊTA-TESTEUR VIP',es:'BETA TESTER VIP',it:'BETA TESTER VIP',de:'VIP-BETATESTER',ja:'VIPベータテスター'},x:800,y:324,w:900,h:42,engraved:true},
 {words:all('{periode}'),x:470,y:2664,w:600,h:58,engraved:true},{words:all('{annee}'),x:470,y:2752,w:220,h:36,engraved:true},
 {words:{en:'Thank you!',fr:'Merci !',es:'¡Gracias!',it:'Grazie!',de:'Danke!',ja:'ありがとう'},font:'Yellowtail',colour:'#B3110D',x:520,y:2478,w:470,h:112,tilt:-4,engraved:false},
 {words:{en:'TESTED',fr:'TESTÉ',es:'PROBADO',it:'TESTATO',de:'GETESTET',ja:'合格'},x:1331,y:2481,w:258,h:52,tilt:-11,colour:'#4A2F04',engraved:false},
].map(t=>({font:'Barlow',colour:INK,tilt:0,arc:0,...t}));
function model([id,title,leather],image,tag){const shipped=JSON.parse(fs.readFileSync(path.join(ROOT,'site/assets/pellicules.json'))).find(p=>p.id==='soleil-200');
 return {id:`beta-${id}`,title,doc:{from:'2020-01-01',until:'2099-12-31',showEnd:false,countdown:0,badge:false,audience:'beta',names:all('VIP {periode}'),speed:'',
  descriptions:{en:'For testers only. Thank you for your help.',fr:'Réservé aux testeurs. Merci pour votre aide.',es:'Solo para testers. Gracias por tu ayuda.',it:'Riservata ai tester. Grazie del tuo aiuto.',de:'Nur für Tester. Danke für deine Hilfe.',ja:'テスター限定。ご協力ありがとうございました。'},
  premium:false,dated:false,display:'CINE',sound:'REFLEX',frame:'',look:shipped.look,base:'soleil-200',
  cartridge:{base:leather.toUpperCase(),ink:'#F0D285',stripes:['#C8943A'],kind:'FILM',label:true,size:{w:450,h:540},images:all(tag),art:all(tag),texts:[]},
  cards:[{shape:'R4_3',width:W,height:H,cells:PRINTS.map(q=>{const[x,y]=[0,1].map(k=>Math.min(...q.map(c=>c[k]))-26),[X,Y]=[0,1].map(k=>Math.max(...q.map(c=>c[k]))+26);return{x,y,w:X-x,h:Y-y,r:0}}),shots:2,above:true,paper:leather.toUpperCase(),images:all(image),art:all(image),texts:TEXTS}]}};}

(async()=>{const b=await chromium.launch(),p=await b.newPage();
 const draw=async(markup,w,h,q,k=1)=>{await p.setViewportSize({width:w,height:h});await p.setContent(`<style>@font-face{font-family:Bar;src:url(${asset('barlow.ttf','font/ttf')})}body{margin:0}svg{display:block}</style>${markup}`);await p.evaluate(()=>document.fonts.load('40px Bar'));await p.waitForTimeout(200);
  const png=(await p.screenshot({omitBackground:true})).toString('base64');
  const url=await p.evaluate(async([png,w,h,q])=>{const i=new Image();i.src='data:image/png;base64,'+png;await i.decode();const c=document.createElement('canvas');c.width=w;c.height=h;const g=c.getContext('2d');g.imageSmoothingQuality='high';g.drawImage(i,0,0,w,h);return c.toDataURL('image/webp',q);},[png,Math.round(w*k),Math.round(h*k),q]);
  const data=Buffer.from(url.split(',')[1],'base64'),name=crypto.createHash('sha256').update(data).digest('hex')+'.webp';fs.writeFileSync(path.join(OUT,name),data);return name;};
 const file=path.join(OUT,'index.json'),kept=JSON.parse(fs.readFileSync(file)).filter(m=>!m.id.startsWith('beta-')),made=[];
 for(const l of LEATHERS)made.push(model(l,await draw(card(l[2]),W,H,.9),await draw(label(l[2]),900,1080,.92,.5)));
 fs.writeFileSync(file,JSON.stringify([...kept,...made]));await b.close();
 console.log(made.map(m=>m.id).join(' '),'— images orphelines à retirer :',fs.readdirSync(OUT).filter(f=>f.endsWith('.webp')&&!fs.readFileSync(file,'utf8').includes(f)).join(' ')||'aucune');})();
