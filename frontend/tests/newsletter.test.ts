import { describe, expect, it } from 'vitest'
import type { NewsletterState } from '@/lib/types'
import { lossText, offerText, savedText } from '@/newsletter'

const state = (over: Partial<NewsletterState> = {}): NewsletterState => ({ active: false, verified: true, available: true, reward: 15000, keepHours: 48, loss: 0, ...over })

describe('Newsletter', () => {
  it('nennt Belohnung und Bedingung vor dem Aktivieren', () => {
    expect(offerText(state())).toMatch(/Einmalig 15\.000 Credits.*48 Stunden.*Minus/)
    expect(offerText(state({ keepHours: 0 }))).not.toContain('Stunden')
  })
  it('warnt nur, solange das Abbestellen etwas kostet', () => {
    expect(lossText(state({ active: true }))).toBe('')
    expect(lossText(state({ active: true, loss: 15000, lossUntil: '2026-12-28T12:00:00Z' }))).toContain('15.000 Credits')
  })
  it('meldet, was mit den Credits passiert ist', () => {
    expect(savedText(true, 15000)).toBe('Newsletter aktiviert. Du bekommst 15.000 Credits.')
    expect(savedText(true, 0)).toBe('Newsletter aktiviert')
    expect(savedText(false, -15000)).toBe('Newsletter abbestellt. 15.000 Credits wurden abgezogen.')
  })
})
