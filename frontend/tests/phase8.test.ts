import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { FIELD_LENGTH, fieldOf, isRinging, isUnanswered, noteDown, PATIENT_QUESTIONS, PROTOCOL_FIELDS, QUESTIONS, questionLabel } from '@/lib/call'
import { playAlert } from '@/lib/sound'
import type { Building, Mission, RadioMessage, Vehicle } from '@/lib/types'
import { isWaiting, musterOf } from '@/lib/volunteers'

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))

beforeEach(() => {
  setActivePinia(createPinia())
  vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
  vi.stubGlobal('document', { addEventListener: () => {}, cookie: 'XSRF-TOKEN=x' })
  vi.mocked(playAlert).mockClear()
})

const NOW = Date.parse('2026-12-24T18:00:00Z')
const at = (seconds: number) => new Date(NOW + seconds * 1000).toISOString()

describe('emergency call protocol', () => {
  it('collects answers in their field without repeating them', () => {
    const first = noteDown({}, fieldOf('CONSCIOUSNESS'), 'Sie ist wach.')
    const second = noteDown(first, fieldOf('BREATHING'), 'Atmet schnell.')
    expect(second).toEqual({ CONDITION: 'Sie ist wach. Atmet schnell.' })
    expect(noteDown(second, 'CONDITION', 'Sie ist wach.')).toBe(second)
    expect(noteDown({ NOTES: 'x'.repeat(FIELD_LENGTH) }, 'NOTES', 'mehr').NOTES).toHaveLength(FIELD_LENGTH)
  })

  it('has a label and an existing field for every question', () => {
    const fields = new Set(PROTOCOL_FIELDS.map((f) => f.key))
    for (const { key } of [...QUESTIONS, ...PATIENT_QUESTIONS]) {
      expect(questionLabel(key)).toMatch(/\?$/)
      expect(fields.has(fieldOf(key))).toBe(true)
    }
  })

  it('rings until answered and leaves the alert tone to ordinary missions', () => {
    const game = useGame()
    const mission = (id: number, call?: object) => ({ id, version: 1, call }) as unknown as Mission
    game.me = { id: 7 } as never
    game.sound = true
    const ringing = mission(1, { state: 'RINGING', answered: false })
    game.apply({ type: 'mission.created', at: '', data: ringing })
    expect(playAlert).not.toHaveBeenCalled()
    game.apply({ type: 'mission.created', at: '', data: mission(2) })
    expect(playAlert).toHaveBeenCalledOnce()
    expect(isUnanswered(ringing)).toBe(true)
    const answered = mission(1, { state: 'RINGING', answered: true })
    expect([isUnanswered(answered), isRinging(answered)]).toEqual([false, true])
  })
})

describe('volunteers', () => {
  const responder = (arrive: number) => ({ route: { points: [], times: [] }, departAt: at(-10), arriveAt: at(arrive) }) as never
  const building = { muster: { alarmedAt: at(-10), readyAt: at(50), responders: [responder(-1), responder(30)] } } as unknown as Building

  it('counts who has arrived and when the station moves out', () => {
    expect(musterOf(building, NOW)).toEqual({ arrived: 1, total: 2, seconds: 50 })
    expect(musterOf(building, NOW + 60_000)).toBeUndefined()
    expect(musterOf({} as Building, NOW)).toBeUndefined()
  })

  it('knows a vehicle that still waits at the station', () => {
    expect(isWaiting({ status: 3, departAt: at(5) }, NOW)).toBe(true)
    expect(isWaiting({ status: 3, departAt: at(-5) }, NOW)).toBe(false)
    expect(isWaiting({ status: 1, departAt: at(5) }, NOW)).toBe(false)
  })
})

describe('situation reports', () => {
  it('shows status 5 for own open reports only', () => {
    const game = useGame()
    game.me = { id: 7 } as never
    const vehicle = { id: 3, status: 4, userId: 7 } as Vehicle
    const message = { id: 9, vehicleId: 3, userId: 7, status: 5, handled: false } as RadioMessage
    game.radio = [message]
    expect(game.statusOf(vehicle)).toBe(4)
    game.radio = [{ ...message, request: 'SITUATION' }]
    expect(game.statusOf(vehicle)).toBe(5)
    game.radio = [{ ...message, request: 'SITUATION', handled: true }]
    expect(game.statusOf(vehicle)).toBe(4)
  })
})
