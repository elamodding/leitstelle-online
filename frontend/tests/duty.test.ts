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
    expect(dutyText({ from: '06:00', to: '16:45', days: [1, 2, 3, 4, 5, 6, 7] })).toBe('06:00 bis 16:45 Uhr')
    expect(dutyText({ from: '06:00', to: '16:45', days: [1, 2, 3, 4, 5] })).toBe('06:00 bis 16:45 Uhr, Mo bis Fr')
  })
  it('erkennt Nachtdienste', () => {
    expect(overnight({ from: '18:00', to: '06:00' })).toBe(true)
    expect(overnight({ from: '06:00', to: '16:45' })).toBe(false)
  })
})
