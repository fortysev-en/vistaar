import Hls from 'hls.js'
import * as Api from './api'
import { Epg } from './catalog'
import { Platform } from './platform'
import { Store } from './store'
import { remoteLog } from './remotelog'
import { applyShakaRequestFilter, createFetchRelayPlugin, createLicenseRelayPlugin, describeShakaError, RELAY_FETCH_SCHEME, RELAY_SCHEME, toRelayFetchUrl, toRelayUrl } from './shaka'
import { StallWatchdog } from './stallwatchdog'
import { patchXhrTimeoutEnforcement } from './xhrtimeout'
import { LANG_CODES, type Channel, type Play, type Program } from './types'

/** Stream lookup and playback (port of Streams.kt + the player/preview wiring). Jio HLS goes through hls.js; free streams use the TV's own player. */

export interface Resolved { cur: Program | null; nxt: Program | null; play: Play; at: number }

/** Looks up the guide and stream URL for [ch]. Free channels play their own URL. */
export async function resolve(ch: Channel): Promise<Resolved> {
  if (ch.url) return { cur: null, nxt: null, play: { url: ch.url, dash: ch.url.split('?')[0].slice(-4) === '.mpd', license: '' }, at: Date.now() }
  const epg = await Epg.load(ch.id)
  const cur = Epg.now(epg)
  return { cur, nxt: Epg.next(epg), play: await Api.streamUrl(ch, cur), at: Date.now() }
}

/** Catch-up playback of a specific past programme, bypassing the live now-playing lookup. */
export async function resolveCatchup(ch: Channel, p: Program): Promise<Resolved> {
  return { cur: p, nxt: null, play: await Api.catchupUrl(ch, p), at: Date.now() }
}

/** Jio puts a token in the master playlist URL and wants it on every later request; browsers can't replay the CDN cookie, but the raw token works as a query. */
export const tokenOf = (url: string) => { const m = /[?&]__hdnea__=([^&]+)/.exec(url); return m ? m[1] : '' }
export const withToken = (u: string, tok: string) => (tok && u.indexOf('__hdnea__') < 0 ? u + (u.indexOf('?') < 0 ? '?' : '&') + '__hdnea__=' + tok : u)

/** hls.js's bare `details` string (e.g. "fragParsingError") gives no clue which segment or why; add the fragment's sequence number, HTTP response, and the underlying error's own message. */
function hlsErrorDetail(d: any): string {
  let s = d.details
  if (d.frag) s += ' sn=' + d.frag.sn
  if (d.response) s += ' http=' + d.response.code
  if (d.reason) s += ' reason=' + d.reason
  if (d.error && d.error.message) s += ' err=' + d.error.message
  return s
}

function b64ToBuf(b64: string): ArrayBuffer {
  const bin = atob(b64); const u = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i)
  return u.buffer
}

/** Luna's bridge only carries JSON strings, so the raw Widevine challenge/license bytes travel as base64. */
export function bufToB64(buf: ArrayBuffer): string {
  const u = new Uint8Array(buf)
  let bin = ''
  for (let i = 0; i < u.length; i++) bin += String.fromCharCode(u[i])
  return btoa(bin)
}

interface ShakaTrack { id: number; active: boolean; height: number | null; bandwidth: number }
interface ShakaAudioTrack { active: boolean; language: string; label: string | null }
interface ShakaPlayerLike {
  configure(config: unknown): boolean
  getConfiguration(): { abr: { enabled: boolean } }
  getNetworkingEngine(): { registerRequestFilter(f: (type: number, request: unknown) => void): void } | null
  addEventListener(type: string, listener: (e: unknown) => void): void
  attach(video: HTMLVideoElement): Promise<void>
  load(uri: string): Promise<void>
  destroy(): Promise<void>
  getVariantTracks(): ShakaTrack[]
  selectVariantTrack(track: ShakaTrack, clearBuffer?: boolean): void
  getAudioTracks(): ShakaAudioTrack[]
  selectAudioTrack(track: ShakaAudioTrack, safeMargin?: number): void
}

