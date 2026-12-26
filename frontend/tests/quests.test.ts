import { describe, expect, it } from 'vitest'
import { bonusText, METRIC_NAME, ordered, questText } from '@/lib/quests'
import type { QuestMetric, QuestRound } from '@/lib/types'

describe('Missionen', () => {
  it('describes every goal in one and many', () => {
    const text = (metric: QuestMetric, target: number, org?: 'fire') => questText({ metric, target, org, credits: 1, boosters: [] })
    expect(text('MISSIONS', 3, 'fire')).toBe('Schließe 3 Einsätze der Feuerwehr ab')
    expect(text('MISSIONS', 1)).toBe('Schließe einen Einsatz ab')
    expect(text('EARNED', 15000)).toBe('Verdiene 15.000 Credits mit Einsätzen')
    for (const metric of Object.keys(METRIC_NAME) as QuestMetric[]) for (const n of [1, 5]) expect(text(metric, n)).toMatch(/^[A-ZÄÖÜ].+[^.]$/)
    expect(questText({ title: 'Eigener Text', metric: 'BUILT', target: 1, credits: 1, boosters: [] })).toBe('Eigener Text')
  })

  it('shows finished ones first and claimed ones last', () => {
    const quest = (id: number, progress: number, claimed = false) => ({ id, progress, claimed, quest: { metric: 'BUILT' as const, target: 4, credits: 1, boosters: [] } })
    const round = { quests: [quest(1, 4, true), quest(2, 1), quest(3, 4), quest(4, 3)] } as unknown as QuestRound
    expect(ordered(round).map((q) => q.id)).toEqual([3, 4, 2, 1])
    expect(bonusText({ credits: 5000, random: true, boosters: [] })).toBe('5.000 Credits · ein zufälliger Booster')
  })
})
