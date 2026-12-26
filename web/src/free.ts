import type { Channel } from './types'

/** Port of Free.kt's parser: iptv-org style M3U -> channels + categories (most populated first). */

/** FNV-1a 64 over UTF-16 units, as in the Android app, so a channel keeps its id across playlist refreshes.
 * Done as 32-bit hi/lo halves (not native `bigint`) because some real Tizen TVs (5.0, Chromium 63) predate
 * BigInt (Chromium 67+) -- a `123n` literal is a SyntaxError there, not something a runtime polyfill can fix. */
function fnvIdHex(s: string): string {
  let hi = 0xcbf29ce4, lo = 0x84222325
  const P_HI = 0x100, P_LO = 0x1b3 // FNV prime 0x100000001b3 = P_HI*2^32 + P_LO
  for (let i = 0; i < s.length; i++) {
    lo = (lo ^ s.charCodeAt(i)) >>> 0
    const productLo64 = lo * P_LO // exact in a double: lo < 2^32, P_LO small
    const newLo = productLo64 >>> 0
    const carry = Math.floor(productLo64 / 4294967296)
    hi = (hi * P_LO + lo * P_HI + carry) >>> 0
    lo = newLo
  }
  // >> 1n on the 64-bit value, then hex, matching the old bigint.toString(16)
  const shiftedLo = ((lo >>> 1) | ((hi & 1) << 31)) >>> 0
  const shiftedHi = hi >>> 1
  return shiftedHi === 0 ? shiftedLo.toString(16) : shiftedHi.toString(16) + shiftedLo.toString(16).padStart(8, '0')
}

const attr = (line: string, k: string) => {
  const m = new RegExp(k + '="([^"]*)"').exec(line)
  return m ? m[1].trim() : ''
}
const QUALITY = /\s*\((\d{3,4})p\)\s*$/
const TAGS = /\s*\[[^\]]*]/g

export interface Parsed { channels: Channel[]; cats: string[] }

/** Returns null when the text has no playable channels. YouTube and non-http entries are skipped (the player can't play them).
 * [idPrefix] keeps a second playlist's (e.g. Custom's) ids in their own namespace, distinct from this one's. */
export function parseM3u(text: string, idPrefix = 'f'): Parsed | null {
  interface Raw { id: string; name: string; cat: string; hd: boolean; logo: string; url: string; ua: string; ref: string }
  const raw: Raw[] = []
  const seen = new Set<string>()
  let info: string | null = null, ua = '', ref = ''
  for (const l of text.split(/\r?\n/)) {
    const line = l.trim()
    if (line.startsWith('#EXTINF')) { info = line; ua = ''; ref = ''; continue }
    if (line.startsWith('#EXTVLCOPT:')) {
      const kv = line.replace('#EXTVLCOPT:', '')
      const k = kv.split('=')[0].trim()
      const v = kv.substring(kv.lastIndexOf(k + '=') + k.length + 1).trim() // some lists repeat the key
      if (k === 'http-user-agent') ua = v; else if (k === 'http-referrer') ref = v
      continue
    }
    if (line === '' || line.startsWith('#')) continue
    if (info === null) continue
    const i = info; info = null
    if (!/^https?:/i.test(line) || line.includes('youtube.com') || line.includes('youtu.be')) continue
    let name = i.substring(i.indexOf(',', i.lastIndexOf('"') + 1) + 1).replace(TAGS, '').trim()
    const q = parseInt((QUALITY.exec(name) || [])[1] || '0', 10) || 0
    name = name.replace(QUALITY, '').trim()
    if (!name) continue
    const id = idPrefix + fnvIdHex(attr(i, 'tvg-id') + '|' + name)
    if (seen.has(id)) continue
    seen.add(id)
    const cat = attr(i, 'group-title').split(';')[0].trim() || 'General'
    raw.push({ id, name, cat, hd: q >= 720, logo: attr(i, 'tvg-logo'), url: line, ua, ref })
  }
  if (!raw.length) return null
  const counts = new Map<string, number>()
  raw.forEach((r) => counts.set(r.cat, (counts.get(r.cat) || 0) + 1))
  const cats = Array.from(counts.entries()).sort((a, b) => b[1] - a[1]).map((e) => e[0])
  const channels = raw.map((r, n): Channel => ({ id: r.id, name: r.name, order: n, lang: -(cats.indexOf(r.cat) + 1), hd: r.hd, logo: r.logo, url: r.url, ua: r.ua, ref: r.ref, cat: 0, premium: false }))
  return { channels, cats }
}

