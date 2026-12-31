import {decode,xml,rtf} from './text.js';
import {H,odf,fb2,epub,pptx,clean} from './office.js';
const Q=new URLSearchParams(location.search),name=Q.get('name')||'',key='pos:'+(Q.get('key')||name),V=document.getElementById('v'),PG=document.getElementById('pg'),TOC=document.getElementById('toc'),root=document.documentElement;
const get=k=>{try{return localStorage.getItem(k)}catch(_){return null}},put=(k,v)=>{try{localStorage.setItem(k,v)}catch(_){}};
const ext=(name.toLowerCase().replace(/\.(zip)$/,m=>/\.fb2\.zip$/i.test(name)?'':m).match(/\.([a-z0-9]+)$/)||[])[1]||'';
let mode='flow',pages=null,outline=null,fs=+get('fs')||18,zoom=1,ready=false;
const theme=t=>{root.dataset.t=t;put('theme',t)};theme(get('theme')||(matchMedia('(prefers-color-scheme:dark)').matches?'dark':'light'));root.style.setProperty('--fs',fs+'px');
const say=t=>{V.replaceChildren(H('p',{class:'msg'},t))};
const flow=(n,c='')=>{mode='flow';n.classList.add('flow');if(c)n.classList.add(c);V.replaceChildren(n)};
// --- paged documents ---
function paged(sizes,render,text){
 mode='paged';const box=H('div',{class:'pages'});pages={n:sizes.length,text,el:[]};
 sizes.forEach((s,i)=>{const d=H('div',{class:'p'});d.style.aspectRatio=s[0]+'/'+s[1];d.dataset.i=i;box.append(d);pages.el.push(d)});
 const live=new Map(),want=new Set();let busy=0;
 const pump=async()=>{if(busy)return;busy=1;while(want.size){const mid=cur();const i=[...want].sort((a,b)=>Math.abs(a-mid)-Math.abs(b-mid))[0];want.delete(i);if(live.has(i))continue;
   try{const w=Math.min(2600,Math.round(box.clientWidth*devicePixelRatio*1.4));const c=await render(i,w);if(c.ratio)pages.el[i].style.aspectRatio=c.ratio;pages.el[i].replaceChildren(c.el);live.set(i,c)}catch(e){pages.el[i].textContent='Страница '+(i+1)+': '+(e.message||e)}
   for(const[k,c]of live)if(live.size>9&&Math.abs(k-cur())>4){pages.el[k].replaceChildren();if(c.el.width){c.el.width=c.el.height=0}live.delete(k)}}busy=0};
 const io=new IntersectionObserver(es=>{for(const e of es){const i=+e.target.dataset.i;if(e.isIntersecting){if(!live.has(i))want.add(i)}else want.delete(i)}pump()},{rootMargin:'80% 0px'});
 pages.redo=()=>{for(const[k]of live){live.delete(k);want.add(k)}pump()};
 V.replaceChildren(box);pages.el.forEach(e=>io.observe(e));PG.hidden=false;upd()}
function cur(){const y=innerHeight/3;const E=pages.el;let a=0,b=E.length-1;while(a<b){const m=(a+b+1)>>1;E[m].getBoundingClientRect().top<=y?a=m:b=m-1}return a}
const upd=()=>{if(pages)PG.textContent=(cur()+1)+' / '+pages.n};
const goPage=i=>{pages.el[Math.max(0,Math.min(pages.n-1,i))].scrollIntoView();upd()};
PG.onclick=()=>{const n=parseInt(prompt('Перейти на страницу (1–'+pages.n+')',cur()+1));if(n)goPage(n-1)};
const canvas=(w,h)=>{const c=document.createElement('canvas');c.width=w;c.height=h;return c};
async function pdf(buf){
 const L=await import('pdfjs-dist/legacy/build/pdf.mjs');L.GlobalWorkerOptions.workerSrc='pdf.worker.mjs';
 const t=L.getDocument({data:buf,isEvalSupported:false,enableXfa:false,cMapUrl:new URL('cmaps/',location.href).href,cMapPacked:true,standardFontDataUrl:new URL('fonts/',location.href).href});
 t.onPassword=(f,r)=>{const p=prompt(r===2?'Пароль не подошёл, попробуй ещё раз':'Документ с паролем. Введи пароль:');if(p==null){t.destroy();say('Нужен пароль от документа')}else f(p)};
 const d=await t.promise,p1=(await d.getPage(1)).getViewport({scale:1}),sz=[];for(let i=0;i<d.numPages;i++)sz.push([p1.width,p1.height]);
 if(d.numPages<=400)for(let i=0;i<d.numPages;i++){const v=(await d.getPage(i+1)).getViewport({scale:1});sz[i]=[v.width,v.height]}
 outline=async()=>{const o=[],w=(a,l)=>{for(const x of a||[]){o.push({t:x.title,l,go:async()=>{let q=x.dest;if(typeof q==='string')q=await d.getDestination(q);if(q&&q[0]!=null)goPage(typeof q[0]==='number'?q[0]:await d.getPageIndex(q[0]))}});w(x.items,l+1)}};w(await d.getOutline(),0);return o};
 paged(sz,async(i,w)=>{const p=await d.getPage(i+1),v0=p.getViewport({scale:1}),v=p.getViewport({scale:Math.min(w/v0.width,Math.sqrt(16e6/(v0.width*v0.height)))}),c=canvas(Math.floor(v.width),Math.floor(v.height));await p.render({canvasContext:c.getContext('2d'),viewport:v}).promise;p.cleanup();return{el:c,ratio:v0.width+'/'+v0.height}},
  async i=>(await(await d.getPage(i+1)).getTextContent()).items.map(x=>x.str+(x.hasEOL?' ':'')).join(''))}
