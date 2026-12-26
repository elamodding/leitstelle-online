import { describe, expect, it, vi } from 'vitest'

vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => undefined })
const { createFlake, fall, flakeCount } = await import('@/lib/season')

describe('Schneeflocken', () => {
  it('bleiben auf kleinen und großen Bildschirmen im Rahmen', () => {
    expect(flakeCount(320, 480)).toBe(18)
    expect(flakeCount(3840, 2160)).toBe(70)
  })

  it('fallen und kommen oben wieder herein', () => {
    const flake = createFlake(800, 600, () => 0.5)
    const y = flake.y
    fall(flake, 1, 800, 600)
    expect(flake.y).toBeGreaterThan(y)
    for (let i = 0; i < 300; i++) fall(flake, 0.1, 800, 600)
    expect(flake.y).toBeGreaterThanOrEqual(-flake.size)
    expect(flake.y).toBeLessThanOrEqual(600 + flake.size)
    expect(flake.x).toBeGreaterThanOrEqual(-flake.size)
  })
})
