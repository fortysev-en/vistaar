/** Thin platform layer: everything that differs between LG webOS, Samsung Tizen and a plain browser lives here. */
const SERVICE = 'luna://com.vistaar.tv.webos.service/'
const TIZEN_RELAY_PORT = 47583
const CLOUD_RELAY_URL = 'https://oqqvqxdrhuaiyldqmlii.supabase.co/functions/v1/license-relay'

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
  /** Whether a native, non-webview relay (for requests Jio's servers refuse from any browser) is available at all. */
  get canRelay(): boolean { return this.hasService || this.isTizen },

  /** Call the helper JS service packaged with the app (webOS) or the Web Service companion (Tizen) -- see
   * webos/services/com.vistaar.tv.webos.service/service.js and tizen/service/index.js. Both expose the same
   * fetchBytes/postBytes contract; only the transport differs (Luna's bridge vs. a loopback HTTP call). */
  relay(method: string, params: unknown, timeoutMs = 20000): Promise<any> {
    if (this.hasService) {
      return this.luna(method, params, timeoutMs).catch((e) => cloudRelay(method, params, timeoutMs).then((res) => res, () => { throw e }))
    }
    if (this.isTizen) {
      const call = () => fetch('http://127.0.0.1:' + TIZEN_RELAY_PORT + '/' + method, { method: 'POST', body: JSON.stringify(params) }).then((r) => r.json())
      // Confirmed live: a whole session where every relay call failed "Failed to fetch" because the one launch
      // attempt in init() silently missed -- Tizen gives no event for "the service is now listening", so retry
      // the launch and the call once, with a short wait for it to actually come up, before giving up.
      return call().catch(() => {
        this.launchRelayService()
        return new Promise((resolve, reject) => setTimeout(() => call().then(resolve, reject), 1500))
      }).catch(() =>
        // Confirmed live on Tizen 10: the loopback service stays unreachable even after a reboot. Before falling
        // all the way back to our own server (which can't be on the TV's own Indian/Jio network), try the request
        // directly from the device itself -- see directRelay above for why that's worth a shot here.
        directRelay(method, params, timeoutMs)
      ).catch((e) =>
        // Last resort: see cloudRelay above for why this is never the default.
        cloudRelay(method, params, timeoutMs).then((res) => res, () => { throw e })
      )
    }
    return Promise.reject(new Error('no relay available'))
  },

  /** Call the helper JS service packaged with the app. */
  luna(method: string, params: unknown, timeoutMs = 20000): Promise<any> {
    return new Promise((resolve, reject) => {
      const B = (window as any).PalmServiceBridge
      if (!B) return reject(new Error('no service bridge'))
      const bridge = new B()
      const t = setTimeout(() => reject(new Error('service call timed out')), timeoutMs)
      bridge.onservicecallback = (msg: string) => { clearTimeout(t); try { resolve(JSON.parse(msg)) } catch (e) { reject(e) } }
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
  launchRelayService() {
    const t = (window as any).tizen
    try {
      if (t && t.application) {
        const pkg = t.application.getCurrentApplication().appInfo.packageId
        t.application.launchAppControl(new t.ApplicationControl('http://tizen.org/appcontrol/operation/service'), pkg + '.LicenseRelay', null, null, null)
      }
    } catch { /* not available on this model */ }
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
