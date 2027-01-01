import { describe, expect, it } from 'vitest'
import { tripText } from '@/lib/courses'
import { isStranded, restockText, serviceText } from '@/lib/restock'

const UNTIL = '2027-01-01T12:00:00Z'

describe('Wartung und Pannen', () => {
  it('unterscheidet Straße, Heimweg und Werkstatt', () => {
    const stranded = { schoolTrip: true, restock: { work: ['REPAIR' as const], until: UNTIL } }
    expect(isStranded(stranded)).toBe(true)
    expect(restockText(stranded)).toContain('liegen geblieben')
    const home = { schoolTrip: true, arriveAt: UNTIL, restock: { work: ['REPAIR' as const] } }
    expect(isStranded(home)).toBe(false)
    expect(tripText(home)).toContain('zur Reparatur heim, Ankunft')
    expect(restockText({ restock: { work: ['REPAIR', 'WATER'], until: UNTIL } })).toMatch(/^Wasser auffüllen, Reparatur bis/)
  })

  it('nennt den Abstand zur nächsten Wartung', () => {
    expect(serviceText({ sinceService: 400_000 }, 1000)).toBe('Nächste Wartung in 600 km')
    expect(serviceText({}, 1000)).toBe('Nächste Wartung in 1.000 km')
    expect(serviceText({ sinceService: 1_000_000 }, 1000)).toContain('fällig')
  })
})