let shakaSetupDone = false
// registerScheme is global/static, not per-player, but the channel's auth headers (and which channel's logs these
// are) change on every load() -- this lets the one scheme plugin registered below always relay, and log, for
// whichever channel is currently loading.
let currentRelayHeaders: Record<string, string> = {}
let currentRelayChannelName = ''

function ensureShakaSetup(shaka: any) {
  if (shakaSetupDone) return
  shakaSetupDone = true
  // Shaka prefers window.fetch() over XHR for every request by default; fetch() to Jio's CDN is already known to
  // get silently refused on real Tizen hardware (see fetchKeyViaXhr above), which never surfaces as a Shaka error,
  // just an indefinite hang. APPLICATION is Shaka's highest scheme priority, reserved for exactly this kind of
  // app-level override, so it always wins over Shaka's own built-in fetch plugin.
  const APPLICATION = shaka.net.NetworkingEngine.PluginPriority.APPLICATION
  shaka.net.NetworkingEngine.registerScheme('http', shaka.net.HttpXHRPlugin.parse, APPLICATION, true)
  shaka.net.NetworkingEngine.registerScheme('https', shaka.net.HttpXHRPlugin.parse, APPLICATION, true)
  shaka.net.NetworkingEngine.registerScheme(RELAY_SCHEME, createLicenseRelayPlugin({
    relay: (url, headers, base64) => {
      remoteLog('player', 'relay_license_call', currentRelayChannelName + ': posting to ' + url)
      return Platform.relay('postBytes', { url, headers, base64 }).then((res) => {
        remoteLog('player', 'relay_license_result', currentRelayChannelName + ': returnValue=' + (res && res.returnValue) + ' status=' + (res && res.status) + ' errorText=' + (res && res.errorText))
        return res
      }, (e) => { remoteLog('player', 'relay_license_call_failed', String((e as Error) && (e as Error).message || e)); throw e })
    },
    headers: () => currentRelayHeaders,
    bufToB64, b64ToBuf,
    AbortableOperation: shaka.util.AbortableOperation,
  }))
  shaka.net.NetworkingEngine.registerScheme(RELAY_FETCH_SCHEME, createFetchRelayPlugin({
    relay: (url) => Platform.relay('fetchBytes', { url }),
    b64ToBuf,
    AbortableOperation: shaka.util.AbortableOperation,
  }))
}

/**
 * Tizen has no helper service for the key fetch. fetch() from a real Tizen webview gets refused by Jio's backend in
 * cases where an identical request works over XMLHttpRequest or a native stack -- some lower-level difference
 * (most likely TLS/connection fingerprinting) that header spoofing alone doesn't explain. XHR is the other request
 * primitive Tizen's older Chromium build offers, and it goes through a different path internally, so it's worth
 * trying here instead of fetch() for just this one request.
 */
export function fetchKeyViaXhr(url: string, headers: Record<string, string>): Promise<ArrayBuffer> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('GET', url, true)
    xhr.responseType = 'arraybuffer'
    for (const k of Object.keys(headers)) xhr.setRequestHeader(k, headers[k])
    xhr.onload = () => {
      if (xhr.status < 200 || xhr.status > 299) return reject(new Error('key HTTP ' + xhr.status))
      const data = xhr.response as ArrayBuffer
      if (!data || !data.byteLength) return reject(new Error('key response was empty'))
      resolve(data)
    }
    xhr.onerror = () => reject(new Error('key HTTP 0'))
    xhr.send()
  })
}

export interface Level { index: number; height: number; bitrate: number }
export interface AudioOpt { index: number; name: string; key: string; selected: boolean }

export class Engine {
  hls: Hls | null = null
  shaka: ShakaPlayerLike | null = null
  gen = 0
  ch: Channel | null = null
  onFirstFrame: (() => void) | null = null
  onError: ((msg: string) => void) | null = null
  onTracks: (() => void) | null = null
  private audioApplied = ''
  // Polls the element directly instead of trusting hls.js/dash.js to report trouble -- our CDN/Widevine hangs on
  // webOS have repeatedly turned out to be cases where neither library ever fires an error/timeout event at all.
  // Covers both a stream that never starts and one that silently freezes after playing fine for a while, which the
  // single startup-only setTimeout this replaced had no way to catch.
  private readonly watchdog: StallWatchdog
  private stopping = false

