/** Thin platform layer: everything that differs between LG webOS, Samsung Tizen and a plain browser lives here. */
const SERVICE = 'luna://com.vistaar.tv.webos.service/'
const TIZEN_RELAY_PORT = 47583
const CLOUD_RELAY_URL = 'https://oqqvqxdrhuaiyldqmlii.supabase.co/functions/v1/license-relay'

// Confirmed live (drm_logs, 2026-12-18): several relay() calls failing their first fetch() in quick succession
// each tried to launch the service on their own, racing init()'s own launch and each other -- the service was
// already up and serving requests fine, just logging a few harmless EADDRINUSE lines. One in-flight launch is
// shared by every caller instead.
let relayLaunchInFlight: Promise<void> | null = null

/** Last-resort fallback when the on-device native relay can't be reached at all (confirmed live on Tizen 10 --
 * see supabase/functions/license-relay). Only ever tried after the native path has already failed, so it can't
 * change behaviour on a device where the native relay works. */
function cloudRelay(method: string, params: unknown, timeoutMs: number): Promise<any> {
  const ctl = new AbortController()
  const t = setTimeout(() => ctl.abort(), timeoutMs)
  return fetch(CLOUD_RELAY_URL, { method: 'POST', body: JSON.stringify({ ...(params as object), method: method === 'postBytes' ? 'POST' : 'GET' }), signal: ctl.signal })
    .then((r) => r.json())
    .finally(() => clearTimeout(t))
}

/** Confirmed live on two unrelated Tizen 9/10 homebrew projects (SushyDev/tizen-youtube#101,
 * reisxd/TizenBrew#247): tizen.application.launchAppControl's success callback fires, but the Web Service it
 * launches never actually becomes reachable -- which matches exactly what we see (service_script_loaded never
 * logged at all). Both found the newer `wrt:service` module's Service.start() actually brings it up on 9/10,
 * where the legacy launch API doesn't. It isn't a resolvable import specifier for our bundler, so it's loaded via
 * an injected <script type="module"> tag, the same trick those projects use. */
function loadWrtService(): Promise<unknown> {
  const w = window as unknown as { vistaarWrtService?: unknown }
  if (w.vistaarWrtService) return Promise.resolve(w.vistaarWrtService)
  return new Promise((resolve) => {
    let done = false
    const finish = () => { if (done) return; done = true; window.removeEventListener('vistaar-wrt-service', finish); resolve(w.vistaarWrtService) }
    window.addEventListener('vistaar-wrt-service', finish)
    setTimeout(finish, 3000)
    try {
      const s = document.createElement('script')
      s.type = 'module'
      s.text = "import { Service } from 'wrt:service'; window.vistaarWrtService = Service; window.dispatchEvent(new Event('vistaar-wrt-service'))"
      s.onerror = finish
      document.body.appendChild(s)
    } catch { finish() }
  })
}

function tizenPlatformMajor(): number {
  try {
    const t = (window as unknown as { tizen: any }).tizen
    return parseInt(t.systeminfo.getCapability('http://tizen.org/feature/platform.version'), 10) || 0
  } catch { return 0 }
}

/** Tizen has no synchronous model/manufacturer lookup (unlike webOS's `webOSSystem.deviceInfo`), so this is
 * fetched once in the background and cached -- a log sent before it resolves just says "unknown". */
let tizenBuildCache: { model: string; os: string } | null = null
function fetchTizenBuild() {
  if (tizenBuildCache) return
  tizenBuildCache = { model: 'unknown', os: '' }
  try {
    const t = (window as any).tizen
    t.systeminfo.getPropertyValue('BUILD', (b: any) => {
      tizenBuildCache = { model: [b.manufacturer, b.model].filter(Boolean).join(' ') || 'unknown', os: b.buildVersion || '' }
    }, () => { /* not available on this model */ })
  } catch { /* not available on this model */ }
}

function b64ToBuf(b64: string): ArrayBuffer {
  const bin = atob(b64); const buf = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i)
  return buf.buffer
}
function bufToB64(buf: ArrayBuffer): string {
  let bin = ''; const bytes = new Uint8Array(buf)
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i])
  return btoa(bin)
}

/** Tizen only, tried before cloudRelay: hls.js's own key fetch (fetchKeyViaXhr in playback.ts) found that plain
 * fetch() to Jio's CDN gets silently refused on real Tizen hardware in cases where the exact same request over
 * XMLHttpRequest goes through -- some TLS/connection-level difference, unrelated to CORS/Origin. Worth trying the
 * same trick for the licence POST itself: if it reaches Jio, it does so from the device's own (real Indian/Jio)
 * network, which our cloud relay structurally can't replicate. */
