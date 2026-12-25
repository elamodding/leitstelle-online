import { describe, expect, it } from 'vitest'
import { allowed, gapText, resumeSpeed, speedText } from '@/lib/tempo'

describe('Einsatztempo', () => {
  it('bietet nur erlaubte Stufen und die schon gewählte an', () => {
    expect(allowed([0.5, 1, 2, 3, 5], 2, 1)).toEqual([0.5, 1, 2])
    expect(allowed([0.5, 1, 2, 3, 5], 2, 5)).toEqual([0.5, 1, 2, 5])
  })
  it('nennt den Abstand in runden Zahlen', () => {
    expect(gapText(7.5)).toBe('8 Sekunden')
    expect(gapText(37.5)).toBe('40 Sekunden')
    expect(gapText(150)).toBe('2,5 Minuten')
    expect(gapText(300)).toBe('5 Minuten')
  })
  it('macht nach der Pause sinnvoll weiter', () => {
    expect(resumeSpeed('1.5', 5)).toBe(1.5)
    expect(resumeSpeed('5', 2)).toBe(1)
    expect(resumeSpeed(null, 5)).toBe(1)
    expect(resumeSpeed('0', 5)).toBe(1)
    expect(speedText(0)).toBe('Pause')
    expect(speedText(1.5)).toBe('1,5x')
  })
})