  constructor(public video: HTMLVideoElement, private preview = false) {
    this.watchdog = new StallWatchdog({
      probe: () => ({ currentTime: video.currentTime, readyState: video.readyState, networkState: video.networkState, paused: video.paused, seeking: video.seeking }),
      onStalled: (reason) => this.logError(reason === 'timeout' ? 'Timed out waiting for playback to start' : 'Playback stalled'),
    })
    video.addEventListener('playing', () => { if (this.onFirstFrame) this.onFirstFrame() })
    // used to only forward this for free (direct-<video>-src) channels, on the assumption hls.js/dash.js always
    // report their own failures -- but a CDM-level DRM failure (e.g. an HDCP/output-restricted key status) can set
    // video.error without either library's own error event ever firing, silently freezing playback with no retry
    video.addEventListener('error', () => { if (!this.stopping && this.ch) this.logError('media error ' + (video.error ? video.error.code : '')) })
  }

  /** Every playback error passes through here so Debug mode sees it too, without each call site remembering to log. */
  private logError(msg: string) {
    remoteLog('player', 'error', (this.ch ? this.ch.name + ': ' : '') + msg)
    if (this.onError) this.onError(msg)
  }

  load(ch: Channel, r: Resolved) {
    this.stop(); this.ch = ch; this.audioApplied = ''
    const g = this.gen
    const v = this.video
    v.muted = this.preview
    // dash.js retries a failed MPD fetch 3 times by default (10s timeout + a short gap each = ~31s worst case), so
    // DASH channels get a longer startup budget than other streams to avoid tearing the player down before that
    // finishes.
    this.watchdog.start(r.play.dash ? 40_000 : 20_000)
    if (ch.url) { // third-party stream: no CORS needed, no Jio tokens ever sent
      // Chromium (desktop, Electron, and most TV WebKit builds) has no native HLS support in <video src>, so an
      // .m3u8 free-channel URL silently fails there (FFmpegDemuxer: open context failed) even though the exact
      // same code plays it fine on Safari/iOS, which does support it natively. Route those through hls.js, same
      // as Jio's own HLS channels below; anything else (direct mp4/ts) keeps using the plain <video> element.
      if (r.play.url.split('?')[0].slice(-5) === '.m3u8' && Hls.isSupported()) {
        const hls = new Hls({ enableWorker: false, maxBufferLength: this.preview ? 8 : 30, backBufferLength: 10 })
        this.hls = hls
        hls.on(Hls.Events.ERROR, (_e, d) => { if (d.fatal && g === this.gen) this.logError(hlsErrorDetail(d)) })
        hls.loadSource(r.play.url); hls.attachMedia(v); v.play().catch(() => {})
        return
      }
      v.src = r.play.url; v.play().catch(() => {}); return
    }
    // Diagnostic only, never blocks playback: on Tizen the manifest XHR has been failing with no HTTP status at
    // all (network failure or a CORS rejection -- JS can't tell which apart). The native relay (service.js) makes
    // the same request over a plain Node https client with no browser CORS model, so comparing its result against
    // the browser's own failure tells us whether this is a WebKit/CORS problem or the device really can't reach
    // the CDN at all.
    if (Platform.canRelay && Store.debugMode) {
      Platform.relay('fetchBytes', { url: r.play.url }).then((res) => {
        remoteLog('player', 'probe', (ch.name || '') + ': manifest via relay -> ' + (res && res.returnValue ? 'HTTP ' + res.status + ' (' + res.length + 'b)' : (res && res.errorText)))
      }).catch((e) => { remoteLog('player', 'probe', (ch.name || '') + ': manifest via relay failed: ' + String((e as Error) && (e as Error).message || e)) })
    }
    // webOS's native <video> pipeline has its own DASH demuxer (GStreamer, no browser XHR/CORS in the way), so
    // it doesn't hit the manifest-fetch flakiness Shaka/MSE does on this platform -- confirmed by a known webOS
    // IPTV player (github.com/lennylxx/webos-iptv-player/blob/main/docs/mpeg-dash.md): clear/PlayReady DASH goes
    // native there too, and only DRM that the native pipeline can't do standard EME for (Widevine, ClearKey)
    // goes through Shaka. r.play.license is empty for every Jio DASH channel that isn't Widevine-protected.
    if (r.play.dash && Platform.isWebOS && !r.play.license) {
      const source = document.createElement('source')
      source.src = r.play.url
      source.type = 'video/mp4;mediaOption=' + encodeURIComponent(JSON.stringify({ mediaTransportType: 'MPEG-DASH' }))
      v.appendChild(source)
      v.load(); v.play().catch(() => {})
      return
    }
    if (r.play.dash) return this.loadShaka(ch, r, g)
    const tok = tokenOf(r.play.url)
    const Base = (Hls as any).DefaultConfig.loader
    const chId = ch.id
    class KeyLoader extends Base {
      load(context: any, config: any, callbacks: any) {
        if (String(context.url).indexOf('.pkey') < 0) return super.load(context, config, callbacks)
        const t0 = performance.now()
        const done = (data: ArrayBuffer) => {
          const t1 = performance.now()
          callbacks.onSuccess({ url: context.url, data }, { aborted: false, loaded: data.byteLength, retry: 0, total: data.byteLength, chunkCount: 1, bwEstimate: 0, loading: { start: t0, first: t1, end: t1 }, parsing: { start: t1, end: t1 }, buffering: { start: 0, first: 0, end: 0 } }, context, null)
        }
        const fail = (e: unknown) => callbacks.onError({ code: 0, text: String((e as Error) && (e as Error).message) }, context, null, {})
        // Tizen has no helper service, and asking hls.js's own XHR loader to carry the auth headers (via xhrSetup) was
        // only ever "best effort" -- some never reached Jio's CDN, which is why encrypted channels 403'd on the key
        // fetch. A direct, authenticated request for just this one request carries them instead (see fetchKeyViaXhr).
        if (Platform.isTizen) {
          fetchKeyViaXhr(context.url, Api.authHeaders(chId, 0)).then(done).catch(fail)
          return
        }
        if (!Platform.hasService) return super.load(context, config, callbacks)
        Platform.relay('fetchBytes', { url: context.url, headers: Api.authHeaders(chId, 0) }).then((res) => {
          if (!res.returnValue || res.status !== 200 || !res.base64) throw new Error('key HTTP ' + (res.status || res.errorText))
          done(b64ToBuf(res.base64))
        }).catch(fail)
      }
    }
    const hls = new Hls({
      loader: KeyLoader as any, enableWorker: false, startFragPrefetch: true,
      maxBufferLength: this.preview ? 8 : 30, backBufferLength: 10,
      xhrSetup: (xhr: XMLHttpRequest, u: string) => {
        if (u.indexOf('.pkey') >= 0) return // the stream key: KeyLoader above fetches it directly (Luna on webOS, fetch() on Tizen), never through this loader
        if (tok && u.indexOf('__hdnea__') < 0) xhr.open('GET', withToken(u, tok), true)
      },
    })
    this.hls = hls
    hls.on(Hls.Events.MANIFEST_PARSED, (_e, d) => {
      if (!this.preview) return
      let cap = -1
      d.levels.forEach((l, i) => { if (l.height && l.height <= 480 && (cap < 0 || l.height >= d.levels[cap].height)) cap = i })
      if (cap >= 0) hls.autoLevelCapping = cap
    })
    hls.on(Hls.Events.AUDIO_TRACKS_UPDATED, () => { this.applyAudio(); if (this.onTracks) this.onTracks() })
    hls.on(Hls.Events.LEVEL_SWITCHED, () => { if (this.onTracks) this.onTracks() })
    hls.on(Hls.Events.ERROR, (_e, d) => { if (d.fatal && g === this.gen) this.logError(hlsErrorDetail(d)) })
    hls.loadSource(r.play.url); hls.attachMedia(v)
    v.play().catch(() => {})
  }

