import { describe, expect, it } from 'vitest'
import { isRecent } from '@/lib/update'

describe('Angekündigtes Update', () => {
  it('gilt eine halbe Stunde', () => {
    const now = Date.parse('2026-12-26T20:30:00Z')
    expect(isRecent('2026-12-26T20:29:00Z', now)).toBe(true)
    expect(isRecent('2026-12-26T19:59:00Z', now)).toBe(false)
    expect(isRecent(undefined, now)).toBe(false)
  })
})
