import './old.js'
import * as S from './store.js'
import * as N from './net.js'
import { t, lang, setLang, LANGS } from './i18n.js'
import { MARK } from './logo.js'
const SITE = 'https://eduard96.github.io/oorish/'
const app = document.getElementById('app')
const h = (tg, p, ...c) => {
  const e = document.createElement(tg)
  for (const k in p || {}) { const v = p[k]; if (v == null || v === false) continue
    if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (k === 'html') e.innerHTML = v; else e.setAttribute(k, v === true ? '' : v) }
  e.append(...c.flat(9).filter(x => x != null && x !== false)); return e
}
const svg = (s, c) => h('span', { class: 'ic ' + (c || ''), 'aria-hidden': 'true', html: s })
const I = {
  feed: '<svg viewBox="0 0 24 24"><path d="M4 6h16M4 12h16M4 18h10"/></svg>',
  things: '<svg viewBox="0 0 24 24"><circle cx="8" cy="8" r="4"/><circle cx="16.5" cy="15.5" r="4.5"/></svg>',
  people: '<svg viewBox="0 0 24 24"><circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c.5-4 3-6 6.500-6s6 2 6.500 6M16 5a3.500 3.500 0 0 1 0 6.500M18 14.500c2 .8 3.200 2.600 3.500 5.500"/></svg>',
  pen: '<svg viewBox="0 0 24 24"><path d="M4 20l1-5L16.500 3.500l4 4L9 19z"/></svg>',
  back: '<svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg>',
  more: '<svg viewBox="0 0 24 24"><circle cx="5" cy="12" r="1.200"/><circle cx="12" cy="12" r="1.200"/><circle cx="19" cy="12" r="1.200"/></svg>',
  share: '<svg viewBox="0 0 24 24"><path d="M12 15V4M8 7.500L12 3.500l4 4M5 12v8h14v-8"/></svg>',
  pic: '<svg viewBox="0 0 24 24"><rect x="3.500" y="5" width="17" height="14" rx="2.500"/><path d="M4 17l5-5 4 4 3-3 4.500 4"/><circle cx="15.500" cy="9" r="1.200"/></svg>',
  x: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18"/></svg>'
}
// Глаза: у каждого человека свой взгляд и цвет, выведенные из его ключа
const HUES = ['#6248C9', '#B4437A', '#1F7A6B', '#B5541C', '#2B62B8', '#7A6A12', '#8C3FB3', '#35663A']
function face(pk, size) {
  const n = i => parseInt(pk.slice(i * 2, i * 2 + 2), 16) || 0
  const a = n(1) / 256 * 6.283, r = 26 + n(2) / 256 * 20, x = Math.cos(a) * r, y = Math.sin(a) * r
  return h('span', { class: 'face', style: `--c:${HUES[n(0) % 8]};width:${size}px`, 'aria-hidden': 'true',
    html: `<svg viewBox="0 0 366 186"><g fill="none" stroke="var(--c)" stroke-width="30"><circle cx="93" cy="93" r="76"/><circle cx="273" cy="93" r="76"/></g><g fill="var(--c)"><circle cx="${93 + x}" cy="${93 + y}" r="34"/><circle cx="${273 + x}" cy="${93 + y}" r="34"/></g></svg>` })
}
const name = pk => S.prof(pk).name || t('anon')
const when = s => { const d = new Date(s * 1000), m = (Date.now() - d) / 6e4
  if (m < 1440 && new Date().getDate() === d.getDate()) return d.toLocaleTimeString(lang, { hour: '2-digit', minute: '2-digit' })
  return d.toLocaleDateString(lang, { day: 'numeric', month: 'long', year: d.getFullYear() === new Date().getFullYear() ? undefined : 'numeric' }) }
const go = x => { location.hash = x }
const link = e => '#/a/' + e.pubkey + '/' + encodeURIComponent(S.tag(e, 'd'))
const th = s => '#/t/' + encodeURIComponent(S.norm(s))
let toastT
function toast(s) { document.querySelector('.toast')?.remove(); const e = h('div', { class: 'toast', role: 'status' }, s); document.body.append(e); clearTimeout(toastT); toastT = setTimeout(() => e.remove(), 2600) }
function sheet(...c) {
  const d = h('dialog', { class: 'sheet', onclick: e => { if (e.target === d) d.close() }, onclose: () => d.remove() }, h('div', {}, c))
  document.body.append(d); d.showModal(); return d
}
const btn = (s, f, c) => h('button', { type: 'button', class: 'btn ' + (c || ''), onclick: f }, s)

