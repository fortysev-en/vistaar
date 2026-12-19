import type { Channel } from './types'
import { text as fetchText } from './api'
import { Store } from './store'
import { parseM3u, cachedText, hash } from './free'

/** The viewer's own M3U playlist, shown under the "My Playlist" tab. Unlike Free this one is
 * fully user-editable (see switchTo). Ids are prefixed 'c' so they can't collide with Free's 'f'-prefixed ones. */
export const Custom = {
  channels: [] as Channel[],
  cats: [] as string[],
  loading: false,
  error: '' as string,

  catName(lang: number): string { return this.cats[-lang - 1] || 'Custom' },
  get shown(): Channel[] { return this.channels },
  /** The name the viewer gave this playlist; becomes its tab label. */
  get name(): string { return Store.customPlaylistName || 'My Playlist' },

  async load(force: boolean, done: () => void): Promise<void> {
    const url = Store.customPlaylistUrl
    if (!url) { this.channels = []; this.cats = []; this.error = ''; done(); return }
    if (this.loading || (!force && this.channels.length)) return
    this.loading = true; this.error = ''; done()
    try {
      const p = parseM3u(await cachedText(url, force, 'cm:'), 'c')
      if (p) { this.channels = p.channels; this.cats = p.cats } else this.error = 'The playlist had no playable channels'
    } catch (e) { this.error = (e as Error).message || 'Could not load the playlist' }
    this.loading = false; done()
  },

  /** Switch playlist: fetch first and keep it only if it parses, so a bad link never wipes the list. Returns an error message or null. */
  async switchTo(url: string, name: string): Promise<string | null> {
    // Same link as what's already loaded: just rename it, no need to hit the server again (and some
    // providers reject a second fetch with the same credentials as "already in use").
    if (url === Store.customPlaylistUrl && this.channels.length) { Store.customPlaylistName = name; return null }
    try {
      const t = await fetchText(url)
      if (t.trim().indexOf('#EXTM3U') !== 0) return 'That link is not an M3U playlist'
      const p = parseM3u(t, 'c')
      if (!p) return 'The playlist had no playable channels'
      try { Store.put('cm:' + hash(url), t); Store.put('cm:' + hash(url) + ':t', String(Date.now())) } catch { /* ignore */ }
      Store.customPlaylistUrl = url; Store.customPlaylistName = name; this.channels = p.channels; this.cats = p.cats; this.error = ''
      return null
    } catch (e) { return (e as Error).message || 'Could not load that playlist' }
  },

  /** Removes the saved playlist entirely (the "My Playlist" tab goes back to its empty state). */
  clear(): void {
    const url = Store.customPlaylistUrl
    if (url) { Store.remove('cm:' + hash(url)); Store.remove('cm:' + hash(url) + ':t') }
    Store.customPlaylistUrl = ''; Store.customPlaylistName = ''; this.channels = []; this.cats = []; this.error = ''
  },
}
