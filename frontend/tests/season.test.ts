import { describe, expect, it, vi } from 'vitest'

vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => undefined })
const { burst, createFlake, fall, flakeCount, glow, launch, rise } = await import('@/lib/season')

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

describe('Feuerwerk', () => {
  it('steigt, platzt und verglüht', () => {
    const rocket = launch(800, 600, ['#fff'], () => 0.5)
    let steps = 0
    while (rise(rocket, 0.033) && steps < 500) steps++
    expect(steps).toBeGreaterThan(5)
    expect(rocket.y).toBeLessThan(300)
    let sparks = burst(rocket)
    for (let i = 0; i < 60; i++) sparks = sparks.filter((s) => glow(s, 0.033))
    expect(sparks).toHaveLength(0)
  })
})
