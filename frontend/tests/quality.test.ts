import { describe, expect, it, vi } from 'vitest'

vi.stubGlobal('localStorage', { getItem: () => null })
const { recommend } = await import('@/lib/quality')

describe('Empfehlung für die Grafik', () => {
  it('lässt flüssige Geräte, wie sie sind', () => {
    expect(recommend(60, 'high')).toBe('high')
    expect(recommend(45, 'medium')).toBe('medium')
  })
  it('geht je nach Ruckeln eine oder zwei Stufen herunter', () => {
    expect(recommend(30, 'high')).toBe('medium')
    expect(recommend(12, 'high')).toBe('low')
    expect(recommend(30, 'medium')).toBe('low')
  })
  it('empfiehlt nie weniger als sparsam', () => expect(recommend(5, 'low')).toBe('low'))
})
