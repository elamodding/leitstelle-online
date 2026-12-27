import { createPinia, setActivePinia } from 'pinia'
import { describe, expect, it, vi } from 'vitest'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { HELICOPTER_SVG, buildingIcon, vehicleIcon } from '@/lib/icons'
import { ORG_NAMES } from '@/lib/orgs'
import { tutorialStep } from '@/lib/tutorial'
import type { Building, Mission, Org, Vehicle } from '@/lib/types'

const station = { id: 1, slots: 4, constructions: [] as Building['constructions'] } as Building
const hospital = { id: 2, slots: 0, constructions: [] as Building['constructions'] } as Building
const vehicle = (missionId?: number) => ({ id: 5, missionId }) as Vehicle
const mission = (vehicleIds: number[] = []) => ({ id: 9, vehicleIds }) as Mission

vi.mock('@/lib/sound', () => ({ playAlert: vi.fn(), playChat: vi.fn(), playEffect: vi.fn(), hornSample: vi.fn(), hush: vi.fn() }))
vi.mock('@/sounds', () => ({ loadSamples: vi.fn(async () => true) }))
vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {} })
vi.stubGlobal('document', { addEventListener: () => {} })

describe('tutorial', () => {
  it('follows the state of the game', () => {
    expect(tutorialStep([], [], [])).toBe('station')
    expect(tutorialStep([hospital], [], [])).toBe('station')
    expect(tutorialStep([{ ...hospital, constructions: [{ kind: 'BUILDING' }] } as Building], [], [])).toBe('build')
    expect(tutorialStep([station], [], [])).toBe('vehicle')
    expect(tutorialStep([station], [vehicle()], [])).toBe('wait')
    expect(tutorialStep([station], [vehicle()], [mission()])).toBe('alarm')
    expect(tutorialStep([station], [vehicle(9)], [mission()])).toBe('work')
    expect(tutorialStep([station], [vehicle()], [mission([5])])).toBe('work')
    expect(tutorialStep([station], [{ ...vehicle(9), status: 4 }], [mission()])).toBe('scene')
    expect(tutorialStep([station], [{ ...vehicle(9), status: 5 }], [])).toBe('transport')
  })

  it('ends with the first own mission that succeeds', async () => {
    setActivePinia(createPinia())
    const save = vi.spyOn(api, 'saveSettings').mockResolvedValue({ id: 7, settings: { tutorial: false } } as never)
    const game = useGame()
    game.me = { id: 7, settings: { tutorial: true, callsignScheme: 'x' } } as never
    const finish = (id: number, ownerId: number, success: boolean) => {
      game.missions.set(id, { ...mission(), id, ownerId, keyword: 'Müll', major: false })
      game.apply({ type: 'mission.finished', at: '', data: { id, success, credits: success ? 100 : 0 } } as never)
    }
    finish(1, 8, true)
    finish(2, 7, false)
    expect(save).not.toHaveBeenCalled()
    game.toasts.length = 0
    finish(3, 7, true)
    await vi.waitFor(() => expect(save).toHaveBeenCalledExactlyOnceWith({ tutorial: false, callsignScheme: 'x' }))
    expect(game.toasts.map((t) => t.text)).toEqual(['Müll: +100 Credits'])
    expect(game.dialog).toEqual({ kind: 'tour', finished: true })
    await vi.waitFor(() => expect(game.me?.settings.tutorial).toBe(false))
  })
})

describe('organisations', () => {
  it('have a name and an icon each', () => {
    const orgs = Object.keys(ORG_NAMES) as Org[]
    expect(orgs).toHaveLength(12)
    expect(new Set(orgs.map((org) => buildingIcon(undefined, org))).size).toBe(12)
  })

  it('draw helicopters differently from road vehicles', () => {
    expect(vehicleIcon('helicopter', 'ems')).toContain(HELICOPTER_SVG)
    expect(vehicleIcon('ambulance', 'ems')).not.toContain(HELICOPTER_SVG)
  })
})
