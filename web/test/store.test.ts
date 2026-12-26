import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DEFAULT_PLAYLIST, Store } from '../src/store'

beforeEach(() => ['playlist', 'customPlaylist', 'customMigrated'].forEach((k) => Store.remove(k)))

describe('supportCode', () => {
  afterEach(() => Store.remove('supportCode'))
  it('is generated once, in the "XXXX-XXXX" form, and then stays the same', () => {
    const a = Store.supportCode
    expect(a).toMatch(/^[0-9A-Z]{4}-[0-9A-Z]{4}$/)
    expect(Store.supportCode).toBe(a)
  })
})

describe('debugMode', () => {
  afterEach(() => { vi.useRealTimers(); Store.remove('debugMode'); Store.remove('debugModeAt') })
  it('auto-expires 4 hours after being turned on', () => {
    vi.useFakeTimers()
    Store.debugMode = true
    vi.advanceTimersByTime(4 * 3600_000 - 1000)
    expect(Store.debugMode).toBe(true)
    vi.advanceTimersByTime(2000)
    expect(Store.debugMode).toBe(false)
  })
})

describe('customPlaylistUrl migration (a pre-0.5.1 user keeps their own Free TV link)', () => {
  it('copies an old custom playlist value into customPlaylistUrl, once', () => {
    Store.playlistUrl = 'https://example.com/my.m3u'
    expect(Store.customPlaylistUrl).toBe('https://example.com/my.m3u')
    Store.customPlaylistUrl = ''
    expect(Store.customPlaylistUrl).toBe('') // migration doesn't run twice and overwrite a later change
  })
  it('does not migrate the old default playlist', () => {
    Store.playlistUrl = DEFAULT_PLAYLIST
    expect(Store.customPlaylistUrl).toBe('')
  })
  it('leaves customPlaylistUrl empty for a user who never set a custom playlist', () => {
    expect(Store.customPlaylistUrl).toBe('')
  })
})
