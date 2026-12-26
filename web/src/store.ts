/** Everything persisted on the TV: session, favourites, choices. localStorage, with an in-memory fallback if it is unavailable. */
const mem: Record<string, string> = {}
let ls: Storage | null = null
try { ls = window.localStorage; ls.setItem('__t', '1'); ls.removeItem('__t') } catch { ls = null }

const get = (k: string): string => (ls ? ls.getItem(k) : mem[k]) || ''
const set = (k: string, v: string) => { if (ls) ls.setItem(k, v); else mem[k] = v }
const del = (k: string) => { if (ls) ls.removeItem(k); else delete mem[k] }

export const DEFAULT_PLAYLIST = 'https://iptv-org.github.io/iptv/countries/in.m3u'

function randomId(): string {
  const a = new Uint8Array(8)
  ;(window.crypto || (window as any).msCrypto).getRandomValues(a)
  return Array.from(a, (b) => ('0' + b.toString(16)).slice(-2)).join('')
}

/** Short, remote-readable code (e.g. "K3F9-QX2L") -- distinct from [Store.deviceId], which is Jio's own device
 * identifier. This one is purely for support: shown in Settings > About, and attached to every diagnostic log, so
 * a report can be matched back to one TV without needing session ids that change on every launch. */
function randomSupportCode(): string {
  const a = new Uint8Array(5) // 40 bits -> fits in 8 base-36 digits
  try { ((window as any).crypto || (window as any).msCrypto).getRandomValues(a) }
  catch { for (let i = 0; i < a.length; i++) a[i] = Math.floor(Math.random() * 256) } // no crypto on this device
  let n = 0
  for (const b of a) n = n * 256 + b
  const s = n.toString(36).toUpperCase().padStart(8, '0')
  return s.slice(0, 4) + '-' + s.slice(4)
}

export const Store = {
  get deviceId(): string { let d = get('deviceId'); if (!d) { d = randomId(); set('deviceId', d) } return d },
  /** See [randomSupportCode]. */
  get supportCode(): string { let d = get('supportCode'); if (!d) { d = randomSupportCode(); set('supportCode', d) } return d },
  get sso() { return get('sso') }, get auth() { return get('auth') }, get lb() { return get('lb') }, get refresh() { return get('refresh') },
  get uniqueId() { return get('uniqueId') }, get subscriberId() { return get('subscriberId') }, get uid() { return get('uid') },
  /** [refresh] is stored only when Jio sends a new one. */
  setAuth(a: string, refresh?: string) { set('auth', a); if (refresh) set('refresh', refresh) },
  get loggedIn() { return this.sso !== '' },
  get freeOnly() { return get('freeOnly') === '1' },
  set freeOnly(v: boolean) { if (v) set('freeOnly', '1'); else del('freeOnly') },
  /**
   * Ships diagnostic logs to the developer; off unless the user turns it on in Settings while reporting an issue.
   * Auto-expires 4h after being turned on, so a user who forgets to turn it back off doesn't ship logs forever.
   */
  get debugMode() {
    if (get('debugMode') !== '1') return false
    if (Date.now() - Number(get('debugModeAt') || 0) < 4 * 3600_000) return true
    del('debugMode'); del('debugModeAt')
    return false
  },
  set debugMode(v: boolean) { if (v) { set('debugMode', '1'); set('debugModeAt', String(Date.now())) } else { del('debugMode'); del('debugModeAt') } },
  /** Version of the disclaimer the user accepted (0 = never). */
  get disclaimerV() { return Number(get('disclaimerV') || 0) },
  set disclaimerV(v: number) { set('disclaimerV', String(v)) },
  get hasAccess() { return this.loggedIn || this.freeOnly },
  save(s: { sso: string; auth: string; refresh: string; lb: string; uniqueId: string; subscriberId: string; uid: string }) {
    for (const k of Object.keys(s) as Array<keyof typeof s>) set(k, s[k])
  },
  clear() { del('sso'); del('auth'); del('refresh') },

  /** Chosen Jio language ids. `langsDone` with an empty list means "all languages". */
  get langs(): number[] { return get('langs').split(',').map(Number).filter((n) => n > 0) },
  get langsDone() { return get('langsDone') === '1' },
  setLangs(l: number[]) { set('langs', l.join(',')); set('langsDone', '1') },

  /** Header tab the app opens on (Settings, Startup). */
  get startTab(): string { return get('startTab') || 'home' },
  set startTab(v: string) { set('startTab', v) },

  /** Favourite categories (Jio genre ids), most wanted first: Home lists its rows in this order. */
  get genres(): number[] { return get('genres').split(',').map(Number).filter((n) => n > 0) },
  setGenres(g: number[]) { set('genres', g.join(',')) },

  get playlistUrl() { return get('playlist') || DEFAULT_PLAYLIST },
  set playlistUrl(v: string) { set('playlist', v) },

  /** The viewer's own M3U link, shown under "My Playlist"; empty means none set. */
  get customPlaylistUrl() {
    if (get('customMigrated') !== '1') {
      const old = get('playlist')
      if (old && old !== DEFAULT_PLAYLIST) set('customPlaylist', old)
      set('customMigrated', '1')
    }
    return get('customPlaylist')
  },
  set customPlaylistUrl(v: string) { set('customPlaylist', v) },
  get customPlaylistName() { return get('customPlaylistName') },
  set customPlaylistName(v: string) { set('customPlaylistName', v) },

  audioPref(id: string) { return get('aud.' + id) },
  setAudioPref(id: string, v: string) { set('aud.' + id, v) },
  clearAudioPrefs() { if (ls) Object.keys(ls).filter((k) => k.startsWith('aud.')).forEach((k) => ls!.removeItem(k)); else Object.keys(mem).filter((k) => k.startsWith('aud.')).forEach((k) => delete mem[k]) },

  // generic string/JSON helpers for the catalogue (favourites, recents, scan cache, "may not play")
  str: get, put: set, remove: del,
  json<T>(k: string, fallback: T): T { try { const v = get(k); return v ? (JSON.parse(v) as T) : fallback } catch { return fallback } },
  putJson(k: string, v: unknown) { set(k, JSON.stringify(v)) },
}
