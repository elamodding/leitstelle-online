import { beforeEach, describe, expect, it, vi } from 'vitest'

const node = () => ({ connect: vi.fn(), disconnect: vi.fn() })
vi.mock('@/lib/sound', () => ({
  audio: () => ({ state: 'suspended', createGain: node }),
  ready: async () => false,
  bus: node,
  volumes: { phone: 100, master: 100 },
}))
vi.mock('@/speech', () => ({ loadVoices: async () => undefined, loadRecording: vi.fn() }))

const spoken: string[] = []
vi.stubGlobal('SpeechSynthesisUtterance', class { constructor(public text: string) {} })
vi.stubGlobal('speechSynthesis', {
  getVoices: () => [{ lang: 'de-DE', name: 'Anna', localService: true }],
  speak: (u: { text: string }) => void spoken.push(u.text),
  cancel: vi.fn(),
})

const { hangUp, leaveCall, talking, tell } = await import('@/telephone')
const line = (key: string) => ({ key, text: 'Hier brennt es!', speaker: 'FEMALE' as const, seed: 1 })

describe('Gespräche am Telefon', () => {
  beforeEach(hangUp)

  it('redet im neuen Gespräch weiter, wenn das Fenster des alten schließt', async () => {
    void tell([line('call:1:0')])
    await vi.waitFor(() => expect(talking.value).toBe('call:1:0'))
    void tell([line('call:2:0')])
    leaveCall('call', 1)
    await vi.waitFor(() => expect(talking.value).toBe('call:2:0'))
    leaveCall('crew', 2)
    expect(talking.value).toBe('call:2:0')
  })

  it('schweigt sofort, wenn das eigene Fenster schließt', async () => {
    void tell([line('call:1:0'), line('call:1:1')])
    await vi.waitFor(() => expect(talking.value).toBe('call:1:0'))
    const before = spoken.length
    leaveCall('call', 1)
    expect(talking.value).toBeUndefined()
    await new Promise((resolve) => setTimeout(resolve, 300))
    expect(spoken.length).toBe(before)
  })
})
