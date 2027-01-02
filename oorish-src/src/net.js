// Два пути. 1) Телефон-телефон напрямую (WebRTC). 2) Открытые почтовые узлы (Nostr):
// через них телефоны находят друг друга, и текст дождётся читателя, пока автор спит.
import { joinRoom, scale } from 'trystero'
import { SimplePool } from 'nostr-tools/pool'
import { finalizeEvent, generateSecretKey, getPublicKey, verifyEvent } from 'nostr-tools/pure'
import { nsecEncode, decode } from 'nostr-tools/nip19'
import * as S from './store.js'
const { K, TAG, kv } = S
export const DEF = ['wss://relay.damus.io', 'wss://nos.lol', 'wss://relay.primal.net', 'wss://nostr.mom', 'wss://offchain.pub']
export let me = '', relays = DEF, peers = 0
let sk, pool, room, act = {}, outbox = [], closers = []
const ids = new Set(), subs = new Set()
export const onNet = f => subs.add(f)
const tell = () => subs.forEach(f => f())
const now = () => Math.floor(Date.now() / 1000)

export async function init() {
  sk = await kv.get('sk'); if (!sk) { sk = generateSecretKey(); await kv.set('sk', sk) }
  me = getPublicKey(sk); relays = await kv.get('relays') || DEF; outbox = await kv.get('outbox') || []
}
export const exportKey = () => nsecEncode(sk)
export async function importKey(s) {
  const d = decode(s.trim()); if (d.type !== 'nsec') throw 0
  await kv.set('sk', d.data); await kv.set('outbox', [])
}
const sign = (kind, content, tags, at) => finalizeEvent({ kind, content, tags, created_at: at || now() }, sk)

export function start() {
  pool = new SimplePool({ enablePing: true, enableReconnect: true })
  listen(); join(); setInterval(() => { if (!document.hidden && ![...pool.listConnectionStatus().values()].some(Boolean)) listen(); flush() }, 20000); setTimeout(flush, 1500)
  addEventListener('online', () => { listen(); flush() })
  let hid = 0
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) hid = Date.now()
    else if (Date.now() - hid > 60000) { listen(); flush() }
  })
}
function listen() {
  closers.forEach(c => { try { c.close() } catch {} })
  const on = { onevent: e => take(e) }
  closers = [
    pool.subscribe(relays, { kinds: [K.ART], '#t': [TAG], limit: 300 }, on),
    pool.subscribe(relays, { kinds: [K.REACT, K.DEL], '#t': [TAG], limit: 500 }, on)
  ]
}
async function take(e) { if (await S.add(e) && e.kind === K.ART) wantProf(e.pubkey) }
const wp = new Set(), asked = new Set(); let wt
function wantProf(pk) {
  if (asked.has(pk)) return; wp.add(pk); clearTimeout(wt)
  wt = setTimeout(() => {
    const authors = [...wp].slice(0, 200); wp.clear(); authors.forEach(a => asked.add(a))
    pool.subscribeEose(relays, { kinds: [K.PROF], authors }, { onevent: e => S.add(e) })
  }, 500)
}
export function find(pk, d) {
  pool.subscribeEose(relays, { kinds: [K.ART], authors: [pk], '#d': [d] }, { onevent: take })
}

function join() {
  try {
    room = joinRoom({ appId: 'am.oorish.v1', relayConfig: { urls: relays }, use: [scale()] }, 'world')
    act.ev = room.makeAction('ev'); act.sync = room.makeAction('sync', { kind: 'request' })
    act.has = room.makeAction('has', { kind: 'request' }); act.img = room.makeAction('img', { kind: 'request' })
    act.ev.onMessage(e => { take(e) })
    act.sync.onRequest(d => S.diff(Array.isArray(d) ? d.slice(0, 5000) : []))
    act.has.onRequest(async h => !!(await S.blobs.get(String(h))))
    act.img.onRequest(async h => { const b = await S.blobs.get(String(h)); return b ? b.buf : new ArrayBuffer(0) })
    room.onPeerJoin(({ peerId }) => { ids.add(peerId); peers = ids.size; tell(); sync(peerId); waiters.forEach(f => f()) })
    room.onPeerLeave(({ peerId }) => { ids.delete(peerId); peers = ids.size; tell() })
    room.onError?.(e => console.warn('p2p', e.code))
  } catch (e) { console.warn('p2p off', e) }
}
async function sync(target) {
  for (let i = 0; i < 12; i++) {
    let got; try { got = await act.sync.request(S.digest(), { target, timeoutMs: 20000 }) } catch { return }
    if (!Array.isArray(got) || !got.length) return
    let fresh = 0
    for (const e of got.slice(0, 1500)) if (await S.add(e)) { fresh++; if (e.kind === K.ART) asked.add(e.pubkey) }
    if (!fresh) return
  }
}

