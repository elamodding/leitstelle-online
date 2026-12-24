import { describe, expect, it } from 'vitest'
import { daysText, dutyText, overnight } from '../src/lib/duty'

describe('Dienstzeit', () => {
  it('fasst zusammenhängende Tage zusammen', () => {
    expect(daysText([1, 2, 3, 4, 5])).toBe('Mo bis Fr')
    expect(daysText([1, 3])).toBe('Mo, Mi')
    expect(daysText([6, 7])).toBe('Sa, So')
    expect(daysText([1, 2, 3, 4, 5, 6, 7])).toBe('')
  })
  it('nennt Uhrzeit und Tage', () => {
    const at = (from: string, to: string, ...days: number[]) => days.map((day) => ({ day, from, to }))
    expect(dutyText({ days: at('06:00', '16:45', 1, 2, 3, 4, 5, 6, 7) })).toBe('06:00 bis 16:45 Uhr')
    expect(dutyText({ days: [...at('06:00', '16:45', 1, 2, 3, 4, 5), ...at('08:00', '13:00', 6)] }))
      .toBe('06:00 bis 16:45 Uhr, Mo bis Fr; 08:00 bis 13:00 Uhr, Sa')
    expect(dutyText({ days: at('07:00', '07:00', 7) })).toBe('24 Stunden ab 07:00 Uhr, So')
  })
  it('erkennt Nachtdienste', () => {
    expect(overnight({ from: '18:00', to: '06:00' })).toBe(true)
    expect(overnight({ from: '06:00', to: '16:45' })).toBe(false)
    expect(overnight({ from: '06:00', to: '' })).toBe(false)
  })
})
