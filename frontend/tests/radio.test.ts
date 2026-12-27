import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { Mission, Profile, RadioMessage, Vehicle, VehicleType, World } from '@/lib/types'
import { playCall, speak } from '@/speech'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.mock('@/speech', () => ({ playCall: vi.fn(), speak: vi.fn(), silence: vi.fn(), canSpeak: () => true }))

const at = '2026-12-26T12:00:00Z'
const message = (id: number, extra: Partial<RadioMessage> = {}) =>
  ({ id, userId: 1, vehicleId: 5, missionId: 3, status: 4, text: `Meldung ${id}`, handled: false, control: false, callsign: 'LF', createdAt: at, ...extra }) as RadioMessage
const request = message(1, { status: 5, request: 'SITUATION', text: 'Sprechwunsch: Lagemeldung' })
const spoken = () => vi.mocked(speak).mock.calls.map(([text]) => text)

describe('Funk mit Stimme', () => {
  function signedIn() {
    const game = useGame()
    game.me = { id: 1 } as Profile
    game.world = { ...game.world, features: { radioVoice: true } } as World
    game.missions.set(3, { id: 3, org: 'fire', keyword: 'Küchenbrand' } as unknown as Mission)
    return game
  }
  const receive = (game: ReturnType<typeof useGame>, data: RadioMessage) => game.apply({ type: 'radio.message', at, data })

  beforeEach(() => {
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => undefined })
    vi.stubGlobal('document', { addEventListener: () => undefined, hidden: false })
    vi.useFakeTimers({ now: new Date(at) })
    vi.mocked(speak).mockClear()
    vi.mocked(playCall).mockClear()
    setActivePinia(createPinia())
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('spricht nichts von allein, ein Sprechwunsch meldet sich nur mit einem Ton', () => {
    const game = signedIn()
    receive(game, request)
    receive(game, message(2))
    receive(game, message(3, { control: true }))
    expect(speak).not.toHaveBeenCalled()
    expect(playCall).toHaveBeenCalledTimes(1)
  })

  it('spricht die Lagemeldung nach dem Annehmen, auch wenn sie vor der Antwort des Servers kommt', async () => {
    const game = signedIn()
    receive(game, request)
    vi.spyOn(api, 'answerRadio').mockImplementation(async () => {
      receive(game, message(2, { vehicleId: 6 }))
      receive(game, message(3))
    })
    await game.answerReport(request)
    receive(game, message(4))
    expect(spoken()).toEqual(['Hier Leitstelle, kommen.', 'Meldung 3'])
  })

  it('schweigt, wenn das Annehmen scheitert oder die Antwort viel zu spät kommt', async () => {
    const game = signedIn()
    vi.spyOn(api, 'answerRadio').mockRejectedValueOnce(new Error('weg')).mockResolvedValueOnce(undefined)
    await game.answerReport(request)
    receive(game, message(2))
    await game.answerReport(request)
    vi.setSystemTime(new Date(at).getTime() + 60_000)
    receive(game, message(3))
    expect(spoken()).toEqual(['Hier Leitstelle, kommen.', 'Hier Leitstelle, kommen.'])
  })

  it('spricht die Frage nach dem Transportziel beim Öffnen, aber nur einmal', () => {
    const game = signedIn()
    receive(game, message(1, { status: 5, text: 'Sprechwunsch: Ziel für Patiententransport' }))
    game.openTransport(5)
    game.openTransport(5)
    expect(spoken()).toEqual(['Hier Leitstelle, kommen.', 'Sprechwunsch: Ziel für Patiententransport'])
  })

  it('kennt das Fahrzeug, das als nächstes eintrifft', () => {
    const game = signedIn()
    game.vehicleTypes = [
      { id: 1, org: 'fire', icon: 'truck', capabilities: {} }, { id: 2, org: 'ems', icon: 'helicopter', capabilities: {} },
    ] as unknown as VehicleType[]
    const vehicle = (id: number, typeId: number, seconds: number, emergency = true) =>
      game.vehicles.set(id, { id, typeId, userId: 1, status: 3, missionId: 3, nextMissionIds: [], arriveAt: new Date(new Date(at).getTime() + seconds * 1000).toISOString(), route: { emergency } } as unknown as Vehicle)
    const approach = () => {
      game.listen(message(1))
      return vi.mocked(speak).mock.lastCall![1].approach!()
    }
    vehicle(5, 1, 3)
    vehicle(6, 1, 8, false)
    expect(approach()).toBeUndefined()
    vehicle(7, 1, 20)
    expect(approach()).toEqual({ horn: 'air', arrival: 20 })
    vehicle(8, 2, 10)
    expect(approach()).toEqual({ horn: undefined, arrival: 10 })
  })
})