async function djvu(buf){
 const w=new Worker('djvu-worker.js',{type:'module'}),cb={};let id=0;w.onmessage=e=>{const c=cb[e.data.id];delete cb[e.data.id];e.data.e?c[1](Error(e.data.e)):c[0](e.data.r)};w.onerror=e=>{for(const k in cb)cb[k][1](Error(e.message||'DjVu'))};
 const call=(op,a,tr=[])=>new Promise((y,n)=>{cb[++id]=[y,n];w.postMessage({id,op,a},tr)});
 paged(await call('open',[buf],[buf]),async(i,W)=>{const b=await call('render',[i,W]),c=canvas(b.width,b.height);c.getContext('2d').drawImage(b,0,0);b.close();return{el:c}},i=>call('text',[i]))}
const natural=(a,b)=>a.localeCompare(b,undefined,{numeric:true});
async function images(list){paged(list.map(()=>[2,3]),async i=>{const u=URL.createObjectURL(await list[i]()),im=new Image;im.src=u;await im.decode();URL.revokeObjectURL(u);return{el:im,ratio:im.naturalWidth+'/'+im.naturalHeight}})}
async function sheet(u8,csv){
 const X=await import('@e965/xlsx');const cp=await import('@e965/xlsx/dist/cpexcel.full.mjs').catch(()=>null);if(cp)X.set_cptable(cp);
 const wb=csv!=null?X.read(csv,{type:'string',raw:true}):X.read(u8,{type:'array',cellDates:true});
 mode='sheet';const tabs=H('div',{class:'tabs'}),box=H('div',{class:'sheet'});V.replaceChildren(tabs,box);tabs.hidden=wb.SheetNames.length<2;
 const show=n=>{for(const b of tabs.children)b.setAttribute('aria-pressed',b.textContent===n);const s=wb.Sheets[n];box.replaceChildren();if(!s||!s['!ref']){box.append(H('p',{class:'msg'},'Пустой лист'));return}
  const r=X.utils.decode_range(s['!ref']),C1=Math.min(r.e.c,r.s.c+199),T=H('table'),mg={},sk=new Set;for(const m of s['!merges']||[]){if((m.e.r-m.s.r)*(m.e.c-m.s.c)>1e5)continue;mg[m.s.r+','+m.s.c]=m;for(let a=m.s.r;a<=m.e.r;a++)for(let b=m.s.c;b<=m.e.c;b++)if(a!==m.s.r||b!==m.s.c)sk.add(a+','+b)}
  const h=H('tr',{},H('th'));for(let c=r.s.c;c<=C1;c++)h.append(H('th',{},X.utils.encode_col(c)));T.append(h);let R=r.s.r;const more=H('button',{class:'more'},'Показать ещё строки');
  const add=()=>{const E=Math.min(r.e.r,R+499),f=document.createDocumentFragment();for(;R<=E;R++){const tr=H('tr',{},H('th',{},String(R+1)));for(let c=r.s.c;c<=C1;c++){const k=R+','+c;if(sk.has(k))continue;const q=s[X.utils.encode_cell({r:R,c})],m=mg[k];tr.append(H('td',{class:q&&q.t==='n'?'n':null,colspan:m?m.e.c-m.s.c+1:null,rowspan:m?m.e.r-m.s.r+1:null},q?(q.w??X.utils.format_cell(q)??''):''))}f.append(tr)}T.append(f);more.hidden=R>r.e.r};
  add();more.onclick=add;box.append(T,more)};
 for(const n of wb.SheetNames){const b=H('button',{},n);b.onclick=()=>show(n);tabs.append(b)}show(wb.SheetNames[0])}