function directRelay(method: string, params: unknown, timeoutMs: number): Promise<any> {
  const p = params as { url: string; headers?: Record<string, string>; base64?: string }
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open(method === 'postBytes' ? 'POST' : 'GET', p.url, true)
    xhr.responseType = 'arraybuffer'
    xhr.timeout = timeoutMs
    for (const k of Object.keys(p.headers || {})) { try { xhr.setRequestHeader(k, (p.headers as Record<string, string>)[k]) } catch { /* disallowed by the browser */ } }
    xhr.onload = () => {
      const buf = xhr.response as ArrayBuffer
      resolve({ returnValue: true, status: xhr.status, length: buf ? buf.byteLength : 0, base64: buf ? bufToB64(buf) : '' })
    }
    xhr.onerror = () => reject(new Error('direct XHR network error'))
    xhr.ontimeout = () => reject(new Error('direct XHR timeout'))
    xhr.send(method === 'postBytes' && p.base64 ? b64ToBuf(p.base64) : undefined)
  })
}

export const Platform = {
  get isWebOS(): boolean { return /Web0S|webOS/i.test(navigator.userAgent) },
  get isTizen(): boolean { return /Tizen/i.test(navigator.userAgent) },
  /** Short name of the platform, for the About screen. */
  get name(): string { return this.isTizen ? 'Samsung Tizen' : this.isWebOS ? 'LG webOS' : 'Browser' },
  /** Chromium major version, e.g. 68 on webOS 5. */
  get chromium(): number { return parseInt((/Chrome\/(\d+)/.exec(navigator.userAgent) || [])[1] || '0', 10) },
  get hasService(): boolean { return typeof (window as any).PalmServiceBridge === 'function' },
  /** TV make/model, for the diagnostic log. Best effort: not every model exposes this. */
  get model(): string {
    try {
      const w = window as any
      if (w.webOSSystem && w.webOSSystem.deviceInfo) return JSON.parse(w.webOSSystem.deviceInfo).modelName || 'unknown'
    } catch { /* not available on this model */ }
    if (this.isTizen) { fetchTizenBuild(); return (tizenBuildCache as { model: string }).model }
    return 'unknown'
  },
  /** TV OS/firmware version, for the diagnostic log. Best effort: not every model exposes this. */
  get osVersion(): string {
    try {
      const w = window as any
      if (w.webOSSystem && w.webOSSystem.deviceInfo) return JSON.parse(w.webOSSystem.deviceInfo).version || ''
    } catch { /* not available on this model */ }
    if (this.isTizen) { fetchTizenBuild(); return (tizenBuildCache as { os: string }).os }
    return ''
  },
  /** Whether a native, non-webview relay (for requests Jio's servers refuse from any browser) is available at all. */
  get canRelay(): boolean { return this.hasService || this.isTizen },

  /** Call the helper JS service packaged with the app (webOS) or the Web Service companion (Tizen) -- see
   * webos/services/com.vistaar.tv.webos.service/service.js and tizen/service/index.js. Both expose the same
   * fetchBytes/postBytes contract; only the transport differs (Luna's bridge vs. a loopback HTTP call). */
  relay(method: string, params: unknown, timeoutMs = 20000): Promise<any> {
    if (this.hasService) {
      // The rejection logged on total failure must be cloudRelay's own -- it's the last thing tried, and the
      // native error it's replacing here was already useless for telling the two failures apart.
      return this.luna(method, params, timeoutMs).catch(() => cloudRelay(method, params, timeoutMs))
    }
    if (this.isTizen) {
      const call = () => fetch('http://127.0.0.1:' + TIZEN_RELAY_PORT + '/' + method, { method: 'POST', body: JSON.stringify(params) }).then((r) => r.json())
      // Confirmed live on Tizen 9/10 (see launchRelayService): the service can take several seconds to actually
      // start answering even once launched, so poll for it instead of trying once after a short fixed wait.
      const pollAfterLaunch = (triesLeft: number): Promise<any> =>
        call().catch((e) => {
          if (triesLeft <= 0) throw e
          return new Promise((resolve) => setTimeout(resolve, 500)).then(() => pollAfterLaunch(triesLeft - 1))
        })
      return call().catch(() =>
        this.launchRelayService().catch(() => {}).then(() => pollAfterLaunch(10))
      ).catch(() =>
        // Confirmed live on Tizen 10: the loopback service stays unreachable even after a reboot. Before falling
        // all the way back to our own server (which can't be on the TV's own Indian/Jio network), try the request
        // directly from the device itself -- see directRelay above for why that's worth a shot here.
        directRelay(method, params, timeoutMs)
      ).catch(() =>
        // Last resort: see cloudRelay above for why this is never the default. On total failure the rejection
        // callers see (and log) must be cloudRelay's own, not whatever the native/direct attempts failed with --
        // those are already known not to be it.
        cloudRelay(method, params, timeoutMs)
      )
    }
    return Promise.reject(new Error('no relay available'))
  },

  /** Call the helper JS service packaged with the app. Confirmed live: when the service isn't running, the Luna
   *  bus still calls back (with {returnValue:false, errorText:"...is not running"}) instead of erroring the call
   *  itself -- rejecting on that here, instead of resolving with it, is what lets relay()'s cloudRelay fallback
   *  (and any other caller's .catch) actually see this as the failure it is. */
  luna(method: string, params: unknown, timeoutMs = 20000): Promise<any> {
    return new Promise((resolve, reject) => {
      const B = (window as any).PalmServiceBridge
      if (!B) return reject(new Error('no service bridge'))
      const bridge = new B()
      const t = setTimeout(() => reject(new Error('service call timed out')), timeoutMs)
      bridge.onservicecallback = (msg: string) => {
        clearTimeout(t)
        try {
          const res = JSON.parse(msg)
          if (!res.returnValue) reject(new Error(res.errorText || 'service call failed'))
          else resolve(res)
        } catch (e) { reject(e) }
      }
      bridge.call(SERVICE + method, JSON.stringify(params))
    })
  },

  /** Tizen delivers only some remote keys unless the app asks for them (Back, arrows and OK always arrive). Call once at start. */
  init() {
    const t = (window as any).tizen
    if (!t || !t.tvinputdevice) return
    ;['ChannelUp', 'ChannelDown', 'MediaPlay', 'MediaPause', 'MediaPlayPause', 'MediaStop'].forEach((k) => { try { t.tvinputdevice.registerKey(k) } catch { /* not available on this model */ } })
    this.launchRelayService()
  },

  /** Starts the licence-relay Web Service (tizen/service/index.js) -- it isn't launched automatically alongside
   * the UI app, unlike webOS's Luna services, and Tizen gives no event for "it's listening now". Called once from
   * init() and again from relay() if a call to it fails, since the first launch can silently miss. */
  launchRelayService(): Promise<void> {
    if (relayLaunchInFlight) return relayLaunchInFlight
    const t = (window as any).tizen
    if (!t || !t.application) return Promise.resolve()
    let serviceId: string
    try { serviceId = t.application.getCurrentApplication().appInfo.packageId + '.LicenseRelay' } catch { return Promise.resolve() }
    const legacyLaunch = () => { try { t.application.launchAppControl(new t.ApplicationControl('http://tizen.org/appcontrol/operation/service'), serviceId, null, null, null) } catch { /* not available on this model */ } }
    if (tizenPlatformMajor() < 9) { legacyLaunch(); return Promise.resolve() }
    // Tizen 9+: see loadWrtService above for why the legacy call alone isn't enough here.
    const p = loadWrtService().then((Service) => {
      if (typeof Service !== 'function') throw new Error('wrt:service unavailable')
      const started = new (Service as new (id: string) => { start(): unknown })(serviceId).start()
      return started && typeof (started as Promise<unknown>).then === 'function' ? (started as Promise<unknown>).then(() => {}) : Promise.resolve()
    }).catch(() => {
      // wrt:service itself can fail on some builds (confirmed: andrearicci93/vetro#427, a Tizen 6 set) -- the
      // legacy call is cheap enough to also fire as a fallback rather than being the only attempt on 9+.
      legacyLaunch()
    }).finally(() => { relayLaunchInFlight = null })
    relayLaunchInFlight = p
    return p
  },

  /** Leave the app (Home screen back / Exit). */
  exit() {
    const w = window as any
    try { if (w.tizen && w.tizen.application) return w.tizen.application.getCurrentApplication().exit() } catch { /* fall through */ }
    try { if (w.webOS && w.webOS.platformBack) return w.webOS.platformBack() } catch { /* fall through */ }
    try { if (w.webOSSystem && w.webOSSystem.close) return w.webOSSystem.close() } catch { /* fall through */ }
    window.close()
  },
}
