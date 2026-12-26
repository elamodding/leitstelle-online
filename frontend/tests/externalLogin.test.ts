import { describe, expect, it } from 'vitest'
import { confirmedText, externalResult, externalWaits, needsPassword } from '@/externalLogin'

describe('Anmelden über Discord und Google', () => {
  it('liest das Ergebnis aus der Adresse', () => {
    expect(externalResult('?anmeldung=verbunden')?.kind).toBe('success')
    expect(externalResult('?anmeldung=fehler')?.kind).toBe('error')
    expect(externalResult('?anmeldung=neu')).toBeUndefined()
    expect(externalWaits('?anmeldung=neu')).toBe(true)
    expect(externalWaits('?anmeldung=grund')).toBe(true)
    expect(externalWaits('')).toBe(false)
  })
  it('nennt Credits nur, wenn es welche gab', () => {
    expect(confirmedText(0)).toBe('E-Mail-Adresse bestätigt')
    expect(confirmedText(10_000)).toContain('10.000 Credits')
  })
  it('fragt nur bei einer anderen Adresse nach dem Passwort', () => {
    const state = { email: 'Lena@example.org', verified: true, available: true, reward: 0, password: true, logins: [] }
    expect(needsPassword(state, ' lena@example.org')).toBe(false)
    expect(needsPassword(state, 'neu@example.org')).toBe(true)
    expect(needsPassword({ ...state, password: false }, 'neu@example.org')).toBe(false)
    expect(needsPassword({ ...state, email: undefined }, 'neu@example.org')).toBe(true)
  })
})