// ——— картинки
const picTag = (e, x) => e.tags.find(q => q[0] === 'pic' && q[1] === x)
function photo(e, hash, cap, cls) {
  const p = picTag(e, hash); if (!p) return null
  const w = Math.min(Math.max(+p[2] || 4, 1), 9999), ht = Math.min(Math.max(+p[3] || 3, 1), 9999)
  const tiny = /^data:image\/jpeg;base64,[A-Za-z0-9+/=]{1,4000}$/.test(p[4] || '') ? p[4] : ''
  const im = h('img', { alt: cap || '', width: w, height: ht, class: 'blur', src: tiny || null, decoding: 'async' })
  N.picture(hash, e.pubkey, (u, full) => { im.src = u; im.classList.remove('blur'); im.classList.toggle('soft', !full) })
  return h('figure', { class: cls || '', style: `--r:${w}/${ht}` }, im, cap && !cls ? h('figcaption', {}, cap) : null)
}
// ——— текст: абзацы, ##, >, картинки, **жирный**, ссылки
function inline(s) {
  const out = []; let i = 0
  for (const m of s.matchAll(/\*\*([^*\n]+)\*\*|https?:\/\/[^\s<>"]+[^\s<>".,;:!?)]/g)) {
    out.push(s.slice(i, m.index)); i = m.index + m[0].length
    out.push(m[1] ? h('strong', {}, m[1]) : h('a', { href: m[0], target: '_blank', rel: 'noopener noreferrer nofollow' }, m[0].replace(/^https?:\/\//, '')))
  }
  out.push(s.slice(i)); return out
}
const PIC = /^!\[([^\]\n]*)\]\(oorish:([0-9a-f]{64})\)$/
const prose = e => e.content.split(/\n{2,}/).map(b => {
  b = b.trim(); if (!b) return null; const m = b.match(PIC)
  if (m) return photo(e, m[2], m[1])
  if (b.startsWith('## ')) return h('h2', {}, b.slice(3))
  if (b.startsWith('> ')) return h('blockquote', {}, inline(b.replace(/^> ?/gm, '')))
  return h('p', {}, inline(b))
})
const plain = e => e.content.split(/\n+/).filter(b => b.trim() && !PIC.test(b.trim()) && !b.startsWith('## ')).join(' ').replace(/\*\*|^> /g, '')

// ——— части экрана
const logo = () => h('a', { href: '#/', class: 'logo', 'aria-label': 'oorish', html: MARK })
const net = () => h('button', { class: 'net' + (N.peers ? ' on' : ''), type: 'button', onclick: how }, t('peers', N.peers))
const how = () => sheet(h('h2', {}, t('how')), h('p', {}, t('howP')))
const top = (...r) => h('header', { class: 'top' }, logo(), net())
const bar = (...r) => h('header', { class: 'top' }, h('button', { class: 'round', type: 'button', 'aria-label': t('back'), onclick: () => trail.length > 1 ? history.back() : go('#/') }, svg(I.back)), h('span', { class: 'sp' }), r)
function tabs(on) {
  const a = (k, u, ic) => h('a', { href: u, class: on === k ? 'on' : '', 'aria-current': on === k ? 'page' : null }, svg(I[ic]), h('span', {}, t(k)))
  return h('nav', { class: 'tabs' }, a('feed', '#/', 'feed'), a('things', '#/things', 'things'),
    h('a', { href: '#/w/new', class: 'pen' }, svg(I.pen), h('span', {}, t('write'))), a('people', '#/people', 'people'),
    h('a', { href: '#/me', class: on === 'me' ? 'on' : '', 'aria-current': on === 'me' ? 'page' : null }, h('span', { class: 'ic' }, face(N.me, 30)), h('span', {}, t('me'))))
}
function hero() {
  return h('section', { class: 'hero', html: `<svg class="land" viewBox="0 255 800 305" preserveAspectRatio="xMidYMax slice" aria-hidden="true"><defs><linearGradient id="mt" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#8C7BB4"/><stop offset="1" stop-color="#3B3263"/></linearGradient></defs><path d="M0 500L120 440 205 352 222 340 240 353 318 440 380 462 470 372 540 300 566 282 600 276 634 290 668 322 742 404 800 446V560H0Z" fill="url(#mt)"/><path d="M470 372L540 300 566 282 600 276 634 290 668 322 700 358 676 350 660 366 640 338 622 356 604 330 584 362 566 334 544 358 524 348Z" fill="#F3E6EA" opacity=".92"/><path d="M0 520Q160 470 330 502T620 496 800 478V560H0Z" fill="#1B1638"/></svg>` },
    h('div', { class: 'eyes', html: EYES }), h('h1', {}, t('h1'), h('br'), t('h2')), h('p', {}, t('hp')))
}
const EYES = `<svg viewBox="20 15 790 535" aria-hidden="true"><g class="lash" stroke-width="46" stroke-linecap="round"><path d="M55 125L121 182M190 52L215 139"/></g><g fill="none" stroke="currentColor" stroke-width="62"><circle cx="263" cy="369" r="141"/><circle cx="629" cy="369" r="141"/></g><g fill="currentColor"><circle class="pu" cx="263" cy="369" r="58"/><circle class="pu" cx="629" cy="369" r="58"/></g></svg>`
// зрачки следят за пальцем и за прокруткой
function look(x, y) {
  document.querySelectorAll('.eyes svg').forEach(s => { const b = s.getBoundingClientRect()
    const a = Math.atan2(y - (b.top + b.height * .66), x - (b.left + b.width / 2))
    s.style.setProperty('--x', Math.cos(a) * 62 + 'px'); s.style.setProperty('--y', Math.sin(a) * 62 + 'px') })
}
addEventListener('pointermove', e => look(e.clientX, e.clientY), { passive: true })
addEventListener('pointerdown', e => look(e.clientX, e.clientY), { passive: true })
function views(e) { const k = S.norm(S.about(e)); return k ? S.visible().filter(x => S.norm(S.about(x)) === k) : [] }
function item(e, inThing) {
  const first = e.content.match(/\(oorish:([0-9a-f]{64})\)/), n = inThing ? 0 : views(e).length, a = S.about(e), r = S.reactCount(S.addr(e))
  return h('article', { class: 'item' },
    h('a', { href: link(e), class: 'hit' }, first ? photo(e, first[1], '', 'cover') : null, h('h3', {}, S.tag(e, 'title')), h('p', {}, plain(e).slice(0, 220))),
    h('div', { class: 'by' }, face(e.pubkey, 34), h('a', { href: '#/p/' + e.pubkey }, name(e.pubkey)), h('time', {}, when(S.pub(e))), r ? h('span', { class: 'rc' }, '👀 ' + r) : null),
    !inThing && a ? h('a', { class: 'thing', href: th(a) }, a, n > 1 ? h('span', {}, t('views', n)) : null) : null)
}
const seeds = () => h('section', { class: 'empty' }, h('h2', {}, t('empty')), h('p', {}, t('emptyP')), h('div', { class: 'seeds' }, t('seeds').map(s => h('a', { href: '#/w/new/' + encodeURIComponent(s) }, s))))
const isIos = /iP(hone|ad|od)/.test(navigator.userAgent) && !navigator.standalone && !window.OorishApp

// ——— экраны
const V = {
  '': () => { const l = S.visible(); return [top(), hero(), isIos && !l.length ? h('p', { class: 'note' }, t('ios')) : null, l.length ? h('main', { class: 'list' }, l.slice(0, limit).map(e => item(e))) : seeds(), tabs('feed')] },
  things: () => {
    const m = new Map(); S.visible().forEach(e => { const a = S.about(e), k = S.norm(a); if (k) { const o = m.get(k) || { a, n: 0 }; o.n++; m.set(k, o) } })
    const l = [...m.values()].sort((a, b) => b.n - a.n)
    return [top(), h('h1', { class: 'big' }, t('things')), l.length ? h('main', { class: 'words' }, l.map(o => h('a', { href: th(o.a) }, h('b', {}, o.a), h('span', {}, t('views', o.n))))) : [h('p', { class: 'note' }, t('noneT')), seeds()], tabs('things')]
  },
  t: k => { const l = S.visible().filter(e => S.norm(S.about(e)) === k), a = l.length ? S.about(l[l.length - 1]) : k
    return [bar(), h('div', { class: 'thead' }, h('div', { class: 'eyes', html: EYES }), h('h1', {}, a), h('p', {}, t('views', l.length))), h('main', { class: 'list' }, l.map(e => item(e, 1))),
      h('div', { class: 'foot' }, h('a', { class: 'btn main', href: '#/w/new/' + encodeURIComponent(a) }, t('mine')))] },
  people: () => { const m = new Map(); S.visible().forEach(e => m.set(e.pubkey, (m.get(e.pubkey) || 0) + 1))
    return [top(), h('h1', { class: 'big' }, t('people')), m.size ? h('main', { class: 'folk' }, [...m].sort((a, b) => b[1] - a[1]).map(([p, n]) => h('a', { href: '#/p/' + p }, face(p, 64), h('div', {}, h('b', {}, name(p)), h('span', {}, S.prof(p).about || t('views', n)))))) : h('p', { class: 'note' }, t('noneP')), tabs('people')] },
  p: p => [bar(p !== N.me && h('button', { class: 'round', type: 'button', 'aria-label': t('more'), onclick: () => { const d = sheet(btn(t('mute'), async () => { await S.mute(p); d.close(); go('#/') }, 'row')) } }, svg(I.more))),
    h('div', { class: 'who' }, face(p, 120), h('h1', {}, name(p)), h('p', {}, S.prof(p).about || '')), h('main', { class: 'list' }, S.visible().filter(e => e.pubkey === p).map(e => item(e)))],
  a: (p, d) => {
    const e = S.arts.get(p + ':' + d)
    if (!e) { if (/^[0-9a-f]{64}$/.test(p) && !asked.has(p + d)) { asked.add(p + d); N.find(p, d) } return [bar(), h('p', { class: 'note' }, t('find'))] }
    const mine = p === N.me, a = S.about(e), oth = views(e).filter(x => x !== e), on = N.reacted(e), n = S.reactCount(S.addr(e))
    return [bar(h('button', { class: 'round', type: 'button', 'aria-label': t('share'), onclick: () => share(e) }, svg(I.share)),
      h('button', { class: 'round', type: 'button', 'aria-label': t('more'), onclick: () => menu(e, mine) }, svg(I.more))),
      h('main', { class: 'read', lang: S.tag(e, 'l') || null }, a ? h('a', { class: 'thing', href: th(a) }, a) : null, h('h1', {}, S.tag(e, 'title')),
        h('div', { class: 'by' }, face(p, 44), h('a', { href: '#/p/' + p }, name(p)), h('time', {}, when(S.pub(e)))),
        mine && N.waiting(e) ? h('p', { class: 'local' }, t('local')) : null, prose(e)),
      h('div', { class: 'react' }, h('button', { type: 'button', class: 'btn see' + (on ? ' on' : ''), 'aria-pressed': String(on), onclick: () => N.react(e).then(draw) }, h('span', {}, '👀'), t('react'), n ? h('b', {}, n) : null),
        a ? h('a', { class: 'btn', href: '#/w/new/' + encodeURIComponent(a) }, t('mine')) : null),
      oth.length ? h('section', { class: 'list oth' }, h('h2', {}, t('others')), oth.slice(0, 10).map(x => item(x, 1))) : null]
  },
  me: () => {
    const p = S.prof(N.me), nm = h('input', { value: p.name || '', maxlength: 60, placeholder: t('name'), 'aria-label': t('name') }), ab = h('input', { value: p.about || '', maxlength: 160, placeholder: t('bio'), 'aria-label': t('bio') })
    const my = S.visible().filter(e => e.pubkey === N.me), dr = Object.entries(drafts)
    return [top(), h('main', { class: 'mine' }, h('div', { class: 'who' }, face(N.me, 120)), nm, ab, btn(t('save'), async () => { await N.saveProf(nm.value.trim(), ab.value.trim()); toast(t('savedP')) }, 'main'),
      dr.length ? h('section', {}, h('h2', {}, t('drafts')), dr.map(([k, d]) => h('a', { class: 'row', href: '#/w/' + k }, d.title || d.about || t('untitled')))) : null,
      my.length ? h('section', {}, h('h2', {}, t('myS')), my.map(e => h('a', { class: 'row', href: link(e) }, S.tag(e, 'title')))) : null,
      h('section', {}, h('h2', {}, t('lang')), h('div', { class: 'seg' }, Object.entries(LANGS).map(([k, v]) => h('button', { type: 'button', 'aria-pressed': String(k === lang), onclick: async () => { setLang(k); await S.kv.set('lang', k); draw() } }, v)))),
      h('section', {}, h('h2', {}, t('key')), h('p', {}, t('keyP')), btn(t('keyC'), () => copy(N.exportKey(), t('copiedK'))), btn(t('keyI'), keyIn)),
      h('section', {}, h('h2', {}, t('how')), h('p', {}, t('howP')), isIos ? h('p', {}, t('ios')) : null, S.muted.size || S.hidden.size ? btn(t('showH'), () => S.unmuteAll()) : null)), tabs('me')]
  }
}
const asked = new Set()
let limit = 40, drafts = {}; const trail = []
function keyIn() {
  const i = h('input', { type: 'password', autocomplete: 'off', placeholder: t('keyPh'), 'aria-label': t('keyI') }), er = h('p', { class: 'err' })
  sheet(h('h2', {}, t('keyI')), h('p', {}, t('keyW')), i, er, btn(t('go'), async () => { try { await N.importKey(i.value); location.hash = '#/me'; location.reload() } catch { er.textContent = t('keyBad') } }, 'main'))
}
async function copy(s, msg) { try { await navigator.clipboard.writeText(s) } catch { const a = h('textarea', {}, s); document.body.append(a); a.select(); document.execCommand('copy'); a.remove() } toast(msg) }
function share(e) {
  const url = SITE + link(e), title = S.tag(e, 'title')
  if (window.OorishApp) return window.OorishApp.share(title, url)
  if (navigator.share) return navigator.share({ title, url }).catch(() => {})
  copy(url, t('copied'))
}
function menu(e, mine) {
  const a = S.addr(e)
  const d = sheet(mine ? [btn(t('edit'), () => { d.close(); editArt(e) }, 'row'), btn(t('del'), () => { d.close()
    const q = sheet(h('h2', {}, t('delQ')), h('p', {}, t('delP')), btn(t('del'), async () => { await N.remove(e); q.close(); go('#/') }, 'main'), btn(t('cancel'), () => q.close())) }, 'row')]
    : [btn(t('hide'), async () => { await S.hide(a); d.close(); go('#/') }, 'row'), btn(t('mute'), async () => { await S.mute(e.pubkey); d.close(); go('#/') }, 'row')])
}

// ——— редактор
const saveD = () => S.kv.set('drafts', drafts)
const newId = () => [...crypto.getRandomValues(new Uint8Array(5))].map(x => x.toString(36).padStart(2, '0')).join('').slice(0, 9)
async function editArt(e) {
  const d = S.tag(e, 'd'), bl = []
  for (const b of e.content.split(/\n{2,}/)) { const m = b.trim().match(PIC), p = m && picTag(e, m[2])
    if (p) bl.push({ h: p[1], w: +p[2], ht: +p[3], tiny: p[4], cap: m[1], sent: true }); else if (bl.length && bl.at(-1).s != null) bl.at(-1).s += '\n\n' + b; else bl.push({ s: b }) }
  if (!bl.length || bl.at(-1).s == null) bl.push({ s: '' })
  drafts[d] = { title: S.tag(e, 'title'), about: S.about(e), bl }; await saveD(); go('#/w/' + d)
}
async function shrink(file) {
  const u = URL.createObjectURL(file), im = new Image(); im.src = u; await im.decode()
  const mk = (max, q) => { const k = Math.min(1, max / Math.max(im.naturalWidth, im.naturalHeight)), c = document.createElement('canvas')
    c.width = Math.max(1, Math.round(im.naturalWidth * k)); c.height = Math.max(1, Math.round(im.naturalHeight * k))
    const x = c.getContext('2d'); x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height); x.drawImage(im, 0, 0, c.width, c.height)
    return q ? { c, url: c.toDataURL('image/jpeg', q) } : { c } }
  const b64 = s => s.slice(s.indexOf(',') + 1)
  const { c } = mk(1600), blob = await new Promise(r => c.toBlob(r, 'image/jpeg', .82)), buf = await blob.arrayBuffer(), hash = await S.sha(buf)
  let small; for (const [m, q] of [[640, .6], [560, .5], [440, .45], [320, .4]]) { small = b64(mk(m, q).url); if (small.length < 46000) break }
  const r = { h: hash, w: c.width, ht: c.height, tiny: mk(20, .5).url, small, cap: '' }
  await S.blobs.put(hash, buf, true); URL.revokeObjectURL(u); return r
}
function editor(id, seed) {
  if (id === 'new') { id = newId(); drafts[id] = { title: '', about: seed || '', bl: [{ s: '' }] }; history.replaceState(null, '', '#/w/' + id); here = location.hash; trail[trail.length - 1] = here }
  const d = drafts[id]; if (!d) { go('#/me'); return [] }
  let st, cur = null; const note = h('span', { class: 'saved' })
  const keep = () => { clearTimeout(st); st = setTimeout(async () => { if (drafts[id]) { await saveD(); note.textContent = t('saved') } }, 500) }
  const grow = a => { a.style.height = 'auto'; a.style.height = a.scrollHeight + 'px' }
  const area = (v, ph, cls, f) => { const a = h('textarea', { rows: 1, placeholder: ph, class: cls, 'aria-label': ph, oninput: () => { f(a.value); grow(a); keep() } }); a.value = v; requestAnimationFrame(() => grow(a)); return a }
  const body = h('div', { class: 'blocks' })
  const paint = foc => {
    body.replaceChildren(...d.bl.map((b, i) => {
      if (b.s != null) { const a = area(b.s, i === 0 || d.bl.length === 1 ? t('bodyP') : '…', 'tx', v => b.s = v); a.addEventListener('focus', () => cur = [i, a]); if (foc === i) requestAnimationFrame(() => a.focus()); return a }
      const im = h('img', { alt: b.cap, width: b.w, height: b.ht, src: b.tiny }); N.picture(b.h, N.me, u => im.src = u)
      return h('figure', { style: `--r:${b.w}/${b.ht}` }, im, h('button', { type: 'button', class: 'round del', 'aria-label': t('del'), onclick: () => { d.bl.splice(i, 1); if (d.bl[i - 1]?.s != null && d.bl[i]?.s != null) { d.bl[i - 1].s = [d.bl[i - 1].s, d.bl[i].s].filter(Boolean).join('\n\n'); d.bl.splice(i, 1) } keep(); paint() } }, svg(I.x)),
        area(b.cap, t('capP'), 'cap', v => b.cap = v.replace(/[\]\n[]/g, ' ')))
    }))
  }
  const file = h('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true, onchange: async () => {
    const fs = [...file.files]; file.value = ''
    for (const f of fs) { try { const p = await shrink(f); let i = cur ? cur[0] : d.bl.length - 1; const b = d.bl[i]
      if (b?.s != null) { const pos = cur ? cur[1].selectionStart : b.s.length, l = b.s.slice(0, pos).trimEnd(), r = b.s.slice(pos).trimStart(); d.bl.splice(i, 1, ...(l ? [{ s: l }] : []), p, { s: r }); i = d.bl.indexOf(p) + 1 } else d.bl.push(p, { s: '' })
      cur = null; keep(); paint(i) } catch (e) { toast(String(e.message || e)) } } } })
  const pre = m => () => { const i = cur ? cur[0] : d.bl.findLastIndex(b => b.s != null), a = body.children[i], b = d.bl[i]; if (!b) return
    const at = cur ? a.selectionStart : b.s.length, l = b.s.slice(0, at).trimEnd(), r = b.s.slice(at).trimStart(); b.s = (l ? l + '\n\n' : '') + m + r; a.value = b.s; grow(a); a.focus(); const c = b.s.length - r.length; a.setSelectionRange(c, c); keep() }
  const done = async () => {
    const txt = d.bl.map(b => b.s != null ? b.s.trim() : `![${b.cap.trim()}](oorish:${b.h})`).filter(Boolean).join('\n\n')
    if (!d.about.trim()) { toast(t('needA')); return abI.focus() } if (!d.title.trim()) { toast(t('needT')); return ti.focus() }
    if (!txt) return toast(t('needB')); if (txt.length > S.MAX_TEXT || new TextEncoder().encode(txt).length > 56000) return toast(t('long'))
    if (!S.prof(N.me).name) { const ok = await ask(); if (!ok) return }
    pb.disabled = true
    try { const e = await N.publish({ d: id, title: d.title.trim(), about: d.about.trim(), body: txt, pics: d.bl.filter(b => b.h), lang })
      clearTimeout(st); delete drafts[id]; await saveD(); navigator.storage?.persist?.(); toast(t('pubd')); history.replaceState(null, '', link(e)); trail.pop(); here = null; route() } catch (e) { toast(String(e)); pb.disabled = false }
  }
  const ask = () => new Promise(r => { const i = h('input', { maxlength: 60, placeholder: t('name'), 'aria-label': t('name') }); let ok = false
    const s = sheet(h('h2', {}, t('who')), i, btn(t('publish'), async () => { if (!i.value.trim()) return i.focus(); await N.saveProf(i.value.trim(), ''); ok = true; s.close() }, 'main')); s.addEventListener('close', () => r(ok)); i.focus() })
  const abI = h('input', { class: 'ab', value: d.about, maxlength: 40, placeholder: t('aboutP'), 'aria-label': t('aboutL'), oninput: () => { d.about = abI.value; keep() } })
  const ti = area(d.title, t('titleP'), 'ti', v => { d.title = v.replace(/\n/g, ' ').slice(0, 160) }), pb = btn(t('publish'), done, 'main sm')
  paint(); const keepF = f => h('button', { type: 'button', onpointerdown: e => e.preventDefault(), onclick: f[1] }, f[2] ? svg(f[2]) : null, f[0])
  return [bar(note, pb), h('main', { class: 'edit' }, h('label', {}, t('aboutL'), abI), ti, body, file), h('div', { class: 'tools' }, [[t('pic'), () => file.click(), I.pic], [t('head'), pre('## ')], [t('quote'), pre('> ')]].map(keepF))]
}

