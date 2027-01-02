// Память телефона: статьи, люди, отклики, картинки. Всё лежит в IndexedDB.
import { verifyEvent } from 'nostr-tools/pure'
export const TAG = 'oorish'
export const K = { ART: 30023, PROF: 0, REACT: 7, DEL: 5, IMG: 30078 }
export const MAX_TEXT = 24000
let db
const wrap = r => new Promise((a, b) => { r.onsuccess = () => a(r.result); r.onerror = () => b(r.error) })
const os = (n, m = 'readonly') => db.transaction(n, m).objectStore(n)
export const kv = {
  get: async k => wrap(os('kv').get(k)),
  set: async (k, v) => wrap(os('kv', 'readwrite').put(v, k))
}
export const arts = new Map(), profs = new Map(), reacts = new Map(), dels = new Map()
export let muted = new Set(), hidden = new Set()
const subs = new Set()
export const onChange = f => subs.add(f)
let tm; const ping = () => { clearTimeout(tm); tm = setTimeout(() => subs.forEach(f => f()), 120) }

export const tag = (e, n) => (e.tags.find(t => t[0] === n) || [])[1] || ''
export const addr = e => e.pubkey + ':' + tag(e, 'd')
const aTag = e => { const p = tag(e, 'a').split(':'); return p[0] == K.ART && p.length >= 3 ? p[1] + ':' + p.slice(2).join(':') : '' }
export const keyOf = e => e.kind === K.ART ? 'a|' + addr(e) : e.kind === K.PROF ? 'p|' + e.pubkey
  : e.kind === K.REACT ? 'r|' + aTag(e) + '|' + e.pubkey : 'd|' + aTag(e)

export async function open() {
  db = await new Promise((a, b) => {
    const r = indexedDB.open('oorish', 1)
    r.onupgradeneeded = () => ['kv', 'ev', 'blob'].forEach(n => r.result.createObjectStore(n))
    r.onsuccess = () => a(r.result); r.onerror = () => b(r.error)
  })
  muted = new Set(await kv.get('muted') || []); hidden = new Set(await kv.get('hidden') || [])
  const all = await wrap(os('ev').getAll())
  all.sort((a, b) => (b.kind === 5) - (a.kind === 5)).forEach(e => place(e))
}
// чистая раскладка по полкам; true = событие новое
function place(e) {
  const put = (m, k) => { const o = m.get(k); if (o && (o.created_at > e.created_at || (o.created_at === e.created_at && o.id <= e.id))) return false; m.set(k, e); return true }
  if (e.kind === K.ART) {
    const d = dels.get(addr(e)); if (d && d.created_at >= e.created_at) return false
    return put(arts, addr(e))
  }
  if (e.kind === K.PROF) return put(profs, e.pubkey)
  if (e.kind === K.REACT) return put(reacts, aTag(e) + '|' + e.pubkey)
  if (e.kind === K.DEL) {
    if (!put(dels, aTag(e))) return false
    const a = arts.get(aTag(e)); if (a && a.created_at <= e.created_at) arts.delete(aTag(e))
    return true
  }
}
export function valid(e) {
  try {
    if (!e || typeof e.content !== 'string' || !Array.isArray(e.tags)) return false
    if (e.created_at > Date.now() / 1000 + 900 || muted.has(e.pubkey)) return false
    if (JSON.stringify(e).length > 120000) return false
    if (e.kind === K.PROF) { if (e.content.length > 4000) return false }
    else {
      if (![K.ART, K.REACT, K.DEL].includes(e.kind) || !e.tags.some(t => t[0] === 't' && t[1] === TAG)) return false
      if (e.kind === K.ART && (!tag(e, 'd') || !tag(e, 'title') || e.content.length > MAX_TEXT + 4000)) return false
      if (e.kind !== K.ART && !aTag(e)) return false
      if (e.kind === K.DEL && aTag(e).split(':')[0] !== e.pubkey) return false // удаляет только автор
    }
    return verifyEvent(e)
  } catch { return false }
}
export async function add(e, trusted) {
  if (have(keyOf(e), e.created_at, e.id)) return false
  if (!trusted && !valid(e)) return false
  if (!place(e)) return false
  const s = os('ev', 'readwrite'); s.put(e, keyOf(e))
  if (e.kind === K.DEL) s.delete('a|' + aTag(e))
  ping(); return true
}
const get = k => { const x = k.slice(2); return { a: arts, p: profs, r: reacts, d: dels }[k[0]].get(x) }
const have = (k, at, id) => { const o = get(k); return o && (o.created_at > at || (o.created_at === at && o.id <= id)) }
export const digest = () => [...[...dels.values()], ...[...arts.values()], ...profs.values(), ...reacts.values()]
  .sort((a, b) => b.created_at - a.created_at).slice(0, 4000).map(e => [keyOf(e), e.created_at])
// что из моего ещё не видел собеседник (порциями до ~400 КБ)
export function diff(theirs) {
  const m = new Map(theirs), out = []; let n = 0
  for (const e of [...dels.values(), ...[...arts.values()].sort((a, b) => b.created_at - a.created_at), ...profs.values(), ...reacts.values()]) {
    if (muted.has(e.pubkey) || (m.get(keyOf(e)) ?? -1) >= e.created_at) continue
    n += e.content.length + 400; if (n > 400000) break
    out.push(e)
  }
  return out
}
export const visible = () => [...arts.values()].filter(e => !muted.has(e.pubkey) && !hidden.has(addr(e)))
  .sort((a, b) => pub(b) - pub(a))
export const pub = e => Math.min(+tag(e, 'published_at') || e.created_at, e.created_at)
export const about = e => tag(e, 'about').trim()
export const norm = s => s.trim().toLocaleLowerCase().replace(/\s+/g, ' ')
export const reactCount = a => { let n = 0; for (const [k, e] of reacts) if (k.startsWith(a + '|') && e.content !== '-' && !muted.has(e.pubkey)) n++; return n }
export const prof = pk => { try { return JSON.parse(profs.get(pk).content) || {} } catch { return {} } }
export async function mute(pk) {
  muted.add(pk); await kv.set('muted', [...muted])
  for (const a of [...arts.values()]) if (a.pubkey === pk) for (const t of a.tags) if (t[0] === 'pic') os('blob', 'readwrite').delete(t[1])
  ping()
}
export async function unmuteAll() { muted.clear(); hidden.clear(); await kv.set('muted', []); await kv.set('hidden', []); ping() }
export async function hide(a) { hidden.add(a); await kv.set('hidden', [...hidden]); ping() }

const hex = b => [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, '0')).join('')
export const sha = async buf => hex(await crypto.subtle.digest('SHA-256', buf))
export const blobs = {
  get: async h => wrap(os('blob').get(h)),
  put: async (h, buf, mine) => {
    await wrap(os('blob', 'readwrite').put({ buf, mine: !!mine, at: Date.now() }, h))
    if (mine) return
    const keys = await wrap(os('blob').getAllKeys()); if (keys.length < 500) return
    const all = []; for (const k of keys) { const b = await blobs.get(k); if (b && !b.mine) all.push([b.at, k]) }
    all.sort((a, b) => a[0] - b[0]).slice(0, 100).forEach(x => os('blob', 'readwrite').delete(x[1]))
  }
}
