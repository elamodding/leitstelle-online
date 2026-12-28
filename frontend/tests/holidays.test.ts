import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { currentPhase, LOOKS, nextFigure, spanText } from '@/lib/holidays'
import { METRIC_NAME, questText, roundName } from '@/lib/quests'
import type { HolidayPhase, QuestRound } from '@/lib/types'

const phase = (key: HolidayPhase['key'], startsAt: string, endsAt: string): HolidayPhase => ({ key, startsAt, endsAt, decoration: true, falling: true, catchSeconds: 30, missions: 1 })

describe('Feiertage', () => {
  it('wechseln auf die Sekunde genau', () => {
    const phases = [phase('WINTER', '2026-12-26T23:00:00Z', '2026-12-30T23:00:00Z'), phase('NEW_YEAR', '2026-12-30T23:00:00Z', '2027-01-02T23:00:00Z')]
    const at = (iso: string) => currentPhase(phases, new Date(iso).getTime())?.key
    expect(at('2026-12-26T22:59:59Z')).toBeUndefined()
    expect(at('2026-12-30T22:59:59Z')).toBe('WINTER')
    expect(at('2026-12-30T23:00:00Z')).toBe('NEW_YEAR')
    expect(at('2027-01-02T23:00:00Z')).toBeUndefined()
    expect(currentPhase(undefined, 0)).toBeUndefined()
  })

  it('beschreiben ihre Figuren', () => {
    const quest = (target: number) => ({ metric: 'CATCH' as const, target, credits: 1, boosters: [] })
    expect(questText(quest(10), 'NEW_YEAR')).toBe('Klicke 10 Raketen an')
    expect(questText(quest(1), 'CHRISTMAS')).toBe('Klicke einen Weihnachtsmann an')
    expect(questText(quest(2))).toBe('Klicke 2 Figuren an')
    expect(roundName({ period: 'HOLIDAY', holiday: 'EASTER' } as QuestRound)).toBe(LOOKS.EASTER.name)
    expect(METRIC_NAME.CATCH).toBeTruthy()
  })

  it('haben jeder eine eigene Figur', () => {
    const drawn = readFileSync('src/components/HolidayFigure.vue', 'utf8')
    for (const key of Object.keys(LOOKS)) if (key !== 'WINTER') expect(drawn).toContain(`holiday === '${key}'`)
  })

  it('lassen Figuren nie schneller kommen, als der Server sie zählt', () => {
    expect(nextFigure(30, () => 0)).toBeGreaterThan(30_000 * 0.6)
    expect(nextFigure(30, () => 1)).toBe(37_500)
  })

  it('nennen ihren Zeitraum', () => {
    expect(spanText('2026-12-31', '2027-01-02')).toBe('31. Dezember bis 2. Januar')
    expect(spanText('2027-02-14', '2027-02-14')).toBe('14. Februar')
  })
})