// ——— переходы
let here = null; const pos = {}
const parse = () => (location.hash.slice(2) || '').split('/').map(x => { try { return decodeURIComponent(x) } catch { return x } })
function route() {
  const same = here === location.hash && here !== null; if (here !== null && !same) pos[here] = scrollY
  const [r, ...a] = parse(), y = same ? scrollY : pos[location.hash] || 0
  if (!same) { if (trail.at(-2) === location.hash) trail.pop(); else trail.push(location.hash); if (r === '') limit = 40; document.querySelectorAll('dialog').forEach(d => d.close()) }
  here = location.hash; ed = r === 'w'
  const v = ed ? editor(...a) : (V[r] || V[''])(...a)
  app.className = 'v-' + (r || 'home'); app.replaceChildren(...v.flat(9).filter(Boolean)); scrollTo(0, y)
}
let ed = false
function draw() { if (ed || document.querySelector('dialog[open]') || /INPUT|TEXTAREA/.test(document.activeElement?.tagName)) return refreshNet(); here = location.hash; route() }
function refreshNet() { const n = document.querySelector('.net'); if (n) n.replaceWith(net()) }
addEventListener('hashchange', () => { if (here !== location.hash) route() })
addEventListener('scroll', () => { look(innerWidth / 2 + Math.sin(scrollY / 90) * 300, innerHeight * .2 + scrollY)
  const [r] = parse(); if (!r && innerHeight + scrollY > document.body.scrollHeight - 800 && limit < S.arts.size) { limit += 40; draw() } }, { passive: true })

;(async () => {
  await S.open(); await N.init(); drafts = await S.kv.get('drafts') || {}
  for (const k in drafts) if (!drafts[k].title && drafts[k].bl.every(b => !b.s && !b.h)) delete drafts[k]
  setLang(await S.kv.get('lang') || (navigator.languages || [navigator.language]).map(l => l.slice(0, 2)).find(l => LANGS[l]) || 'en')
  route(); S.onChange(draw); N.onNet(() => { refreshNet(); if (parse()[0] === 'a') draw() }); N.start()
  // системная кнопка «Назад» в Android: сначала закрыть лист, потом шаг назад, потом выход
  window.__oorishBack = () => { const d = document.querySelector('dialog[open]'); if (d) { d.close(); return true } if (trail.length > 1) { history.back(); return true } if (parse()[0]) { go('#/'); return true } return false }
  window.__oorish = { peers: () => N.peers, arts: () => S.arts.size, relays: () => N.status() }
  if ('serviceWorker' in navigator && !window.OorishApp && location.protocol === 'https:' || location.hostname === 'localhost') navigator.serviceWorker?.register('sw.js').catch(() => {})
})()