  /**
   * Channels Jio only serves as DASH/Widevine now (their legacy AES-HLS path is dead for some channels; see
   * parsePlay). Mirrors Streams.kt's DashMediaSource setup: the same auth headers go on the manifest/segment
   * requests and the licence request. The CDN authorises the manifest via its signed URL and then sets a
   * same-path cookie for segments (see the Set-Cookie on the .mpd response), so segment requests need credentials
   * sent, not the auth headers themselves.
   *
   * Swapped from dash.js to Shaka Player: four rounds of chasing CDN/retry hangs on webOS never turned up a real
   * fix, because dash.js has no device-specific handling for old TV webviews. Shaka ships one (lib/device/webos.js)
   * and is the library lennylxx/webos-iptv-player uses for exactly this case (native webOS DASH can't do EME at
   * all, so Widevine has to go through MSE either way). The StallWatchdog (see constructor) is library-agnostic,
   * so it keeps working unchanged here.
   */
  private async loadShaka(ch: Channel, r: Resolved, g: number) {
    try {
      patchXhrTimeoutEnforcement()
      const v = this.video
      const headers = Api.authHeaders(ch.id, r.cur ? r.cur.srno : 0)
      const shaka: any = await import('shaka-player/dist/shaka-player.dash.js') // heavy and DOM-dependent: only pulled in for channels that actually need it
      if (g !== this.gen) return // the user moved on before this loaded
      ensureShakaSetup(shaka)
      currentRelayHeaders = headers
      currentRelayChannelName = ch.name
      shaka.polyfill.installAll()
      const player = new shaka.Player() as ShakaPlayerLike
      this.shaka = player
      // Shaka's default retry budget (maxAttempts: 2, ~1s apart) gives up almost immediately -- too thin for
      // webOS's own XHR stack, which intermittently fails requests the native relay fetches fine every time
      // (see the diagnostic probe below). A deeper, slower retry budget rides out those transient failures
      // instead of surfacing a hard error after a couple of seconds.
      const retryParameters = { maxAttempts: 6, baseDelay: 1000, backoffFactor: 2, fuzzFactor: 0.5, timeout: 20_000 }
      player.configure({ manifest: { retryParameters }, streaming: { retryParameters }, drm: { retryParameters } })
      await player.attach(v)
      if (g !== this.gen) { try { await player.destroy() } catch { /* ignore */ } return }
      // Jio's licenser 403s any request carrying a browser Origin header, which no web client can remove. On
      // webOS and Tizen, Shaka's own request filters can't help with that either (it always sends the request
      // itself), so the licence URL is routed through our own scheme instead, which hands the transport to us:
      // relay the raw CDM challenge through the platform's native service (no browser, no Origin header) and hand
      // the response back to Shaka's DRM engine, which still owns the EME session.
      const relayLicense = !!(r.play.license && Platform.canRelay)
      if (r.play.license) {
        player.configure({ drm: { servers: { 'com.widevine.alpha': relayLicense ? toRelayUrl(r.play.license) : r.play.license } } })
      }
      const net = player.getNetworkingEngine()
      if (net) {
        net.registerRequestFilter((type: number, request: any) => applyShakaRequestFilter(type, request, headers))
      }
      player.addEventListener('error', (e: any) => {
        if (g === this.gen) this.logError('shaka ' + describeShakaError(e && e.detail))
      })
      // Multi-audio DASH channels (Jio's now-default path for several channels that used to be legacy AES-HLS)
      // never had their audio-language picker wired up -- audios()/setAudio() only ever looked at this.hls, so the
      // menu always came back empty here, silently stuck on whatever track the manifest happened to list first.
      player.addEventListener('trackschanged', () => {
        if (g === this.gen) { this.applyAudio(); if (this.onTracks) this.onTracks() }
      })
      // Diagnostic only: when playback silently never starts, neither a Shaka 'error' nor our own StallWatchdog
      // has fired on a real device yet despite the UI staying stuck on "Loading..." -- these trace exactly which
      // lifecycle stage Shaka itself thinks it's reached, without guessing from the outside.
      // Confirmed live on a Tizen 9 set (app_logs, 2026-12-26): 'downloadfailed' -- meaning Shaka's own
      // retryParameters above already exhausted every attempt for that request -- can repeat indefinitely for
      // every newly-available live segment without ever reaching 'loaded'/'streaming' again, and without ever
      // firing a Shaka 'error' or tripping StallWatchdog (currentTime keeps making just enough tiny progress to
      // reset its freeze counter). The user is left on "Loading..." forever. 3 of these in a row with no
      // successful load in between is treated the same as a hard error, handing it to the player's existing
      // retry-then-show-error-card path instead of retrying forever.
      let downloadFailStreak = 0
      for (const evt of ['loading', 'loaded', 'streaming', 'buffering', 'stalldetected', 'downloadfailed']) {
        player.addEventListener(evt, (e: any) => {
          if (g !== this.gen) return
          if (evt === 'loaded' || evt === 'streaming') downloadFailStreak = 0
          let detail = ''
          try { detail = JSON.stringify(e && e.detail) || '' } catch { detail = 'unserializable' }
          remoteLog('player', 'shaka_' + evt, ch.name + ': ' + detail.slice(0, 200))
          if (evt === 'downloadfailed' && ++downloadFailStreak >= 3) this.logError('shaka: giving up after repeated segment download failures')
        })
      }
      try {
        await player.load(r.play.url)
      } catch (e) {
        // Last resort, after Shaka's own retries (manifest.retryParameters above) are already exhausted: the
        // diagnostic probe elsewhere in this file has repeatedly shown the native relay fetching this exact
        // manifest fine when the browser's own XHR can't, so give it one shot through the relay too before
        // giving up. Segments stay on the browser path (toRelayFetchUrl can't carry them -- see shaka.ts), so
        // this only helps when it's the manifest fetch itself, not segment delivery, that's failing.
        if (!Platform.canRelay) throw e
        remoteLog('player', 'manifest_relay_fallback', ch.name + ': direct load failed (' + String((e as Error) && (e as Error).message || e) + '), retrying via relay')
        await player.load(toRelayFetchUrl(r.play.url))
      }
      // Unlike dash.js's initialize(video, url, autoPlay), Shaka's load() never starts playback itself -- it only
      // gets the video element ready. Every other path here (hls.js, the plain <video> free-channel path) already
      // calls play() explicitly; this one needs the same, or it sits ready-but-paused forever with no error and
      // no stall (StallWatchdog treats a paused video as deliberately paused, not stalled).
      if (g === this.gen) v.play().catch(() => {})
    } catch (e) {
      // Shaka assumes browser APIs an older TV webview may not have; a throw here would otherwise be an unhandled
      // rejection that never reaches onError, leaving the UI stuck on "Loading..." with no way out
      if (g === this.gen) this.logError('shaka setup failed: ' + String((e as Error) && (e as Error).message || e))
    }
  }

