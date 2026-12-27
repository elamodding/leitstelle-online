import { describe, expect, it } from 'vitest'
import { dayKey, localInput, monthDays } from '../src/lib/calendar'
import { MEDAL_METRIC, sortMedals } from '../src/lib/medals'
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
  it('zeigt verliehene zuerst, dann die nächsten Ziele', () => {
    const list = [medal('fern', 'MISSIONS', 5), medal('alt', 'MISSIONS', 100, '2026-01-01T00:00:00Z'), medal('nah', 'CALLS', 90), medal('neu', 'CALLS', 100, '2026-05-01T00:00:00Z')]
    expect(sortMedals(list).map((m) => m.medal.key)).toEqual(['neu', 'alt', 'nah', 'fern'])
  })
  it('verschweigt Auszeichnungen des Teams, bis man sie hat', () => {
    expect(sortMedals([medal('team', 'MANUAL', 0)])).toHaveLength(0)
    expect(sortMedals([medal('team', 'MANUAL', 0, '2026-01-01T00:00:00Z')])).toHaveLength(1)
    expect(MEDAL_METRIC.MANUAL).toContain('Team')
  })
})