async function docx(buf){
 const D=await import('docx-preview');const b=H('div');mode='docx';V.replaceChildren(b);await D.renderAsync(buf,b,null,{useBase64URL:true,breakPages:true,ignoreLastRenderedPageBreak:false,renderAltChunks:false});fit()}
const fit=()=>{const w=V.querySelector('.docx-wrapper');if(!w)return;const s=[...w.querySelectorAll('section.docx')];const m=Math.max(...s.map(x=>x.offsetWidth),1);w.style.zoom=innerWidth/m*zoom};
async function doc(u8){
 const bm=await import('buffer'),Buffer=bm.Buffer||bm.default.Buffer;const W=(await import('word-extractor')).default,d=await new W().extract(Buffer.from(u8)),r=H('div');
 const add=t=>{for(const l of(t||'').split(/\r?\n/)){r.append(H('p',{},l||H('br')))}};add(d.getBody());const n=d.getFootnotes();if(n&&n.trim()){r.append(H('hr'));add(n)}
 if(!r.textContent.trim())throw Error('В документе нет текста');flow(r)}
async function ppt(u8){
 const X=await import('@e965/xlsx'),c=X.CFB.read(u8,{type:'array'}),f=X.CFB.find(c,'PowerPoint Document');if(!f)throw Error('Неизвестный старый формат Office');
 const b=Uint8Array.from(f.content),dv=new DataView(b.buffer),r=H('div');let n=0,sl;
 const w=(p,e,on)=>{while(p+8<=e){const v=dv.getUint16(p,true),t=dv.getUint16(p+2,true),l=dv.getUint32(p+4,true),q=p+8,z=Math.min(e,q+l);
  const o=on||t===1006;if(t===1006){sl=H('section',{},H('h2',{},'Слайд '+(++n)));r.append(sl)}
  if((v&15)===15){if(t!==1016&&t!==1008)w(q,z,o)}else if(o&&sl&&(t===4000||t===4008)){const s=new TextDecoder(t===4000?'utf-16le':'windows-1252').decode(b.subarray(q,z));for(const y of s.split(/[\r\x0b]/))sl.append(H('p',{},y))}
  p=q+l}};w(0,b.length,false);
 if(r.querySelectorAll('p').length<1){const lst=[];const g=(p,e)=>{while(p+8<=e){const v=dv.getUint16(p,true),t=dv.getUint16(p+2,true),l=dv.getUint32(p+4,true),q=p+8,z=Math.min(e,q+l);if((v&15)===15){if(t!==1016)g(q,z)}else if(t===4000||t===4008)lst.push(new TextDecoder(t===4000?'utf-16le':'windows-1252').decode(b.subarray(q,z)));p=q+l}};g(0,b.length);r.replaceChildren(...lst.flatMap(s=>s.split(/[\r\x0b]/)).map(y=>H('p',{},y)))}
 flow(r)}
async function mobi(buf){
 const{MOBI}=await import('foliate-js/mobi.js'),{unzlibSync}=await import('foliate-js/vendor/fflate.js');
 const b=await new MOBI({unzlib:unzlibSync}).open(new Blob([buf])),r=H('div');
 for(const s of b.sections){if(s.linear==='no')continue;const u=await s.load(),t=await(await fetch(u)).text(),d=new DOMParser().parseFromString(t,'text/html');const c=H('section',{class:'sec'});c.append(...clean(d.body).childNodes);for(const a of c.querySelectorAll('a[href]'))if(!/^https?:/.test(a.getAttribute('href')))a.removeAttribute('href');r.append(c)}
 if(!r.textContent.trim())throw Error('Книга пустая или закрыта защитой DRM');flow(r)}
