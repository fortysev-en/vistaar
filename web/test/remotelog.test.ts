import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { isBenignPlayInterrupted, runDiagnostics } from '../src/remotelog'

describe('isBenignPlayInterrupted', () => {
  it('recognises the pause-interruption message Shaka\'s gap jumper triggers', () => {
    expect(isBenignPlayInterrupted('The play() request was interrupted by a call to pause(). https://goo.gl/LdLk22')).toBe(true)
  })

  it('recognises the new-load-request variant of the same race', () => {
    expect(isBenignPlayInterrupted('The play() request was interrupted by a new load request.')).toBe(true)
  })

  it('does not swallow an unrelated rejection', () => {
    expect(isBenignPlayInterrupted('NetworkError: Failed to fetch')).toBe(false)
  })
})

describe('runDiagnostics', () => {
  beforeEach(() => vi.stubGlobal('window', {})) // this test env is plain node: no window/Luna bridge at all
  afterEach(() => vi.unstubAllGlobals())

  it('ships one report with a probe result and returns a reference', async () => {
    const calls: Array<{ url: string; opts: any }> = []
    vi.stubGlobal('fetch', (url: string, opts: any) => { calls.push({ url, opts }); return Promise.resolve({ ok: true }) })
    const ref = await runDiagnostics()
    expect(ref).not.toMatch(/^failed/)
    expect(calls).toHaveLength(1)
    const body = JSON.parse(calls[0].opts.body)
    expect(body).toMatchObject({ session: ref, channel: 'diag', event: 'diagnostic_report' })
    // test env is a plain browser: no Luna bridge, not Tizen -- the one branch with no device to probe
    expect(JSON.parse(body.detail).probe).toBe('no relay on this platform')
  })

  it('reports failure when even sending the report fails', async () => {
    vi.stubGlobal('fetch', () => Promise.reject(new Error('network down')))
    expect(await runDiagnostics()).toBe('failed: network down')
  })
})
