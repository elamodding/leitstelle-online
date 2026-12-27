import { describe, expect, it } from 'vitest'
import { claimText, factorOf, giftName, giftText, minutesText, readyRewards, redeemState, stacks } from '@/lib/rewards'
import { driveAt } from '@/lib/route'
import { hornChoice, hornOf } from '@/lib/siren'
import type { Booster, Rewards, Route, VehicleType } from '@/lib/types'

const NOW = Date.parse('2027-01-01T00:00:00Z')
const at = (minutes: number) => new Date(NOW + minutes * 60_000).toISOString()
const booster = (change: Partial<Booster>): Booster => ({
  id: 1, userId: 1, owner: 'Test', kind: 'BUILD', scope: 'PLAYER', factor: 2, minutes: 60, source: 'Test', createdAt: at(0), ...change,
})
const rewards = (change: Partial<Rewards>): Rewards => ({
  daily: { enabled: true, streak: 0, day: 1, claimed: false, nextAt: at(60), credits: [] },
  specials: [], boostersEnabled: true, boosters: [], active: [], projects: {}, ...change,
})

describe('Booster', () => {
  it('nennt Stärke, Dauer und Reichweite', () => {
    expect(giftName(booster({ kind: 'CREDITS' }))).toBe('Doppelte Credits')
    expect(giftName(booster({ kind: 'SPEED', factor: 1.5 }))).toBe('1,5-fache Fahrgeschwindigkeit')
    expect(giftText(booster({ kind: 'WORK', scope: 'ALLIANCE', minutes: 90 }))).toBe('Doppelte Einsatzgeschwindigkeit, 1 Std. 30 Min., für den ganzen Verbund')
    expect(minutesText(120)).toBe('2 Std.')
    expect(claimText({ credits: 8000, boosters: [booster({})] })).toBe('8.000 Credits, Booster „Doppelte Baugeschwindigkeit“')
  })

  it('zählt nur den stärksten laufenden', () => {
    const active = [
      booster({ startsAt: at(-10), endsAt: at(10) }),
      booster({ scope: 'ALLIANCE', factor: 3, startsAt: at(-10), endsAt: at(5) }),
      booster({ factor: 9, startsAt: at(10), endsAt: at(20) }),
    ]
    expect(factorOf(rewards({ active }), 'BUILD', NOW)).toBe(3)
    expect(factorOf(rewards({ active }), 'BUILD', NOW + 6 * 60_000)).toBe(2)
    expect(factorOf(rewards({ active: active.slice(0, 1) }), 'BUILD', NOW, true)).toBe(1)
    expect(factorOf(rewards({ active }), 'SPEED', NOW)).toBe(1)
    expect(factorOf(rewards({ active, boostersEnabled: false }), 'BUILD', NOW)).toBe(1)
    // Ein Verbandsprojekt gilt immer, auch ohne Booster und für Gebäude des Verbunds.
    expect(factorOf(rewards({ active, boostersEnabled: false, projects: { BUILD: 1.04 } }), 'BUILD', NOW, true)).toBe(1.04)
    expect(factorOf(rewards({ active, projects: { BUILD: 1.1 } }), 'BUILD', NOW)).toBeCloseTo(3.3)
  })

  it('fasst gleiche zusammen und setzt den ältesten zuerst ein', () => {
    const result = stacks([booster({ id: 4 }), booster({ id: 7 }), booster({ id: 8, minutes: 30 })])
    expect(result.map((s) => [s.first.id, s.count])).toEqual([[4, 2], [8, 1]])
  })
})

