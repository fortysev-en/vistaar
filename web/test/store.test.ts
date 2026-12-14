import { beforeEach, describe, expect, it } from 'vitest'
import { DEFAULT_PLAYLIST, Store } from '../src/store'

beforeEach(() => ['playlist', 'customPlaylist', 'customMigrated'].forEach((k) => Store.remove(k)))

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
