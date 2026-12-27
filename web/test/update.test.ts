import { afterEach, describe, expect, it, vi } from 'vitest'
import { checkUpdate, newer } from '../src/update'

afterEach(() => vi.unstubAllGlobals())

describe('newer', () => {
  it('compares dotted versions numerically, ignoring a leading v', () => {
    expect(newer('0.6.0', '0.5.1')).toBe(true)
    expect(newer('v0.5.2', '0.5.1')).toBe(true)
    expect(newer('0.5.1', '0.5.1')).toBe(false)
    expect(newer('0.5.0', '0.5.1')).toBe(false)
    expect(newer('0.5.10', '0.5.9')).toBe(true) // numeric, not lexicographic
  })
})

describe('checkUpdate', () => {
  it('returns the release when the manifest reports a newer version', async () => {
    vi.stubGlobal('fetch', async (url: string) => {
      expect(url).toBe('https://oqqvqxdrhuaiyldqmlii.supabase.co/storage/v1/object/public/vistaar-releases/webos/update.json')
      return { ok: true, json: async () => ({ versionName: '9.9.9', notes: 'Big changes' }) }
    })
    expect(await checkUpdate()).toEqual({ versionName: '9.9.9', notes: 'Big changes' })
  })

  it('returns null when already up to date', async () => {
    vi.stubGlobal('fetch', async () => ({ ok: true, json: async () => ({ versionName: '0.0.1', notes: '' }) }))
    expect(await checkUpdate()).toBeNull()
  })

  it('throws on a failed fetch, so the caller can show "Couldn\'t check"', async () => {
    vi.stubGlobal('fetch', async () => ({ ok: false, status: 404, json: async () => ({}) }))
    await expect(checkUpdate()).rejects.toThrow('HTTP 404')
  })
})
