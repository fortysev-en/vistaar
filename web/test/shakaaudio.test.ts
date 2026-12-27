import { describe, expect, it } from 'vitest'
import { Engine } from '../src/playback'
import type { Channel } from '../src/types'

/** Minimal stand-in for the bits Engine's audio code actually touches on a Shaka player. */
class FakeShakaPlayer {
  tracks: Array<{ active: boolean; language: string; label: string | null }>
  constructor(tracks: Array<{ active: boolean; language: string; label: string | null }>) { this.tracks = tracks }
  getAudioTracks() { return this.tracks }
  selectAudioTrack(t: { active: boolean; language: string; label: string | null }) {
    this.tracks.forEach((x) => { x.active = x === t })
  }
}

const video = { addEventListener() {}, pause() {}, removeAttribute() {}, load() {}, play: () => Promise.resolve() } as any

describe('Engine audio on a Shaka (DASH) channel', () => {
  it('lists the Shaka player\'s own audio tracks, not an empty hls-only list', () => {
    const engine = new Engine(video)
    ;(engine as any).shaka = new FakeShakaPlayer([
      { active: true, language: 'en', label: null },
      { active: false, language: 'hi', label: null },
    ])
    const opts = engine.audios()
    expect(opts.map((o) => o.name)).toEqual(['English', 'Hindi'])
    expect(opts[0].selected).toBe(true)
  })

  it('setAudio selects the Shaka track at that index', () => {
    const engine = new Engine(video)
    const shaka = new FakeShakaPlayer([
      { active: true, language: 'en', label: null },
      { active: false, language: 'hi', label: null },
    ])
    ;(engine as any).shaka = shaka
    engine.setAudio(1)
    expect(engine.audios().map((o) => o.selected)).toEqual([false, true])
  })

  it('applyAudio auto-picks the channel\'s own language when the user has no saved preference', () => {
    const engine = new Engine(video)
    ;(engine as any).shaka = new FakeShakaPlayer([
      { active: true, language: 'en', label: null },
      { active: false, language: 'hi', label: null },
    ])
    ;(engine as any).ch = { id: 'c1', lang: 1 } as Channel // 1 = hi
    ;(engine as any).applyAudio()
    expect(engine.audios().find((o) => o.key === 'hi')!.selected).toBe(true)
  })
})
