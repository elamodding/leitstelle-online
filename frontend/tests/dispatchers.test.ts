import { describe, expect, it } from 'vitest'
import { handledToday, inTraining, trainingShare } from '@/lib/dispatchers'
import type { Dispatcher } from '@/lib/types'

const person: Dispatcher = {
  id: 1, name: 'Kim Beispiel', hiredAt: '2026-12-31T10:00:00Z', trainedAt: '2026-12-31T16:00:00Z', day: '2026-12-31', handled: 3,
}
const at = (time: string) => new Date(time).getTime()

describe('Disponenten', () => {
  it('sind erst nach der Ausbildung bereit', () => {
    expect(inTraining(person, at('2026-12-31T15:59:00Z'))).toBe(true)
    expect(inTraining(person, at('2026-12-31T16:00:00Z'))).toBe(false)
    expect(trainingShare(person, at('2026-12-31T13:00:00Z'))).toBe(0.5)
    expect(trainingShare({ ...person, trainedAt: person.hiredAt }, at('2026-12-31T10:00:00Z'))).toBe(1)
  })
  it('beginnen um Mitternacht nach deutscher Zeit von vorn', () => {
    expect(handledToday(person, at('2026-12-31T22:59:00Z'))).toBe(3)
    expect(handledToday(person, at('2026-12-31T23:01:00Z'))).toBe(0)
    expect(handledToday({ ...person, day: undefined, handled: 0 }, at('2026-12-31T12:00:00Z'))).toBe(0)
  })
})
