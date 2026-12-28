import { describe, expect, it } from 'vitest'
import { answered, emptyAnswer } from '@/lib/feedback'
import type { QuestionKind } from '@/lib/types'

const question = (kind: QuestionKind) => ({ text: 'Wie war es?', kind, options: ['A', 'B'], comment: true })

describe('Feedback-Fragen in Pop-ups', () => {
  it('lässt sich erst absenden, wenn die Frage beantwortet ist', () => {
    for (const kind of ['STARS', 'FACES', 'SCALE', 'YES_NO', 'CHOICE', 'MULTI', 'TEXT'] as const) expect(answered(question(kind), emptyAnswer())).toBe(false)
    expect(answered(question('STARS'), { ...emptyAnswer(), text: 'nur ein Kommentar' })).toBe(false)
    expect(answered(question('TEXT'), { ...emptyAnswer(), text: '  ' })).toBe(false)
    expect(answered(question('TEXT'), { ...emptyAnswer(), text: 'Gut' })).toBe(true)
    expect(answered(question('MULTI'), { ...emptyAnswer(), picks: [1] })).toBe(true)
  })

  it('zählt „Nein“ und die 0 auf der Skala als Antwort', () => {
    expect(answered(question('YES_NO'), { ...emptyAnswer(), rating: 0 })).toBe(true)
    expect(answered(question('SCALE'), { ...emptyAnswer(), rating: 0 })).toBe(true)
  })
})