  stop() {
    this.gen++
    this.watchdog.stop()
    if (this.hls) { try { this.hls.destroy() } catch { /* ignore */ } this.hls = null }
    if (this.shaka) { this.shaka.destroy().catch(() => {}); this.shaka = null }
    this.stopping = true
    const v = this.video
    v.pause(); v.removeAttribute('src'); v.innerHTML = ''; try { v.load() } catch { /* ignore */ }
    this.stopping = false
  }

  // ---- quality
  levels(): Level[] {
    if (this.shaka) {
      const seen: { [h: string]: boolean } = {}; const out: Level[] = []
      this.shaka.getVariantTracks().forEach((t) => { const k = String(t.height || t.bandwidth); if (!seen[k]) { seen[k] = true; out.push({ index: t.id, height: t.height || 0, bitrate: t.bandwidth || 0 }) } })
      return out.sort((a, b) => b.height - a.height || b.bitrate - a.bitrate)
    }
    if (!this.hls) return []
    const seen: { [h: string]: boolean } = {}; const out: Level[] = []
    this.hls.levels.forEach((l, i) => { const k = String(l.height || l.bitrate); if (!seen[k]) { seen[k] = true; out.push({ index: i, height: l.height || 0, bitrate: l.bitrate || 0 }) } })
    return out.sort((a, b) => b.height - a.height || b.bitrate - a.bitrate)
  }
  /** -1 = Auto. */
  get fixedLevel(): number {
    if (this.shaka) { if (this.shaka.getConfiguration().abr.enabled) return -1; const t = this.shaka.getVariantTracks().filter((x) => x.active)[0]; return t ? t.id : -1 }
    return this.hls ? this.hls.currentLevel === this.hls.loadLevel && !(this.hls as any).autoLevelEnabled ? this.hls.currentLevel : -1 : -1
  }
  setLevel(i: number) {
    if (this.shaka) {
      if (i < 0) { this.shaka.configure({ abr: { enabled: true } }); return }
      const t = this.shaka.getVariantTracks().filter((x) => x.id === i)[0]
      if (t) { this.shaka.configure({ abr: { enabled: false } }); this.shaka.selectVariantTrack(t, true) }
      return
    }
    if (this.hls) this.hls.currentLevel = i
  }
  get autoLevel(): boolean { return this.shaka ? this.shaka.getConfiguration().abr.enabled : this.hls ? !!(this.hls as any).autoLevelEnabled : true }
  get levelHeight(): number {
    if (this.shaka) { const t = this.shaka.getVariantTracks().filter((x) => x.active)[0]; return t && t.height ? t.height : 0 }
    return this.hls && this.hls.currentLevel >= 0 && this.hls.levels[this.hls.currentLevel] ? this.hls.levels[this.hls.currentLevel].height : 0
  }

