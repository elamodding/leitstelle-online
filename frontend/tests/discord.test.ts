import { describe, expect, it } from 'vitest'
import { joinRole, LINES, PINGS, ROLE_GROUPS, splitRole, tiktokName } from '@/admin/discord'
import { gigabytes, memoryAdvice, memoryRows, size } from '@/admin/server'
import type { ServerFacts } from '@/admin/types'
import { discordResult, linkedText } from '@/discordLink'
import defaults from '../../backend/app/src/main/resources/discord-defaults.json'

describe('Discord-Verwaltung', () => {
  it('trennt Name und Farbe einer Rolle und setzt sie wieder zusammen', () => {
    expect(splitRole('🚒 Feuerwehr #E53935')).toEqual({ name: '🚒 Feuerwehr', color: '#e53935' })
    expect(splitRole('Platz #1')).toEqual({ name: 'Platz #1', color: '#000000' })
    expect(joinRole({ name: '⭐ Leitung', color: '#abcdef' })).toBe('⭐ Leitung #ABCDEF')
    // Auch beim Tippen: Leerzeichen am Ende und ein leeres Feld.
    for (const name of ['Team ', '', 'Team Nord']) expect(splitRole(joinRole({ name, color: '#e3141b' }))).toEqual({ name, color: '#e3141b' })
  })
  it('macht aus Text eine Liste ohne Leerzeilen', () => {
    expect(LINES.list(' eins \n\nzwei\n')).toEqual(['eins', 'zwei'])
    expect(LINES.text(['eins', 'zwei'])).toBe('eins\nzwei')
  })
  it('kennt jede Rolle für Benachrichtigungen', () => {
    expect(PINGS).toEqual(Object.keys(defaults.roleNames).filter((k) => k.startsWith('ping:')))
  })
  it('liest den Namen eines TikTok-Accounts', () => {
    for (const typed of ['leitstelle.live', ' @leitstelle.live ', 'https://www.tiktok.com/@leitstelle.live?lang=de', 'tiktok.com/@leitstelle.live/video/7'])
      expect(tiktokName(typed)).toBe('leitstelle.live')
    expect(tiktokName('')).toBe('')
  })
  it('bietet genau die festen Rollen des Servers an', () => {
    expect(ROLE_GROUPS.flatMap((g) => g.roles.map((r) => r.key)).sort()).toEqual(Object.keys(defaults.roleNames).sort())
  })
})

describe('Verknüpfen über Discord', () => {
  it('liest das Ergebnis aus der Adresse', () => {
    expect(discordResult('?discord=verknuepft')?.kind).toBe('success')
    expect(discordResult('?discord=fehler')?.text).toContain('Code')
    expect(discordResult('?discord=<b>')).toBeUndefined()
    expect(discordResult('')).toBeUndefined()
  })
  it('nennt die Belohnung nur, wenn es sie gerade gab', () => {
    const state = (reward: number, name?: string) => ({ available: true, required: false, login: true, invite: '', reward, alliance: '', name, awayDays: 5, away: true })
    expect(linkedText(state(0, 'lena'), state(15_000))).toBe('Mit Discord verknüpft: lena. Du bekommst 15.000 Credits.')
    expect(linkedText(state(0, 'lena'), state(0))).toBe('Mit Discord verknüpft: lena')
    expect(linkedText(state(15_000, 'lena'), state(15_000))).toBe('Mit Discord verknüpft: lena')
  })
})

describe('Auslastung', () => {
  it('nennt den Speicher je Dienst, den größten zuerst', () => {
    const facts = { memory: { nginx: 1, 'leitstelle-live': 5 } } as unknown as ServerFacts
    expect(memoryRows(facts).map((r) => r.label)).toEqual(['Spiel', 'Webserver'])
    expect(memoryRows({} as ServerFacts)).toEqual([])
    expect(gigabytes(1.55 * 2 ** 30)).toBe('1,6')
    expect(size(5 * 2 ** 20)).toBe('5 MB')
    expect(size(2 ** 31)).toBe('2 GB')
  })
  it('empfiehlt eine Aufteilung, die auf den Server passt', () => {
    for (const ram of [4, 8, 16, 64]) {
      const { app, routing } = memoryAdvice(ram)
      expect(app + routing).toBeLessThan(ram)
    }
  })
})
