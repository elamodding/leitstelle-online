import { describe, expect, it, vi } from 'vitest'
import type { DiscordOffer, Profile } from '@/lib/types'
import { codeOpen, discordCredits, hintFor, keepCode, needsLink, offerFor, rememberCode, takeBrought } from '@/weeklyCode'

const DAY = 24 * 3_600_000
const NOW = 100 * DAY
const offer = (open: boolean, redeemed?: boolean, id = 4): DiscordOffer => ({
  open, reward: open ? 15_000 : 0, invite: '',
  code: redeemed === undefined ? undefined : { id, credits: 10_000, redeemed, nextAt: '2027-01-08T17:00:00Z', locked: false },
})

describe('Wochencode', () => {
  it('zählt, was auf Discord noch wartet', () => {
    expect(discordCredits(offer(true, false))).toBe(25_000)
    expect(discordCredits(offer(true, true))).toBe(15_000)
    expect(discordCredits(offer(false, false))).toBe(10_000)
    expect(discordCredits(undefined)).toBe(0)
    expect(codeOpen(offer(true))).toBe(false)
  })
  it('lädt ohne Verknüpfung ein und meldet sonst neue Codes', () => {
    expect(hintFor(undefined, {}, NOW)).toBeUndefined()
    expect(hintFor(offer(true), {}, NOW)).toBe('JOIN')
    expect(hintFor(offer(false, false), {}, NOW)).toBe('CODE')
    expect(hintFor(offer(false, true), {}, NOW)).toBeUndefined()
  })
  it('lässt Discord in Einführung, Übung und fremder Ansicht weg', () => {
    const me = (rest: object) => ({ settings: {}, ...rest }) as Profile
    expect(offerFor(me({}), offer(true), false)).toBeDefined()
    expect(offerFor(me({}), offer(true), true)).toBeUndefined()
    expect(offerFor(me({ practice: true }), offer(true), false)).toBeUndefined()
    expect(offerFor(me({ settings: { tutorial: true } }), offer(true), false)).toBeUndefined()
    expect(offerFor(undefined, offer(true), false)).toBeUndefined()
  })
  it('hebt den Code auf, bis das Konto verknüpft ist', () => {
    const only = (locked: boolean, open = locked) => ({ ...offer(open, false), code: { ...offer(open, false).code!, locked } })
    expect(needsLink(only(true))).toBe(true)
    expect(needsLink(only(false))).toBe(false)
    expect(needsLink(offer(true, false))).toBe(false)
    // Der Bot ist aus: gesperrt bleibt gesperrt, und das Spiel wirbt nicht damit.
    expect(needsLink(only(true, false))).toBe(true)
    expect(hintFor(only(true, false), {}, NOW)).toBeUndefined()
    expect(discordCredits(only(true, false))).toBe(0)
    const kept = new Map<string, string>()
    vi.stubGlobal('sessionStorage', { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => kept.set(k, v), removeItem: (k: string) => kept.delete(k) })
    vi.stubGlobal('location', { search: '' })
    keepCode(' ')
    expect(takeBrought(only(false))).toBe('')
    keepCode(' MELDER-AB3CD ')
    expect(takeBrought(only(true))).toBe('')
    expect(takeBrought(only(true, false))).toBe('')
    expect(takeBrought(undefined)).toBe('')
    expect(takeBrought(only(false))).toBe('MELDER-AB3CD')
    expect(takeBrought(only(false))).toBe('')
    vi.unstubAllGlobals()
  })
  it('merkt sich den Code aus dem Link', () => {
    const kept: string[] = []
    const store = { setItem: (_: string, value: string) => void kept.push(value) }
    rememberCode('?wochencode=%20MELDER-AB3CD%20', store)
    rememberCode('?forum=1', store)
    expect(kept).toEqual(['MELDER-AB3CD'])
  })
  it('kommt nach dem Schließen erst mit einem neuen Code oder nach drei Tagen wieder', () => {
    expect(hintFor(offer(true, false), { at: NOW - DAY, code: 4 }, NOW)).toBeUndefined()
    expect(hintFor(offer(true, false), { at: NOW - 4 * DAY, code: 4 }, NOW)).toBe('JOIN')
    expect(hintFor(offer(true, false, 5), { at: NOW - DAY, code: 4 }, NOW)).toBe('JOIN')
    expect(hintFor(offer(false, false), { at: NOW - 9 * DAY, code: 4 }, NOW)).toBeUndefined()
    expect(hintFor(offer(false, false, 5), { at: NOW - DAY, code: 4 }, NOW)).toBe('CODE')
  })
})
