// Last-resort fallback for web/src/platform.ts's relay(): when the on-device native relay (Luna service on
// webOS, the loopback Web Service on Tizen) can't be reached at all -- confirmed live on Tizen 10, where the
// loopback HTTP trick that still works on Tizen 5.5 fails with "Failed to fetch" even after a reboot -- this
// does the same job from our own server instead: a plain server-side fetch carries no browser Origin header,
// which is what Jio's licence/key endpoints 403 on. Deploy with --no-verify-jwt: callers are app installs, not
// signed-in Supabase users.
//
// Not a general proxy: same host allowlist as service/index.js and tizen/service/index.js, so this can't be used
// to fetch arbitrary URLs through our project.
function allowed(host: string): boolean { return /(^|\.)(jio\.com|videograph\.ai)$/i.test(host || '') }

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type',
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { headers: CORS })
  if (req.method !== 'POST') return new Response(JSON.stringify({ returnValue: false, errorText: 'POST only' }), { status: 405, headers: CORS })

  try {
    const { url, headers, base64, method } = await req.json()
    const target = new URL(String(url || ''))
    if (target.protocol !== 'https:' || !allowed(target.hostname)) {
      return new Response(JSON.stringify({ returnValue: false, errorText: 'host not allowed' }), { headers: CORS })
    }
    const fwdHeaders: Record<string, string> = {}
    for (const k of Object.keys(headers || {})) {
      const lk = k.toLowerCase()
      if (lk !== 'origin' && lk !== 'host') fwdHeaders[k] = String(headers[k])
    }
    // Same spoof as the native relay (service/index.js, tizen/service/index.js): Jio's reliance-proxy licence
    // backend 403/450s Deno's own default User-Agent, confirmed live -- it only answers for the real Jio app's UA.
    fwdHeaders['User-Agent'] = 'plaYtv/7.1.8 (Linux;Android 11) ExoPlayerLib/1.3.1'
    const body = base64 ? Uint8Array.from(atob(base64), (c) => c.charCodeAt(0)) : undefined
    const res = await fetch(target, { method: method === 'POST' || body ? 'POST' : 'GET', headers: fwdHeaders, body })
    const buf = new Uint8Array(await res.arrayBuffer())
    let bin = ''
    for (let i = 0; i < buf.length; i++) bin += String.fromCharCode(buf[i])
    return new Response(JSON.stringify({ returnValue: true, status: res.status, length: buf.length, base64: btoa(bin) }), { headers: CORS })
  } catch (e) {
    return new Response(JSON.stringify({ returnValue: false, errorText: String((e as Error)?.message || e) }), { headers: CORS })
  }
})
