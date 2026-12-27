import { describe, expect, it } from 'vitest'
import { pageZoom, tooSmall } from '@/lib/pageZoom'

describe('Browser-Zoom', () => {
  it('erkennt eine stark verkleinerte Seite', () => {
    expect(pageZoom(1920, 5760)).toBeCloseTo(0.333, 2)
    expect(tooSmall(pageZoom(1920, 5760), 0)).toBe(true)
    expect(tooSmall(pageZoom(1920, 1920), 0)).toBe(false)
    expect(tooSmall(pageZoom(1920, 2400), 0)).toBe(false)
  })

  it('meldet sich nicht ohne Angaben und nicht bei vergrößerter Seite', () => {
    expect(pageZoom(0, 1000)).toBe(1)
    expect(pageZoom(1920, 960)).toBe(1)
  })

  it('bleibt still, wenn der Spieler es so klein haben will', () => {
    expect(tooSmall(0.5, 0.5)).toBe(false)
    expect(tooSmall(0.33, 0.5)).toBe(true)
  })
})
