import { describe, expect, it, vi } from 'vitest'

vi.stubGlobal('localStorage', { getItem: () => null })
const { crowdAt, firstGuess, isDue, raised, recommend, speedOf } = await import('@/lib/quality')
const at = (fps: number) => ({ fps, capped: false })

describe('Empfehlung für die Grafik', () => {
  it('lässt flüssige Geräte, wie sie sind', () => {
    expect(recommend(at(60), 'high')).toBe('high')
    expect(recommend(at(28), 'medium')).toBe('medium')
  })
  it('geht je nach Ruckeln eine oder zwei Stufen herunter', () => {
    expect(recommend(at(30), 'high')).toBe('medium')
    expect(recommend(at(12), 'high')).toBe('low')
    expect(recommend(at(18), 'medium')).toBe('low')
  })
  it('kennt nach „Sparsam“ noch „Minimal“', () => {
    expect([recommend(at(16), 'low'), recommend(at(8), 'low'), recommend(at(3), 'minimal')]).toEqual(['low', 'minimal', 'minimal'])
  })
  it('schätzt neue Geräte vorsichtig ein', () => {
    expect([firstGuess(), firstGuess(4, 4), firstGuess(8, 2), firstGuess(2, 8)]).toEqual(['high', 'medium', 'low', 'low'])
  })
  it('zeichnet die Karte auf schnellen Bildschirmen nicht öfter als nötig', () => {
    expect([isDue(4.9, 9, false), isDue(4.9, 9, true), isDue(10, 9, false), isDue(16.7, 240, false), isDue(16.7, 240, true)]).toEqual([false, false, true, false, true])
  })
  it('zeigt weit herausgezoomt viel früher Punkte als nah dran', () => {
    expect([crowdAt(7), crowdAt(12), crowdAt(13), crowdAt(18)]).toEqual([250, 250, 2500, 2500])
  })
  it('hält eine feste Grenze von 30 Bildern nicht für Ruckeln', () => {
    const steady = speedOf(Array.from({ length: 100 }, (_, i) => 33.3 + (i % 3) * 0.2))
    expect(steady.capped).toBe(true)
    expect(recommend(steady, 'high')).toBe('high')
    const busy = speedOf(Array.from({ length: 100 }, (_, i) => (i % 2 ? 16.7 : 50)))
    expect(Math.round(busy.fps)).toBe(30)
    expect(busy.capped).toBe(false)
    expect(recommend(busy, 'high')).toBe('medium')
  })
  it('geht Stufe für Stufe wieder hinauf, aber nicht gleich nach einem Ruckeln', () => {
    const now = 1e12
    expect(raised(at(78), 'minimal', 'high', 0, now)).toBe('low')
    expect(raised(at(60), 'medium', 'high', now - 1, now)).toBe('high')
    expect(raised(at(60), 'medium', 'high', now + 1, now)).toBeUndefined()
    expect(raised(at(45), 'low', 'high', 0, now)).toBeUndefined()
    expect(raised(at(60), 'medium', 'medium', 0, now)).toBeUndefined()
    expect(raised(at(60), 'high', 'high', 0, now)).toBeUndefined()
  })
})