/** ISO 639-3 file names of iptv-org's per-language lists, by Jio language id. */
export const LANG_FILES: Record<number, string> = {
  1: 'hin', 2: 'mar', 3: 'pan', 4: 'urd', 5: 'ben', 6: 'eng', 7: 'mal', 8: 'tam', 9: 'guj', 10: 'ori', 11: 'tel', 12: 'bho', 13: 'kan', 14: 'asm', 15: 'nep', 16: 'fra',
}

// ------------------------------------------------------------------ state (port of the Free object in Free.kt)
import { text as fetchText } from './api'
import { Store } from './store'

/** Admin-curated channel list, merged server-side from Supabase; no longer user-editable (see custom.ts for that). */
export const FREE_SOURCE_URL = 'https://oqqvqxdrhuaiyldqmlii.supabase.co/functions/v1/free-playlist'

export const SIX_H = 6 * 3600_000
export function hash(s: string): string { let x = 0; for (let i = 0; i < s.length; i++) x = (x * 31 + s.charCodeAt(i)) | 0; return (x >>> 0).toString(16) }

export async function cachedText(url: string, force: boolean, keyPrefix = 'fm:'): Promise<string> {
  const k = keyPrefix + hash(url)
  const at = Number(Store.str(k + ':t') || 0)
  const hit = Store.str(k)
  if (!force && hit && Date.now() - at < SIX_H) return hit
  try {
    const t = await fetchText(url)
    if (t.trim().indexOf('#EXTM3U') !== 0) throw new Error('Not a playlist')
    try { Store.put(k, t); Store.put(k + ':t', String(Date.now())) } catch { /* storage full: still use it this session */ }
    return t
  } catch (e) { if (hit) return hit; throw e } // a stale list beats no list
}

export const Free = {
  channels: [] as Channel[],
  cats: [] as string[],
  loading: false,
  error: '' as string,
  langIds: null as Set<string> | null,
  langKey: '',

  catName(lang: number): string { return this.cats[-lang - 1] || 'Free' },

  /** Free channels limited to the chosen languages; falls back to all if the language lists are missing or match nothing. */
  get shown(): Channel[] {
    const ids = this.langIds
    if (!ids || !this.channels.some((c) => ids.has(c.id))) return this.channels
    return this.channels.filter((c) => ids.has(c.id))
  },

  async load(force: boolean, done: () => void): Promise<void> {
    if (this.loading || (!force && this.channels.length)) return
    this.loading = true; this.error = ''; done()
    try {
      const p = parseM3u(await cachedText(FREE_SOURCE_URL, force))
      // A fetch that succeeds but parses to nothing (the admin list is genuinely empty) must clear the old list --
      // only a thrown exception (network down, etc.) falls back to the last-known-good list.
      if (p) { this.channels = p.channels; this.cats = p.cats }
      else { this.channels = []; this.cats = []; this.error = 'The playlist had no playable channels' }
    } catch (e) { this.error = (e as Error).message || 'Could not load the free channels' }
    this.loading = false; done()
  },

  /** Fetch iptv-org's per-language lists for the chosen languages (ids only are cached). Cheap to call repeatedly. */
  async loadLangs(done: () => void): Promise<void> {
    const codes = Store.langs.map((l) => LANG_FILES[l]).filter(Boolean).sort()
    const key = codes.join(',')
    if (key === this.langKey) return
    this.langKey = key
    if (!codes.length) { this.langIds = null; done(); return }
    const ids = new Set<string>(); let ok = false
    for (const c of codes) {
      try {
        const ck = 'fl:' + c
        const cached = Store.str(ck), at = Number(Store.str(ck + ':t') || 0)
        let list: string[]
        if (cached && Date.now() - at < SIX_H) list = cached.split(',')
        else {
          const p = parseM3u(await fetchText('https://iptv-org.github.io/iptv/languages/' + c + '.m3u'))
          list = p ? p.channels.map((x) => x.id) : []
          try { Store.put(ck, list.join(',')); Store.put(ck + ':t', String(Date.now())) } catch { /* ignore */ }
        }
        list.forEach((i) => ids.add(i)); ok = true
      } catch { /* try the others */ }
    }
    if (this.langKey !== key) return
    this.langIds = ok ? ids : null
    if (!ok) this.langKey = ''
    done()
  },
}
