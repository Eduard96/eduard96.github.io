import {xml} from './text.js';
const H=(t,a,...k)=>{const e=document.createElement(t);for(const i in a||{})if(a[i]!=null&&a[i]!=='')i==='style'?e.style.cssText=a[i]:e.setAttribute(i,a[i]);e.append(...k.flat().filter(x=>x!=null));return e};
export{H};
const kids=(e,n)=>e?[...e.children].filter(c=>c.localName===n):[];const kid=(e,...p)=>p.reduce((x,n)=>x&&[...x.children].find(c=>c.localName===n),e);
const at=(e,n)=>{if(!e)return null;for(const a of e.attributes)if(a.localName===n)return a.value;return null};
const mime=n=>({png:'image/png',jpg:'image/jpeg',jpeg:'image/jpeg',gif:'image/gif',svg:'image/svg+xml',webp:'image/webp',bmp:'image/bmp'})[n.split('.').pop().toLowerCase()];
export async function blob(z,p){const f=z.file(p);const m=mime(p);if(!f||!m)return null;return URL.createObjectURL(new Blob([await f.async('uint8array')],{type:m}))}
export async function odf(z){
 const c=xml(await z.file('content.xml').async('uint8array')),sf=z.file('styles.xml'),sd=sf&&xml(await sf.async('uint8array')),S={};
 for(const d of[sd,c])if(d)for(const s of d.getElementsByTagName('*'))if(s.localName==='style'&&at(s,'name')){let r='';const t=kid(s,'text-properties'),p=kid(s,'paragraph-properties');
  if(at(t,'font-weight')==='bold')r+='font-weight:bold;';if(at(t,'font-style')==='italic')r+='font-style:italic;';if((at(t,'text-underline-style')||'none')!=='none')r+='text-decoration:underline;';
  const col=at(t,'color');if(col&&col!=='#000000')r+='color:'+col+';';if(/^super/.test(at(t,'text-position')||''))r+='vertical-align:super;font-size:.75em;';if(/^sub/.test(at(t,'text-position')||''))r+='vertical-align:sub;font-size:.75em;';
  const al=at(p,'text-align');if(al)r+='text-align:'+al+';';S[at(s,'name')]=(S[at(s,'parent-style-name')]||'')+r}
 const imgs=[];
 const go=e=>{const o=[];for(const n of e.childNodes){if(n.nodeType===3){o.push(n.data);continue}if(n.nodeType!==1)continue;const st=S[at(n,'style-name')];
  switch(n.localName){
  case'h':o.push(H('h'+Math.min(6,+at(n,'outline-level')||1),{},go(n)));break;
  case'p':{const k=go(n);o.push(H('p',{style:st},k.length?k:H('br')));break}
  case'span':o.push(H('span',{style:st},go(n)));break;
  case'a':{const h=at(n,'href')||'';o.push(H('a',{href:/^(https?|mailto):/.test(h)?h:null},go(n)));break}
  case's':o.push('\u00a0'.repeat(Math.min(200,+at(n,'c')||1)));break;case'tab':o.push('\u2003');break;case'line-break':o.push(H('br'));break;
  case'list':o.push(H('ul',{},go(n)));break;case'list-item':case'list-header':o.push(H('li',{},go(n)));break;
  case'table':o.push(H('table',{},go(n)));break;case'table-row':o.push(H('tr',{},go(n)));break;case'table-cell':o.push(H('td',{colspan:at(n,'number-columns-spanned'),rowspan:at(n,'number-rows-spanned')},go(n)));break;
  case'image':{const h=at(n,'href');if(h&&!n.dataset){}if(h){const i=H('img',{alt:''});imgs.push(blob(z,h.replace(/^\.\//,'')).then(u=>u?i.src=u:i.remove()));o.push(i)}break}
  case'note':o.push(H('small',{}, ' [',go(kid(n,'note-body')||n),'] '));break;
  case'page':{o.push(H('h2',{},at(n,'name')||''),...go(n),H('hr'));break}
  case'annotation':case'tracked-changes':case'sequence-decls':case'forms':case'notes':case'title':case'desc':break;
  default:o.push(...go(n))}}return o};
 const b=[...c.getElementsByTagName('*')].find(e=>e.localName==='body');const r=H('div',{},go(b));await Promise.all(imgs);return r}
export async function fb2(d){
 const root=d.documentElement;if(d.querySelector('parsererror')&&!d.getElementsByTagName('body').length)throw Error('Файл FB2 повреждён');
 const bin={};for(const b of d.getElementsByTagName('binary'))bin[b.getAttribute('id')]=b;
 const src=h=>{const b=bin[(h||'').replace('#','')];return b?`data:${b.getAttribute('content-type')||'image/jpeg'};base64,${b.textContent.replace(/\s+/g,'')}`:null};
 const go=(e,l)=>{const o=[];for(const n of e.childNodes){if(n.nodeType===3){if(n.data.trim()||e.localName==='p'||e.localName==='v')o.push(n.data);continue}if(n.nodeType!==1)continue;const id=n.getAttribute('id');
  switch(n.localName){
  case'title':o.push(H('h'+Math.min(5,l),{id},kids(n,'p').flatMap((p,i)=>[i?H('br'):null,...go(p,l)])));break;
  case'section':o.push(H('section',{id,class:l<3?'sec':null},go(n,l+1)));break;
  case'p':case'v':case'text-author':o.push(H('p',{id,class:n.localName==='text-author'?'epi':null},go(n,l)));break;
  case'subtitle':o.push(H('h4',{},go(n,l)));break;case'empty-line':o.push(H('br'));break;
  case'strong':o.push(H('b',{},go(n,l)));break;case'emphasis':o.push(H('i',{},go(n,l)));break;case'strikethrough':o.push(H('s',{},go(n,l)));break;case'sub':case'sup':case'code':case'table':case'tr':case'td':case'th':o.push(H(n.localName,{},go(n,l)));break;
  case'a':{const h=at(n,'href')||'';o.push(H('a',{href:/^(#|https?:)/.test(h)?h:null},go(n,l)));break}
  case'image':{const s=src(at(n,'href'));if(s)o.push(H('img',{src:s,alt:''}));break}
  case'epigraph':case'cite':o.push(H('div',{class:'epi'},go(n,l)));break;case'poem':case'stanza':o.push(H('div',{class:'poem'},go(n,l)));break;
  default:o.push(...go(n,l))}}return o};
 const ti=kid(root,'description','title-info'),r=H('div');
 if(ti){const cv=kid(ti,'coverpage','image'),s=cv&&src(at(cv,'href'));if(s)r.append(H('p',{style:'text-align:center'},H('img',{src:s,alt:''})));
  const au=kids(ti,'author').map(a=>['first-name','middle-name','last-name'].map(k=>kid(a,k)?.textContent.trim()).filter(Boolean).join(' ')).join(', ');
  r.append(H('p',{style:'text-align:center'},au),H('h1',{style:'text-align:center'},kid(ti,'book-title')?.textContent||''));const an=kid(ti,'annotation');if(an)r.append(H('div',{class:'epi'},go(an,3)))}
 for(const b of kids(root,'body'))r.append(H('section',{},go(b,1)));return r}
const res=(base,h)=>{const p=(h[0]==='/'?h.slice(1):base.replace(/[^/]*$/,'')+h).split('/'),o=[];for(const x of p)x==='..'?o.pop():x!=='.'&&x&&o.push(x);return o.join('/')};
export async function epub(z){
 const zi={};z.forEach(p=>zi[p.toLowerCase()]=p);const F=p=>{let q=p;try{q=decodeURIComponent(p)}catch(_){}return zi[q.toLowerCase()]||zi[p.toLowerCase()]};
 const con=xml(await z.file(F('META-INF/container.xml')).async('uint8array')),op=F(con.getElementsByTagName('*').namedItem?.('x')||[...con.getElementsByTagName('*')].find(e=>e.localName==='rootfile').getAttribute('full-path'));
 const d=xml(await z.file(op).async('uint8array')),all=[...d.getElementsByTagName('*')],it={};for(const e of all)if(e.localName==='item')it[e.getAttribute('id')]=res(op,e.getAttribute('href'));
 if(zi['meta-inf/rights.xml'])throw Error('Эта книга закрыта защитой DRM, открыть её сможет только приложение магазина');
 const sp=all.filter(e=>e.localName==='itemref').map(e=>it[e.getAttribute('idref')]).filter(Boolean),idx={};sp.forEach((p,i)=>idx[p.toLowerCase()]=i);
 const r=H('div'),cache={};const im=p=>cache[p]||(cache[p]=blob(z,p));
 for(let i=0;i<sp.length;i++){const p=F(sp[i]);if(!p)continue;const s=new TextDecoder().decode(await z.file(p).async('uint8array'));
  let h=new DOMParser().parseFromString(s,'application/xhtml+xml');if(h.querySelector('parsererror'))h=new DOMParser().parseFromString(s,'text/html');
  h=h.querySelector('body')||h.documentElement;
  const sec=H('section',{class:'sec',id:'s'+i});sec.innerHTML=clean(h).innerHTML;
  for(const g of sec.querySelectorAll('img,image')){const a=g.getAttribute('src')||g.getAttribute('xlink:href')||g.getAttribute('href');const f=a&&F(res(p,a));const u=f&&await im(f);if(g.localName==='image'){if(u){g.setAttribute('href',u);g.removeAttribute('xlink:href')}}else if(u)g.src=u;else g.remove()}
  for(const x of sec.querySelectorAll('[id]'))x.id='s'+i+'-'+x.id;
  for(const a of sec.querySelectorAll('a[href]')){const h=a.getAttribute('href');if(/^[a-z]+:/i.test(h))continue;const[f,k]=h.split('#');let n=i;if(f){let q=res(p,f);try{q=decodeURIComponent(q)}catch(_){}n=idx[q.toLowerCase()]}if(n==null)a.removeAttribute('href');else a.setAttribute('href','#s'+n+(k?'-'+k:''))}
  r.append(sec)}
 return r}
export function clean(b){for(const e of b.querySelectorAll('script,style,link,meta,base,iframe,object,embed,form,title'))e.remove();
 for(const e of b.querySelectorAll('*'))for(const a of[...e.attributes])if(/^on/i.test(a.name)||a.name==='class'||(/^(href|src|xlink:href)$/i.test(a.name)&&/^\s*(javascript|vbscript):/i.test(a.value)))e.removeAttribute(a.name);return b}
export async function pptx(z){
 const X=async p=>{const f=z.file(p);return f?xml(await f.async('uint8array')):null},rels=async p=>{const d=await X(p.replace(/([^/]+)$/,'_rels/$1.rels')),o={};if(d)for(const r of d.documentElement.children)if(r.getAttribute('TargetMode')!=='External')o[r.getAttribute('Id')]={t:res(p,r.getAttribute('Target')),y:r.getAttribute('Type').split('/').pop()};return o};
 const P='ppt/presentation.xml',pd=await X(P),pr=await rels(P),el=(d,n)=>d?[...d.getElementsByTagName('*')].filter(e=>e.localName===n):[];
 const sz=el(pd,'sldSz')[0],W=+sz.getAttribute('cx'),HH=+sz.getAttribute('cy'),th={};
 const td=await X(Object.values(pr).find(r=>r.y==='theme')?.t||'ppt/theme/theme1.xml');for(const e of el(td,'clrScheme')[0]?.children||[])th[e.localName]=e.firstElementChild.getAttribute('lastClr')||e.firstElementChild.getAttribute('val');
 const col=f=>{if(!f)return null;const s=kid(f,'srgbClr');if(s)return'#'+s.getAttribute('val');const c=kid(f,'schemeClr');if(c){let v=c.getAttribute('val');v=({tx1:'dk1',tx2:'dk2',bg1:'lt1',bg2:'lt2'})[v]||v;return th[v]?'#'+th[v]:null}return null};
 const out=[],u=n=>n/W*100+'cqw',cache={};
 for(const s of el(pd,'sldId')){const id=[...s.attributes].find(a=>a.localName==='id'&&a.prefix)?.value,p=pr[id]?.t;const d=p&&await X(p);if(!d)continue;
  const rl=await rels(p),lp=Object.values(rl).find(r=>r.y==='slideLayout')?.t,ld=lp&&await X(lp),lr=lp?await rels(lp):{},mp=Object.values(lr).find(r=>r.y==='slideMaster')?.t;if(mp&&!cache[mp])cache[mp]=await X(mp);const md=cache[mp];
  const sl=H('div',{class:'slide'});sl.style.cssText=`aspect-ratio:${W}/${HH};container-type:inline-size`;
  const bg=[d,ld,md].map(q=>q&&col(kid(q.documentElement,'cSld','bg','bgPr','solidFill'))||q&&col(kid(q.documentElement,'cSld','bg','bgRef'))).find(Boolean);if(bg)sl.style.background=bg;
  const ph=(sp)=>el(sp,'ph')[0],find=(q,h)=>q&&h&&el(q,'sp').find(e=>{const g=ph(e);if(!g)return false;const i=h.getAttribute('idx'),t=(h.getAttribute('type')||'body').replace('ctrTitle','title').replace('subTitle','body'),gt=(g.getAttribute('type')||'body').replace('ctrTitle','title').replace('subTitle','body');return q===ld&&i?g.getAttribute('idx')===i:gt===t});
  const put=async(n,dx,dy,k)=>{for(const e of n.children){
   if(e.localName==='grpSp'){const x=kid(e,'grpSpPr','xfrm'),o=kid(x,'off'),c=kid(x,'chOff'),ex=kid(x,'ext'),ce=kid(x,'chExt');const kk=ex&&ce&&+ce.getAttribute('cx')?ex.getAttribute('cx')/ce.getAttribute('cx'):1;await put(e,o?dx+k*(o.getAttribute('x')-(c?c.getAttribute('x')*kk:0)):dx,o?dy+k*(o.getAttribute('y')-(c?c.getAttribute('y')*kk:0)):dy,k*kk);continue}
   if(!['sp','pic','graphicFrame','cxnSp'].includes(e.localName))continue;
   const h=e.localName==='sp'?ph(e):null,L=find(ld,h),M=find(md,h),xf=q=>q&&(kid(q,'spPr','xfrm')||kid(q,'xfrm')),x=xf(e)||xf(L)||xf(M);if(!x)continue;
   const o=kid(x,'off'),ex=kid(x,'ext');const b=H('div');b.style.cssText=`left:${u(dx+k*o.getAttribute('x'))};top:${u(dy+k*o.getAttribute('y'))};width:${u(k*ex.getAttribute('cx'))};height:${u(k*ex.getAttribute('cy'))}`;if(+x.getAttribute('rot'))b.style.transform=`rotate(${x.getAttribute('rot')/60000}deg)`;
   const f=col(kid(e,'spPr','solidFill'));if(f)b.style.background=f;const ln=kid(e,'spPr','ln'),lc=col(kid(ln,'solidFill'));if(lc)b.style.border='1px solid '+lc;
   if(e.localName==='pic'){const r=rl[at(kid(e,'blipFill','blip'),'embed')];const s=r&&await blob(z,r.t);if(s)b.append(H('img',{src:s,alt:''}))}
   const ty=h&&(h.getAttribute('type')||'body'),T=/itle/.test(ty||'')&&ty!=='subTitle';
   const df=(lv)=>{for(const q of[L,M]){const z=kid(q,'txBody','lstStyle','lvl'+lv+'pPr','defRPr')?.getAttribute('sz');if(z)return+z}const ms=md&&el(md,T?'titleStyle':h?'bodyStyle':'otherStyle')[0];return+(kid(ms,'lvl'+lv+'pPr','defRPr')?.getAttribute('sz')||1800)};
   const tx=(t,box)=>{for(const q of kids(t,'p')){const pp=kid(q,'pPr'),lv=1+(+pp?.getAttribute('lvl')||0),pe=H('p');const al=pp?.getAttribute('algn')||(T&&kid(L||M,'txBody','lstStyle','lvl1pPr')?.getAttribute('algn'));pe.style.textAlign=({ctr:'center',r:'right',just:'justify'})[al]||'left';pe.style.fontSize=u(df(lv)*127);
     if(h&&!T&&ty==='body'&&!kid(pp,'buNone')&&q.textContent.trim()){pe.style.paddingLeft=lv*1.1+'em';pe.style.textIndent='-.8em';pe.append('• ')}
     for(const r of q.children){if(r.localName==='br')pe.append(H('br'));if(r.localName!=='r'&&r.localName!=='fld')continue;const rp=kid(r,'rPr'),sp=H('span',{},kid(r,'t')?.textContent||'');if(rp?.getAttribute('sz'))sp.style.fontSize=u(rp.getAttribute('sz')*127);if(rp?.getAttribute('b')==='1')sp.style.fontWeight='bold';if(rp?.getAttribute('i')==='1')sp.style.fontStyle='italic';const c=col(kid(rp,'solidFill'));if(c)sp.style.color=c;pe.append(sp)}
     if(!pe.childNodes.length)pe.append(H('br'));box.append(pe)}};
   const t=kid(e,'txBody');if(t){const an=[e,L,M].map(q=>kid(q,'txBody','bodyPr')?.getAttribute('anchor')).find(Boolean);b.style.justifyContent=({ctr:'center',b:'flex-end'})[an]||'flex-start';b.style.padding=u(45720)+' '+u(91440);tx(t,b)}
   const tb=el(e,'tbl')[0];if(e.localName==='graphicFrame'&&tb){const g=H('table');for(const r of kids(tb,'tr')){const tr=H('tr');for(const c of kids(r,'tc')){if(c.getAttribute('hMerge'))continue;const q=H('td',{colspan:c.getAttribute('gridSpan')});tx(kid(c,'txBody'),q);tr.append(q)}g.append(tr)}b.append(g)}
   sl.append(b)}};
  await put(kid(d.documentElement,'cSld','spTree'),0,0,1);out.push(sl)}
 return out}
