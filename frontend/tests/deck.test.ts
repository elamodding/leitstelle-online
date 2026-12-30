import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import { missionDesk, spellCode } from '@/lib/deck'
import { volumes } from '@/lib/sound'

vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { activeElement: null, visibilityState: 'visible', hasFocus: () => true, addEventListener: () => {} })
vi.stubGlobal('window', { addEventListener: () => {}, removeEventListener: () => {}, location: { search: '' } })
const showDeck = vi.fn<(tab: string, view: object) => Promise<void>>(() => Promise.resolve())
vi.mock('@/lib/api', async (load) => {
  const real = await load<typeof import('@/lib/api')>()
  return { ...real, api: new Proxy(real.api, { get: (target, key) => (key === 'showDeck' ? showDeck : key === 'transport' ? transport : key === 'transportOptions' ? (id: number) => Promise.resolve({ destinations: id === 1 ? [] : [{ buildingId: 70 + id, name: 'Klinik', free: 1, seconds: 60, suitable: true, far: false }] }) : key === 'deck' ? () => Promise.resolve({ available: true, devices: [] }) : key in target ? () => new Promise(() => undefined) : undefined) }) }
})
const transport = vi.fn<(vehicle: number, building: number) => Promise<void>>(() => Promise.resolve())
const { useDeck } = await import('@/deck')
const { useGame } = await import('@/game')

function start(setup = false) {
  const game = useGame()
  game.me = { id: 1, settings: { setup } } as never
  game.world = { ...game.world, features: { ...game.world.features, streamDeck: true } }
  const deck = useDeck()
  return { game, deck }
}

describe('Stream Deck', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    missionDesk.value = undefined
    showDeck.mockClear()
  })
  it('zeigt den Code in zwei Gruppen', () => {
    expect(spellCode('ABCD2345')).toBe('ABCD 2345')
  })
  it('stellt den Ton stumm und danach wieder so laut wie vorher', () => {
    const { deck } = start()
    volumes.master = 70
    deck.run('sound.mute', '')
    expect(volumes.master).toBe(0)
    deck.run('sound.mute', '')
    expect(volumes.master).toBe(70)
    deck.run('sound.step', '-500')
    expect(volumes.master).toBe(0)
    deck.run('sound.step', 'x')
    expect(volumes.master).toBe(0)
  })
  it('öffnet ein Fenster und schließt es beim zweiten Druck', () => {
    const { game, deck } = start()
    deck.run('window.open', 'inbox')
    expect(game.dialog).toEqual({ kind: 'inbox' })
    deck.run('window.open', 'inbox')
    expect(game.dialog).toBeNull()
    deck.run('window.open', 'gibtesnicht')
    expect(game.dialog).toBeNull()
  })
  it('drückt im offenen Einsatz dieselben Knöpfe wie der Spieler', () => {
    const { deck } = start()
    const pressed: string[] = []
    deck.run('mission.alarm', '')
    missionDesk.value = {
      selected: 2, missing: 0,
      suitable: () => pressed.push('suitable'), preset: (id) => pressed.push(`preset ${id}`), alarm: (next) => pressed.push(`alarm ${next}`),
      share: () => pressed.push('share'), recall: () => pressed.push('recall'),
    }
    for (const [action, value] of [['mission.suitable', ''], ['mission.preset', '7'], ['mission.alarm', ''], ['mission.alarmNext', ''], ['mission.neu', '']] as const) deck.run(action, value)
    expect(pressed).toEqual(['suitable', 'preset 7', 'alarm false', 'alarm true'])
  })
  it('schickt bei schnellem Drücken jeden Sprechwunsch einmal los und überspringt, was nirgends passt', async () => {
    const { game, deck } = start()
    for (const id of [1, 2, 3]) game.vehicles.set(id, { id, userId: 1, status: 5, callsign: `RTW ${id}` } as never)
    game.radio = [3, 2, 1].map((id) => ({ id: id * 10, vehicleId: id, status: 5, handled: false, userId: 1 })) as never
    deck.run('radio.nearest', '')
    deck.run('radio.nearest', '')
    await vi.waitFor(() => expect(transport).toHaveBeenCalledTimes(2))
    expect(transport.mock.calls.map(([vehicle, building]) => [vehicle, building]).sort()).toEqual([[2, 72], [3, 73]])
  })
  it('tut beim Einrichten und abgeschaltet nichts', () => {
    const { game, deck } = start(true)
    deck.run('window.open', 'inbox')
    expect(game.dialog).toBeFalsy()
    game.me = { id: 1, settings: { setup: false } } as never
    game.world = { ...game.world, features: { ...game.world.features, streamDeck: false } }
    deck.run('window.open', 'inbox')
    expect(game.dialog).toBeFalsy()
  })
  it('meldet das Fenster nur, wenn ein Gerät verbunden ist', async () => {
    vi.useFakeTimers()
    const { game, deck } = start()
    game.connected = true
    await vi.advanceTimersByTimeAsync(1000)
    expect(showDeck).not.toHaveBeenCalled()
    deck.state = { available: true, devices: [{ id: 1, name: 'PC', createdAt: '', lastUsedAt: '' }] }
    await nextTick()
    await vi.advanceTimersByTimeAsync(300)
    expect(showDeck).toHaveBeenCalledTimes(1)
    expect(showDeck.mock.calls[0]![1]).toMatchObject({ idle: 0, open: 0, selected: 0 })
    vi.useRealTimers()
  })
})
