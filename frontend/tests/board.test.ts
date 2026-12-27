import { describe, expect, it } from 'vitest'
import { dayKey, localInput, monthDays } from '../src/lib/calendar'
import { highestMedals, MEDAL_METRIC, medalSeries } from '../src/lib/medals'
import type { MedalMetric, MedalProgress } from '../src/lib/types'

describe('Kalenderblatt', () => {
  it('beginnt am Montag und zeigt volle Wochen', () => {
    const days = monthDays(2027, 1)
    expect(days).toHaveLength(28)
    expect(dayKey(days[0]!)).toBe('2027-02-01')
    const january = monthDays(2027, 0)
    expect(dayKey(january[0]!)).toBe('2026-12-28')
    expect(dayKey(january.at(-1)!)).toBe('2027-01-31')
    expect(monthDays(2026, 10)).toHaveLength(42)
  })
  it('füllt das Eingabefeld in der Zeit des Geräts', () => {
    expect(localInput(new Date(2026, 11, 5, 7, 3))).toBe('2026-12-05T07:03')
  })
})

describe('Auszeichnungen', () => {
  const medal = (key: string, metric: MedalMetric, value: number, earnedAt?: string): MedalProgress => ({
    medal: { key, name: key, text: '', metric, target: 100, shape: 'STAR', metal: 'GOLD', ribbon: '#e3121b', credits: 0 }, value, earnedAt })
  it('fasst die Stufen zusammen und nennt das nächste Ziel', () => {
    const step = (key: string, target: number, value: number, earnedAt?: string) => {
      const m = medal(key, 'CALLS', value, earnedAt)
      return { ...m, medal: { ...m.medal, target, name: `${key.slice(0, -2)} in Gold` } }
    }
    const series = medalSeries([step('ohr-2', 500, 90), step('ohr-1', 50, 90, '2026-01-01T00:00:00Z'), step('tag-1', 100, 90), step('voll-1', 1, 1, '2026-01-01T00:00:00Z'), medal('team', 'MANUAL', 0)])
    expect(series.map((s) => [s.key, s.steps.length, s.next?.medal.key])).toEqual([['tag', 1, 'tag-1'], ['ohr', 2, 'ohr-2'], ['voll', 1, undefined]])
    expect(series[1]!.name).toBe('ohr')
    const earned = [step('ohr-1', 50, 0, 'x'), step('ohr-2', 500, 0, 'x'), step('tag-1', 1, 0, 'x')].map((m) => ({ medal: m.medal, earnedAt: 'x' }))
    expect(highestMedals(earned).map((m) => m.medal.key)).toEqual(['ohr-2', 'tag-1'])
  })
  it('verschweigt Auszeichnungen des Teams, bis man sie hat', () => {
    expect(medalSeries([medal('team', 'MANUAL', 0)])).toHaveLength(0)
    expect(medalSeries([medal('team', 'MANUAL', 0, '2026-01-01T00:00:00Z')])).toHaveLength(1)
    expect(MEDAL_METRIC.MANUAL).toContain('Team')
  })
})
