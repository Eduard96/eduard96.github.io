// Маленький узел Nostr для проверок. NOIMG=1 отвергает картинки, чтобы доказать прямую передачу.
import { WebSocketServer } from 'ws'; import http from 'http'; import fs from 'fs'; import path from 'path'
const ev = [], w = new WebSocketServer({ port: 7777 }), subs = new Map()
const m = (f, e) => (!f.ids || f.ids.includes(e.id)) && (!f.kinds || f.kinds.includes(e.kind)) && (!f.authors || f.authors.includes(e.pubkey)) && (!f.since || e.created_at >= f.since) && Object.keys(f).filter(k => k[0] === '#').every(k => e.tags.some(t => t[0] === k[1] && f[k].includes(t[1])))
w.on('connection', s => { subs.set(s, new Map()); s.on('close', () => subs.delete(s)); s.on('message', d => { const [t, a, ...f] = JSON.parse(d)
  if (t === 'EVENT') { if (a.kind === 30078 && process.env.NOIMG) return s.send(JSON.stringify(['OK', a.id, false, 'blocked: img'])); if (a.kind < 20000 || a.kind >= 30000) ev.push(a); s.send(JSON.stringify(['OK', a.id, true, ''])); for (const [x, q] of subs) for (const [id, fs] of q) if (fs.some(f => m(f, a))) x.send(JSON.stringify(['EVENT', id, a])) }
  if (t === 'REQ') { subs.get(s).set(a, f); ev.filter(e => f.some(q => m(q, e))).slice(-300).forEach(e => s.send(JSON.stringify(['EVENT', a, e]))); s.send(JSON.stringify(['EOSE', a])) }
  if (t === 'CLOSE') subs.get(s).delete(a) }) })
const T = { '.js': 'text/javascript', '.css': 'text/css', '.html': 'text/html', '.svg': 'image/svg+xml', '.png': 'image/png', '.woff2': 'font/woff2', '.webmanifest': 'application/manifest+json' }
http.createServer((q, r) => { const p = path.join('../oorish', q.url.split('?')[0] === '/' ? 'index.html' : path.basename(q.url.split('?')[0])); try { const b = fs.readFileSync(p); r.writeHead(200, { 'content-type': T[path.extname(p)] || 'text/plain' }); r.end(b) } catch { r.writeHead(404); r.end() } }).listen(8080)
