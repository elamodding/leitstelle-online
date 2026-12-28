import { describe, expect, it } from 'vitest'
import { glide, wheelSteps } from '@/lib/zoomSteps'

describe('Stufenloses Zoomen', () => {
  it('begrenzt große Sprünge und versteht Trackpads', () => {
    expect(wheelSteps(900, undefined)).toBe(0.7)
    expect(wheelSteps(-900, undefined)).toBe(-0.7)
    expect(wheelSteps(40, undefined)).toBe(0.5)
    expect(wheelSteps(0, 7)).toBeCloseTo(-0.1)
  })

  it('gleitet unabhängig von der Bildrate und kommt genau an', () => {
    expect(glide(12, 13, 80)).toBeCloseTo(12.632, 2)
    expect(glide(glide(12, 13, 40), 13, 40)).toBeCloseTo(glide(12, 13, 80), 9)
    expect(glide(12.999, 13, 16)).toBe(13)
    expect(glide(12, 12, 16)).toBe(12)
  })
})
