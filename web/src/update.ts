import { Platform } from './platform'
import { Store } from './store'
import { VERSION } from './version'

/** Checks for a newer Vistaar build. Replaces the old GitHub Releases check: one Supabase Storage bucket, one
 * update.json per OS (android/webos/tizen), same shape the Android updater already reads versionCode/url/sha256
 * from -- webOS/Tizen only need versionName and notes, since a sideloaded app can't install itself from here. */
const BASE = 'https://oqqvqxdrhuaiyldqmlii.supabase.co/storage/v1/object/public/vistaar-releases/'
const EVERY_MS = 12 * 3600_000

export interface Release { versionName: string; notes: string }

/** a.b.c dotted compare, ignoring a leading "v" and any non-numeric suffix -- same rule Android's Updater uses. */
export function newer(remote: string, local: string): boolean {
  const parts = (v: string) => v.trim().replace(/^v/i, '').split('.').map((p) => parseInt(p, 10) || 0)
  const a = parts(remote), b = parts(local)
  for (let i = 0; i < Math.max(a.length, b.length); i++) { const x = a[i] || 0, y = b[i] || 0; if (x !== y) return x > y }
  return false
}

/** The newer release, or null if already up to date (or the manifest has no usable version). */
export async function checkUpdate(): Promise<Release | null> {
  const os = Platform.isTizen ? 'tizen' : 'webos'
  const r = await fetch(BASE + os + '/update.json')
  if (!r.ok) throw new Error('HTTP ' + r.status)
  const j = await r.json()
  const versionName = String(j.versionName || '')
  if (!versionName || !newer(versionName, VERSION)) return null
  return { versionName, notes: String(j.notes || '') }
}

let checkedThisRun = false
/** Once per app run and at most every 12h; stays silent on "up to date" or a failed check, same as Android's autoCheck. */
export function autoCheckUpdate(onFound: (r: Release) => void) {
  if (checkedThisRun) return
  checkedThisRun = true
  const last = Number(Store.str('updChecked') || 0)
  if (Date.now() - last < EVERY_MS) return
  checkUpdate().then((r) => { Store.put('updChecked', String(Date.now())); if (r) onFound(r) }, () => {})
}