describe('Booster einlösen', () => {
  const running = (change: Partial<Booster>) => booster({ id: 9, startsAt: at(-10), endsAt: at(50), ...change })

  it('beginnt sofort oder nach dem letzten gleichen', () => {
    expect(redeemState(rewards({}), booster({}), NOW, false)).toEqual({})
    expect(redeemState(rewards({ active: [running({ kind: 'SPEED' })] }), booster({}), NOW, false)).toEqual({})
    const active = [running({}), running({ id: 10, startsAt: at(50), endsAt: at(110) })]
    expect(redeemState(rewards({ active }), booster({}), NOW, false)).toEqual({ after: at(110) })
    const week = [running({ endsAt: at(8 * 24 * 60) })]
    expect(redeemState(rewards({ active: week }), booster({}), NOW, false).blocked).toContain('genug')
  })

  it('schützt vor nutzlosem Einlösen', () => {
    const shared = rewards({ active: [running({ scope: 'ALLIANCE' })] })
    expect(redeemState(shared, booster({}), NOW, true).blocked).toContain('Verbund')
    expect(redeemState(shared, booster({ factor: 3 }), NOW, true)).toEqual({})
    expect(redeemState(rewards({}), booster({ scope: 'ALLIANCE' }), NOW, false).blocked).toBeDefined()
    expect(redeemState(shared, booster({ scope: 'ALLIANCE' }), NOW, true)).toEqual({ after: at(50) })
  })
})

it('zählt abholbare Belohnungen', () => {
  const reward = { id: 1, title: 'Silvester', text: '', startAt: at(0), endAt: at(720), credits: 1, boosters: [] }
  const both = rewards({ specials: [{ reward, claimed: false }] })
  expect(readyRewards(both, NOW - 1)).toBe(1)
  expect(readyRewards(both, NOW)).toBe(2)
  expect(readyRewards(both, NOW + 720 * 60_000)).toBe(1)
  expect(readyRewards(rewards({ daily: { ...both.daily, claimed: true } }), NOW)).toBe(0)
})

describe('Horn', () => {
  const type = (org: string, icon: string, capabilities = {}) => ({ org, icon, capabilities }) as unknown as VehicleType

  it('richtet sich beim THW nach der Wahl des Spielers', () => {
    expect(hornOf(type('thw', 'truck'))).toBe('electric')
    expect(hornOf(type('thw', 'bus'), true)).toBe('air')
    expect(hornOf(type('thw', 'truck', { horn: 'electric' }), true)).toBe('electric')
    expect(hornChoice(type('thw', 'truck'))).toBe(true)
    expect(hornChoice(type('thw', 'truck', { horn: 'air' }))).toBe(false)
    expect(hornChoice(type('fire', 'truck'))).toBe(false)
  })

  it('wechselt bei Rettungswagen und NEF nur an Kreuzungen', () => {
    for (const roles of [['RTW', 'KTW'], ['NEF']]) {
      expect(hornOf(type('ems', 'ambulance', { roles }))).toBe('electric')
      expect(hornOf(type('ems', 'ambulance', { roles }), false, true)).toBe('air')
    }
    expect(hornOf(type('ems', 'ambulance', { roles: ['KTW'] }), false, true)).toBe('electric')
    expect(hornOf(type('police', 'car', { horn: 'mixed' }), false, true)).toBe('air')
    expect(hornOf(type('ems', 'helicopter', { roles: ['NEF'] }), false, true)).toBeUndefined()
  })

  it('erkennt die Kreuzung an der langsamen Fahrt', () => {
    const route = {
      points: [[50, 10], [50.01, 10], [50.02, 10]], times: [0, 60_000, 120_000], junctions: [1], emergency: true,
    } as unknown as Route
    expect(driveAt(route, 60_000).crossing).toBe(true)
    expect(driveAt(route, 30_000).crossing).toBe(false)
    expect(driveAt({ ...route, emergency: false }, 60_000).crossing).toBe(false)
    // Neue Fahrten bringen das Bremsen schon vom Server mit, die Zeiten gelten unverändert.
    const smooth: Route = { ...route, smooth: true, points: [[50, 10], [50.01, 10], [50.0104, 10], [50.0108, 10], [50.02, 10]], times: [0, 60_000, 64_000, 68_000, 120_000], junctions: [2] }
    expect(driveAt(smooth, 64_000).crossing).toBe(true)
    expect(driveAt(smooth, 30_000).lon).toBeCloseTo(50.005, 5)
    expect(driveAt(smooth, 59_800).braking).toBe(true)
    expect(driveAt(smooth, 30_000)).toMatchObject({ crossing: false, braking: false })
  })
})
