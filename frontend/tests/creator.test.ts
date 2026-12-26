import { describe, expect, it } from 'vitest'
import { inviteLink, isEmpty, progress, randomPlan, rememberInvite, rewardText, weakStages } from '@/creator'
import type { CreatorCode } from '@/lib/types'

const none = { credits: 0, points: 0, boosters: [] }
const COUNTS = [1, 3, 5, 10, 15, 20, 25, 50, 75, 100, 200, 500, 1000]

describe('Creator-Codes', () => {
  it('merkt sich den Code aus dem Link', () => {
    const kept: string[] = []
    const store = { setItem: (_: string, value: string) => void kept.push(value) }
    expect(rememberInvite('?creator=Blaulicht%20', store)).toBe(true)
    expect(rememberInvite('?verbund=5', store)).toBe(false)
    expect(kept).toEqual(['Blaulicht'])
    expect(inviteLink('Blau_1', 'https://example.org/')).toBe('https://example.org/?creator=Blau_1')
  })
  it('zeigt den Weg zur nächsten Stufe', () => {
    const code = { registrations: 4, steps: [{ count: 1, reachedAt: 'x' }, { count: 3, reachedAt: 'x' }, { count: 5 }, { count: 10 }] } as unknown as CreatorCode
    expect(progress(code)).toMatchObject({ missing: 1, share: 0.5, next: { count: 5 } })
    expect(progress({ ...code, registrations: 10 })).toBeUndefined()
  })
  it('würfelt steigende Belohnungen aus, auch an den Rändern des Zufalls', () => {
    for (const random of [() => 0, () => 0.999999, Math.random, Math.random]) {
      const plan = randomPlan(COUNTS, random)
      expect(plan.stages.map((s) => s.count)).toEqual(COUNTS)
      expect(weakStages(plan)).toEqual([])
      expect(isEmpty(plan.welcome)).toBe(false)
      for (const { reward } of plan.stages) {
        expect(Number.isInteger(reward.credits) && Number.isInteger(reward.points)).toBe(true)
        expect(reward.credits).toBeLessThanOrEqual(100_000_000)
        expect(reward.boosters.every((b) => b.minutes <= 10_080 && b.factor >= 1.1)).toBe(true)
      }
    }
  })
  it('nennt nur, was es gibt', () => {
    expect(rewardText({ ...none, credits: 5000 })).toBe('5.000 Credits')
    expect(rewardText({ ...none, points: 10, boosters: [{ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 }] })).toBe('10 Rangpunkte · Doppelte Credits, 1 Std.')
    expect(weakStages({ welcome: none, stages: [{ count: 3, reward: none }, { count: 1, reward: { ...none, credits: 1 } }] })).toEqual([3])
  })
})
