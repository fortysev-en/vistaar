import { describe, expect, it, vi, afterEach } from 'vitest'
import { Platform } from '../src/platform'

class FakeBridge {
  static last: FakeBridge | null = null
  onservicecallback: ((msg: string) => void) | null = null
  calledUri = ''
  constructor() { FakeBridge.last = this }
  call(uri: string) { this.calledUri = uri }
}

afterEach(() => { vi.unstubAllGlobals() })

describe('Platform.luna', () => {
  it('rejects when the bus replies with returnValue:false (service not running)', async () => {
    vi.stubGlobal('window', { PalmServiceBridge: FakeBridge })
    const p = Platform.luna('ping', {})
    FakeBridge.last!.onservicecallback!(JSON.stringify({ returnValue: false, errorText: 'com.vistaar.tv.webos.service is not running.' }))
    await expect(p).rejects.toThrow('com.vistaar.tv.webos.service is not running.')
  })

  it('resolves with the reply when returnValue is true', async () => {
    vi.stubGlobal('window', { PalmServiceBridge: FakeBridge })
    const p = Platform.luna('ping', {})
    FakeBridge.last!.onservicecallback!(JSON.stringify({ returnValue: true, node: 'v18' }))
    await expect(p).resolves.toEqual({ returnValue: true, node: 'v18' })
  })
})

describe('Platform.relay on webOS', () => {
  it('falls back to the cloud relay when the native service is not running', async () => {
    vi.stubGlobal('window', { PalmServiceBridge: FakeBridge })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ json: () => Promise.resolve({ returnValue: true, status: 200, base64: 'AQID' }) }))
    const p = Platform.relay('fetchBytes', { url: 'https://api.jio.com/key' })
    FakeBridge.last!.onservicecallback!(JSON.stringify({ returnValue: false, errorText: 'com.vistaar.tv.webos.service is not running.' }))
    await expect(p).resolves.toEqual({ returnValue: true, status: 200, base64: 'AQID' })
  })
})
