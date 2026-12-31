// Encoding detection for old Russian and other plain text files
export function decode(u8,hint){
 if(u8[0]===0xEF&&u8[1]===0xBB&&u8[2]===0xBF)return new TextDecoder().decode(u8);
 if(u8[0]===0xFF&&u8[1]===0xFE)return new TextDecoder('utf-16le').decode(u8);
 if(u8[0]===0xFE&&u8[1]===0xFF)return new TextDecoder('utf-16be').decode(u8);
 if(hint){try{return new TextDecoder(hint).decode(u8)}catch(_){}}
 try{return new TextDecoder('utf-8',{fatal:true}).decode(u8)}catch(_){}
 const smp=u8.subarray(0,60000);let best='windows-1251',bs=-1e9;
 for(const e of['windows-1251','ibm866','koi8-r','windows-1252']){
  const s=new TextDecoder(e).decode(smp);let sc=0;
  for(const c of s){if(/[оеаинтсрвл]/.test(c))sc+=3;else if(/[а-яё]/.test(c))sc+=1;else if(/[А-ЯЁ]/.test(c))sc-=.5;else if(e==='windows-1252'&&/[éèàçüöäßñóíáêôâî]/.test(c))sc+=2;else if(c>'\x7f')sc-=2}
  if(sc>bs){bs=sc;best=e}}
 return new TextDecoder(best).decode(u8)}
export const xml=u8=>{const h=new TextDecoder('latin1').decode(u8.subarray(0,200)).match(/encoding\s*=\s*["']([\w-]+)/i);
 const s=decode(u8,h&&h[1]).replace(/^\uFEFF/,'').replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g,'');
 const d=new DOMParser().parseFromString(s,'application/xml');
 return d};
export function rtf(u8){
 const s=new TextDecoder('latin1').decode(u8);let cp='windows-1252';const m=s.match(/\\ansicpg(\d+)/);if(m)cp=+m[1]===866?'ibm866':'windows-'+m[1];
 const fonts={};for(const f of s.slice(0,60000).matchAll(/\{\\f(\d+)[^{}]*?\\fcharset(\d+)/g))fonts[f[1]]={204:'windows-1251',238:'windows-1250',161:'windows-1253',162:'windows-1254',0:'windows-1252'}[f[2]];
 const skip=new Set('fonttbl colortbl stylesheet info pict object header footer headerl headerr headerf footerl footerr footerf listtable listoverridetable rsidtbl generator themedata colorschememapping datastore latentstyles xmlnstbl fldinst footnote'.split(' '));
 const root=document.createElement('div');let p=document.createElement('p'),st=[],c={skip:0,b:0,i:0,u:0,uc:1,enc:cp},bytes=[],run='',ign=0;
 const fb=()=>{if(bytes.length){let t;try{t=new TextDecoder(c.enc).decode(new Uint8Array(bytes))}catch(_){t=new TextDecoder('windows-1251').decode(new Uint8Array(bytes))}run+=t;bytes=[]}};
 const fr=()=>{fb();if(run){let n=document.createTextNode(run);for(const k of['b','i','u'])if(c[k]){const e=document.createElement(k);e.append(n);n=e}p.append(n);run=''}};
 const par=()=>{fr();if(!p.childNodes.length)p.innerHTML='<br>';root.append(p);p=document.createElement('p')};
 const re=/\\([a-z]+)(-?\d+)? ?|\\'([0-9a-f]{2})|\\([^a-z])|([{}])|[\r\n]+|([^\\{}\r\n]+)/gi;let t;
 while((t=re.exec(s))){
  if(t[5]==='{'){fr();st.push({...c});continue}if(t[5]==='}'){fr();c=st.pop()||c;continue}
  if(t[1]){const w=t[1],n=t[2]==null?null:+t[2];
   if(w==='bin'){re.lastIndex+=n||0;continue}
   if(skip.has(w)){fr();c.skip=1}if(c.skip)continue;
   if(w==='par'||w==='sect'||w==='row')par();else if(w==='line')run+=(fb(),'\n');else if(w==='tab'||w==='cell'){fb();run+='\t'}
   else if(w==='u'){fb();run+=String.fromCharCode(n<0?n+65536:n);ign=c.uc}else if(w==='uc')c.uc=n;
   else if(w==='b'||w==='i'){fr();c[w]=n!==0}else if(w==='ul'){fr();c.u=n!==0}else if(w==='ulnone'){fr();c.u=0}else if(w==='plain'){fr();c.b=c.i=c.u=0}
   else if(w==='f'){fb();c.enc=fonts[n]||cp}
   else{const x={emdash:'—',endash:'–',lquote:'‘',rquote:'’',ldblquote:'“',rdblquote:'”',bullet:'•'}[w];if(x){fb();run+=x}}
   continue}
  if(t[3]){if(ign){ign--;continue}if(!c.skip)bytes.push(parseInt(t[3],16));continue}
  if(t[4]){if(t[4]==='*'){fr();c.skip=1}else if(!c.skip){fb();if(t[4]==='~')run+='\u00a0';else if(t[4]==='_')run+='-';else if('\\{}'.includes(t[4]))run+=t[4];else if(/[\r\n]/.test(t[4]))par()}continue}
  if(t[6]&&!c.skip){let x=t[6];if(ign){const k=Math.min(ign,x.length);x=x.slice(k);ign-=k}fb();run+=x}
 }
 par();return root}
