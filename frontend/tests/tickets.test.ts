import { describe, expect, it } from 'vitest'
import { fillTemplate, playerState } from '../src/lib/tickets'

describe('Tickets', () => {
  it('setzt Name, Nummer und Betreff überall in die Vorlage ein', () => {
    const ticket = { id: 12, player: 'Lena $& {nummer}', subject: 'Karte grau' }
    expect(fillTemplate('Hallo {spieler}, zu Nr. {nummer} „{betreff}“: {betreff} {anderes}', ticket)).toContain('zu Nr. 12 „Karte grau“: Karte grau {anderes}')
    expect(fillTemplate('{betreff} {betreff}', ticket)).toBe('Karte grau Karte grau')
    expect(fillTemplate('{spieler}', ticket)).toBe('Lena $& {nummer}')
  })

  it('sagt dem Spieler, dass er am Zug ist', () => {
    expect(playerState('WAITING')).toBe('Wartet auf deine Antwort')
    expect(playerState('DONE')).toBe('Erledigt')
  })
})
