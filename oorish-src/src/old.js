// Чего не хватает движкам постарше (Android WebView до 122, iPhone до iOS 17.4)
Promise.withResolvers ||= function () { let resolve, reject; const promise = new this((a, b) => { resolve = a; reject = b }); return { promise, resolve, reject } }
AbortSignal.any ||= function (list) {
  const c = new AbortController(); for (const s of list) { if (s.aborted) { c.abort(s.reason); break } s.addEventListener('abort', () => c.abort(s.reason), { once: true, signal: c.signal }) } return c.signal
}
AbortSignal.timeout ||= function (ms) { const c = new AbortController(); setTimeout(() => c.abort(new DOMException('timeout', 'TimeoutError')), ms); return c.signal }
const P = Set.prototype
P.difference ||= function (o) { return new Set([...this].filter(x => !o.has(x))) }
P.intersection ||= function (o) { return new Set([...this].filter(x => o.has(x))) }
P.union ||= function (o) { return new Set([...this, ...o]) }
Array.prototype.findLastIndex ||= function (f) { for (let i = this.length - 1; i >= 0; i--) if (f(this[i], i, this)) return i; return -1 }