  // ---- audio
  audios(): AudioOpt[] {
    if (this.shaka) {
      return this.shaka.getAudioTracks().map((t, i) => ({ index: i, name: langName(t.language) || t.label || 'Track ' + (i + 1), key: t.language || t.label || '', selected: t.active }))
    }
    if (!this.hls) return []
    const sel = this.hls.audioTrack
    return this.hls.audioTracks.map((t: any, i: number) => ({ index: i, name: langName(t.lang) || t.name || 'Track ' + (i + 1), key: t.lang || t.name || '', selected: i === sel }))
  }
  setAudio(i: number) {
    if (this.shaka) { const t = this.shaka.getAudioTracks()[i]; if (t) this.shaka.selectAudioTrack(t); return }
    if (this.hls) this.hls.audioTrack = i
  }

  /** Re-selects the audio language the user last chose on this channel; with no choice, prefers the channel's own language, then the chosen ones. */
  private applyAudio() {
    const ch = this.ch; if (!ch || (!this.hls && !this.shaka) || this.audioApplied === ch.id) return
    const opts = this.audios(); if (!opts.length) return
    this.audioApplied = ch.id
    const saved = Store.audioPref(ch.id)
    let pick = saved ? opts.find((o) => o.key === saved) : undefined
    if (!pick && ch.lang > 0) {
      const prefer = [LANG_CODES[ch.lang]].concat(Store.langs.map((l) => LANG_CODES[l])).filter(Boolean)
      for (const code of prefer) { pick = opts.find((o) => o.key.toLowerCase().indexOf(code) === 0); if (pick) break }
    }
    if (pick && !pick.selected) this.setAudio(pick.index)
  }
}

const LANG_NAMES: { [k: string]: string } = { hi: 'Hindi', en: 'English', ta: 'Tamil', te: 'Telugu', ml: 'Malayalam', kn: 'Kannada', mr: 'Marathi', bn: 'Bengali', gu: 'Gujarati', pa: 'Punjabi', ur: 'Urdu', or: 'Odia', as: 'Assamese', ne: 'Nepali', fr: 'French', bho: 'Bhojpuri' }
export function langName(code: string | undefined): string { if (!code) return ''; const c = code.toLowerCase().split('-')[0]; return LANG_NAMES[c] || (code.length <= 3 ? code.toUpperCase() : code) }