async function send(e) {
  await S.add(e, true)
  outbox = outbox.filter(x => S.keyOf(x) !== S.keyOf(e) || x.kind === K.IMG); outbox.push(e)
  await kv.set('outbox', outbox); act.ev?.send(e).catch(() => {}); flush()
}
export const waiting = e => outbox.some(x => x.id === e.id)
let busy
async function flush() {
  if (busy || !outbox.length || !pool) return; busy = true
  for (const e of [...outbox]) {
    try { await Promise.any(pool.publish(relays, e)); outbox = outbox.filter(x => x.id !== e.id) } catch {}
  }
  await kv.set('outbox', outbox); busy = false; tell()
}

export async function publish(a) { // {d,title,about,body,pics,lang,first}
  const old = S.arts.get(me + ':' + a.d)
  const at = Math.max(now(), old ? old.created_at + 1 : 0)
  for (const p of a.pics) if (p.small && !p.sent) {
    outbox.push(sign(K.IMG, p.small, [['d', 'oorish-img:' + p.h], ['t', 'oorish-img']])); p.sent = true
  }
  const e = sign(K.ART, a.body, [['d', a.d], ['title', a.title], ['about', a.about], ['t', TAG], ['l', a.lang],
    ['published_at', String(old ? S.pub(old) : at)], ...a.pics.map(p => ['pic', p.h, String(p.w), String(p.ht), p.tiny])], at)
  await send(e); if (S.profs.get(me)) act.ev?.send(S.profs.get(me)).catch(() => {}); return e
}
export const saveProf = (name, about) => send(sign(K.PROF, JSON.stringify({ name, about }), []))
export function react(e) {
  const k = S.addr(e), r = S.reacts.get(k + '|' + me), on = r && r.content !== '-'
  return send(sign(K.REACT, on ? '-' : '👀', [['a', K.ART + ':' + k], ['e', e.id], ['p', e.pubkey], ['t', TAG]], Math.max(now(), r ? r.created_at + 1 : 0)))
}
export const reacted = e => { const r = S.reacts.get(S.addr(e) + '|' + me); return !!r && r.content !== '-' }
export const remove = e => send(sign(K.DEL, '', [['a', K.ART + ':' + S.addr(e)], ['e', e.id], ['k', String(K.ART)], ['t', TAG]], Math.max(now(), e.created_at)))

// Картинка: свой телефон → чужой телефон → уменьшенная копия с почтового узла
const urls = new Map(), waiters = new Set()
const mk = (h, buf) => { const u = URL.createObjectURL(new Blob([buf], { type: 'image/jpeg' })); urls.set(h, u); return u }
async function fromPeers(h) {
  const t = [...ids].slice(0, 40); if (!t.length) return
  const r = await act.has.requestMany(h, { targets: t, timeoutMs: 6000 })
  for (const p of r.filter(x => x.status === 'fulfilled' && x.value === true).slice(0, 3)) {
    try {
      let buf = await act.img.request(h, { target: p.peerId, timeoutMs: 45000 })
      if (buf instanceof Blob) buf = await buf.arrayBuffer()
      if (ArrayBuffer.isView(buf)) buf = buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength)
      if (buf.byteLength && buf.byteLength < 3e6 && await S.sha(buf) === h) { await S.blobs.put(h, buf); return mk(h, buf) }
    } catch {}
  }
}
export async function picture(h, author, show) {
  if (urls.has(h)) return show(urls.get(h), true)
  const b = await S.blobs.get(h); if (b) return show(mk(h, b.buf), true)
  let full = false, run = false
  const tryPeers = async () => {
    if (full || run) return; run = true
    try { const u = await fromPeers(h); if (u) { full = true; waiters.delete(tryPeers); show(u, true) } } catch {} run = false
  }
  waiters.add(tryPeers); setTimeout(() => waiters.delete(tryPeers), 120000); tryPeers()
  pool.subscribeEose(relays, { kinds: [K.IMG], authors: [author], '#d': ['oorish-img:' + h] }, {
    onevent: e => {
      if (full || e.pubkey !== author || e.content.length > 90000 || !/^[A-Za-z0-9+/=]+$/.test(e.content) || !verifyEvent(e)) return
      show('data:image/jpeg;base64,' + e.content, false)
    }
  })
}

export const status = () => JSON.stringify([...pool.listConnectionStatus()])
