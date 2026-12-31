import init,{WasmDocument} from 'djvu-rs';
let doc;
const ops={async open(b){await init();doc=WasmDocument.from_bytes(new Uint8Array(b));const s=[];const n=doc.page_count();for(let i=0;i<n;i++){if(i<1500){const p=doc.page(i),d=p.dpi()||300;s.push([p.width_at(d)*150/d,p.height_at(d)*150/d]);p.free()}else s.push(s[0])}return s},
 async render(i,w){const p=doc.page(i),d=p.dpi()||300;const dpi=Math.max(20,Math.round(d*w/p.width_at(d)));const W=p.width_at(dpi),H=p.height_at(dpi);const px=p.render(dpi);p.free();return createImageBitmap(new ImageData(new Uint8ClampedArray(px),W,H))},
 async text(i){const p=doc.page(i);const t=p.text()||'';p.free();return t}};
let q=Promise.resolve();
onmessage=e=>{const{id,op,a}=e.data;q=q.then(async()=>{try{const r=await ops[op](...a);postMessage({id,r},r instanceof ImageBitmap?[r]:[])}catch(x){postMessage({id,e:String(x&&x.message||x)})}})};