async function open(){
 const rs=await fetch('/doc');if(!rs.ok)throw Error('Файл недоступен. Возможно, его переместили или доступ закончился');
 const buf=await rs.arrayBuffer(),u=new Uint8Array(buf);if(!u.length)throw Error('Файл пустой');
 const s4=String.fromCharCode(...u.subarray(0,8)),hd=new TextDecoder('latin1').decode(u.subarray(0,1024));
 if(hd.includes('%PDF-'))return pdf(buf);if(s4.startsWith('AT&TFORM'))return djvu(buf);if(s4.startsWith('{\\rtf'))return flow(rtf(u));
 if(/^(BOOKMOBI|TEXtREAd)/.test(String.fromCharCode(...u.subarray(60,68))))return mobi(buf);
 if(u[0]===0xD0&&u[1]===0xCF&&u[2]===0x11){const X=await import('@e965/xlsx'),c=X.CFB.read(u,{type:'array'}),h=n=>X.CFB.find(c,n);
  if(h('EncryptedPackage'))throw Error('Документ Office закрыт паролем');if(h('WordDocument'))return doc(u);if(h('PowerPoint Document'))return ppt(u);return sheet(u)}
 if(s4.startsWith('PK')){const Z=(await import('jszip')).default,z=await Z.loadAsync(buf),f=n=>z.file(n);
  if(f('word/document.xml')||f(/^word\/document\d*\.xml$/).length)return docx(buf);if(f('xl/workbook.xml')||f('xl/workbook.bin'))return sheet(u);
  if(f('ppt/presentation.xml')){const s=await pptx(z);mode='slides';const b=H('div',{class:'slides'},s);b.style.paddingBottom='80px';V.replaceChildren(b);return}
  if(f(/^META-INF\/container\.xml$/i).length)return flow(await epub(z));
  if(f('content.xml')){const m=f('mimetype')?await f('mimetype').async('string'):'';return/spreadsheet/.test(m)||/^(ods|ots)$/.test(ext)?sheet(u):flow(await odf(z))}
  const fb=f(/\.fb2$/i)[0];if(fb)return flow(await fb2(xml(await fb.async('uint8array'))));
  const im=f(/\.(jpe?g|png|webp|gif|bmp|avif)$/i).filter(x=>!/__MACOSX/.test(x.name)).sort((a,b)=>natural(a.name,b.name));if(im.length)return images(im.map(x=>()=>x.async('blob')));
  const ls=[];z.forEach((p,e)=>e.dir||ls.push(H('p',{},p)));return flow(H('div',{},H('h2',{},'Содержимое архива'),ls))}
 if(s4.startsWith('Rar!')||s4.startsWith('7z'))throw Error('Архивы RAR и 7z пока вне списка форматов');
 if(/^(jpe?g|png|gif|webp|bmp|avif|heic|ico)$/.test(ext)||hd.startsWith('\x89PNG')||hd.startsWith('\xff\xd8\xff')||hd.startsWith('GIF8'))return images([async()=>new Blob([buf])]);
 if(/^svg$/.test(ext))return images([async()=>new Blob([buf],{type:'image/svg+xml'})]);
 if(ext==='fb2'||/<FictionBook/i.test(hd)||/<\0F\0i\0c\0t/.test(hd))return flow(await fb2(xml(u)));
 if(/^(csv|tsv)$/.test(ext))return sheet(null,decode(u));
 const enc=hd.match(/<meta[^>]+charset\s*=\s*["']?([\w-]+)/i);
 if(/^(x?html?|mht)$/.test(ext)||/^\s*(<!doctype html|<html)/i.test(hd)){const d=new DOMParser().parseFromString(decode(u,enc&&enc[1]),'text/html'),r=H('div');for(const i of d.querySelectorAll('img'))if(!/^data:/.test(i.getAttribute('src')||''))i.remove();r.append(...clean(d.body).childNodes);return flow(r)}
 const zeros=u.subarray(0,4000).filter(x=>!x).length;if(zeros>40&&!(u[0]>=0xFE&&u[1]>=0xFE)&&zeros<u.length*.6)throw Error('Этот формат Полка пока не знает'+(ext?': .'+ext:''));
 let t=decode(u);const mono=/^(json|xml|js|java|py|c|cpp|h|css|sh|log|ini|yml|yaml|kt|ts|sql|ino|gradle|properties)$/.test(ext);if(ext==='md')return flow(md(t));
 const r=H('div',{class:mono?'mono':null}),L=t.split(/\r\n|\n|\r/);for(let i=0;i<L.length;i+=200)r.append(H('div',{class:'plain sec'},L.slice(i,i+200).join('\n')));flow(r)}
function md(t){const r=H('div');let c=null,l=null,p=[];const inl=s=>{const o=[];let m,i=0;const re=/\*\*(.+?)\*\*|`([^`]+)`|\*([^*\s][^*]*)\*|\[([^\]]+)\]\((https?:[^)\s]+)\)/g;while((m=re.exec(s))){o.push(s.slice(i,m.index),m[1]?H('b',{},m[1]):m[2]?H('code',{},m[2]):m[3]?H('i',{},m[3]):H('a',{href:m[5]},m[4]));i=re.lastIndex}o.push(s.slice(i));return o};
 const fl=()=>{if(p.length)r.append(H('p',{},inl(p.join(' '))));p=[]};
 for(const x of t.split(/\r?\n/)){if(/^```/.test(x)){fl();if(c){r.append(H('pre',{class:'mono'},c.join('\n')));c=null}else c=[];continue}if(c){c.push(x);continue}
  let m;if((m=x.match(/^(#{1,6})\s+(.*)/))){fl();l=null;r.append(H('h'+m[1].length,{},inl(m[2])))}else if((m=x.match(/^\s*(?:[-*+]|(\d+)[.)])\s+(.*)/))){fl();const g=m[1]?'OL':'UL';if(!l||l.tagName!==g){l=H(g.toLowerCase());r.append(l)}l.append(H('li',{},inl(m[2])))}else if(!x.trim()){fl();l=null}else{l=null;p.push(x)}}
 fl();if(c)r.append(H('pre',{class:'mono'},c.join('\n')));return r}
// --- position ---
let tm;const save=()=>{if(!ready)return;const h=document.documentElement.scrollHeight;let v;if(pages){const i=cur(),b=pages.el[i].getBoundingClientRect();v='p'+(i-(b.top/b.height)).toFixed(3)}else v='r'+(scrollY/Math.max(1,h)).toFixed(6);put(key,v)};
addEventListener('scroll',()=>{upd();clearTimeout(tm);tm=setTimeout(save,300)},{passive:true});document.addEventListener('visibilitychange',save);
const pos=()=>pages?cur()+(-pages.el[cur()].getBoundingClientRect().top/pages.el[cur()].clientHeight):scrollY/document.documentElement.scrollHeight;
const setPos=p=>{if(pages){const i=Math.max(0,Math.min(pages.n-1,Math.floor(p))),e=pages.el[i];scrollTo(scrollX,e.getBoundingClientRect().top+scrollY+(p-i)*e.clientHeight)}else scrollTo(scrollX,p*document.documentElement.scrollHeight)};
function restore(){const v=get(key);if(v&&(v[0]==='p')===!!pages)setPos(parseFloat(v.slice(1))||0);upd();setTimeout(()=>ready=true,400)}
addEventListener('resize',()=>{if(mode==='docx')fit()});
// --- called from the app bar ---
let sr={q:'',i:-1};
window.R={
 font(d){const p=pos();if(mode==='flow'||mode==='sheet'){fs=Math.max(12,Math.min(40,fs+2*d));put('fs',fs);root.style.setProperty('--fs',fs+'px')}else{zoom=Math.max(1,Math.min(4,zoom*(d>0?1.25:.8)));root.style.setProperty('--z',zoom);if(mode==='docx')fit();if(pages)pages.redo();if(mode==='slides')V.firstChild.style.width=100*zoom+'vw'}setPos(p)},
 theme(){const o=['light','sepia','dark'];theme(o[(o.indexOf(root.dataset.t)+1)%3])},
 paged:()=>!!(pages&&pages.text),
 async find(q,dir){q=q.toLowerCase().replace(/\s+/g,' ');if(!pages||!pages.text||!q)return;const st=sr.q===q?sr.i+dir:cur();sr.q=q;const run=sr.run={};PG.textContent='Ищу…';
  for(let k=0;k<pages.n;k++){const i=((st+dir*k)%pages.n+pages.n)%pages.n;let t='';try{t=(await pages.text(i)).toLowerCase().replace(/\s+/g,' ')}catch(_){}if(sr.run!==run)return;if(t.includes(q)){sr.i=i;goPage(i);const e=pages.el[i];e.classList.add('hit');setTimeout(()=>e.classList.remove('hit'),2500);return}}
  PG.textContent='Совпадений: 0';setTimeout(upd,2000)},
 async toc(){if(!TOC.hidden){TOC.hidden=true;return}let o=outline?await outline():[];if(!outline&&!pages)o=[...V.querySelectorAll('h1,h2,h3')].filter(h=>h.textContent.trim()).slice(0,3000).map(h=>({t:h.textContent.trim(),l:h.tagName[1]-1,go:()=>h.scrollIntoView()}));
  const c=H('button',{},o.length?'Закрыть оглавление':'В этом файле оглавление пустое. Закрыть');c.onclick=()=>TOC.hidden=true;TOC.replaceChildren(c,...o.map(x=>{const b=H('button',{style:'padding-left:'+(18+x.l*16)+'px'},x.t);b.onclick=()=>{TOC.hidden=true;x.go()};return b}));TOC.hidden=false;TOC.scrollTop=0},
 back(){if(!TOC.hidden){TOC.hidden=true;return true}return false}};
open().then(()=>{document.body.dataset.ok=mode;restore()}).catch(e=>{console.error(e);document.body.dataset.ok='error';say('Открыть файл пока не вышло. '+(e&&e.message||e))});
