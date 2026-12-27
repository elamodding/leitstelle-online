import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

/** Ein Browser ohne Lautsprecher: merkt sich, was gestartet und angehalten wurde. */
class Param {
  value = 1
  events: [string, number, number][] = []
  setValueAtTime(value: number, at: number) { this.events.push(['set', value, at]) }
  setTargetAtTime(value: number, at: number) { this.events.push(['target', value, at]) }
  exponentialRampToValueAtTime() {}
  linearRampToValueAtTime() {}
  cancelScheduledValues(at: number) { this.events = this.events.filter((e) => e[2] < at) }
}
let sources: { started: boolean; stopped: boolean }[] = []
let context: FakeContext
class FakeContext {
  state = 'running'
  currentTime = 0
  destination = {}
  unlock: (() => void)[] = []
  gains: Param[] = []
  constructor() { context = this } // eslint-disable-line @typescript-eslint/no-this-alias
  resume() { return this.state === 'running' ? Promise.resolve() : new Promise<void>((resolve) => this.unlock.push(resolve)) }
  createGain() {
    const gain = new Param()
    this.gains.push(gain)
    return { gain, context: this, connect: (next: unknown) => next, disconnect() {} }
  }
  createBufferSource() {
    const source = { started: false, stopped: false, connect: (next: unknown) => next, start() { source.started = true }, stop() { source.stopped = true } }
    sources.push(source)
    return source
  }
  createOscillator() { return { ...this.createBufferSource(), frequency: new Param() } }
}

const sample = { buffer: { duration: 20 } as AudioBuffer, gain: 1 }
const store = new Map<string, string>()
const written = vi.fn((key: string, value: string) => void store.set(key, value))

describe('Töne', () => {
  beforeEach(() => {
    vi.resetModules()
    vi.useFakeTimers()
    sources = []
    store.clear()
    written.mockClear()
    vi.stubGlobal('AudioContext', FakeContext)
    vi.stubGlobal('localStorage', { getItem: (key: string) => store.get(key) ?? null, setItem: written })
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('schreibt Regler aus einem anderen Fenster nicht zurück', async () => {
    const { receiveVolumes, volumes } = await import('@/lib/sound')
    receiveVolumes({ key: 'volumes', newValue: JSON.stringify({ ring: 40, chat: 70 }) })
    expect(volumes.ring).toBe(40)
    expect(written).not.toHaveBeenCalled()
    volumes.ring = 50
    expect(written).toHaveBeenCalledTimes(1)
  })

  it('löst einen langen Ton ab, statt ihn zu überlagern', async () => {
    const { hush, playAlert, setSamples } = await import('@/lib/sound')
    setSamples({ sounds: new Map([['alert', sample]]), horns: new Map() })
    playAlert()
    playAlert()
    expect(sources.map((s) => s.stopped)).toEqual([true, false])
    hush('alert')
    expect(sources[1]!.stopped).toBe(true)
  })

  it('staut keine Töne auf, solange der Browser sie sperrt', async () => {
    const { audio, playAlert, setSamples, startRinging } = await import('@/lib/sound')
    setSamples({ sounds: new Map([['alert', sample], ['ring', sample]]), horns: new Map() })
    audio()
    context.state = 'suspended'
    const stop = startRinging()
    playAlert()
    await vi.advanceTimersByTimeAsync(65_000)
    context.state = 'running'
    context.unlock.forEach((resolve) => resolve())
    await vi.advanceTimersByTimeAsync(0)
    expect(sources.length).toBeLessThanOrEqual(1)
    await vi.advanceTimersByTimeAsync(21_000)
    stop()
    expect(sources.at(-1)!.stopped).toBe(true)
  })

  it('lässt ein eigenes Horn verstummen, wenn niemand mehr zeichnet', async () => {
    const { sound } = await import('@/lib/siren')
    sound('air', 1, sample)
    const level = context.gains.at(-1)!
    expect(level.events.at(-1)).toEqual(['set', 0, 1])
    context.currentTime = 0.8
    sound('air', 1, sample)
    expect(sources).toHaveLength(1)
    expect(level.events.at(-1)![2]).toBeCloseTo(1.8)
  })
})
