import { describe, expect, it } from 'vitest'
import { boardQuality, flows, openWay, sectionState, turnPipe, wetPipes, ZONES } from '@/lib/board'

describe('Lagetafel', () => {
  it('dreht Schlauchstücke im Uhrzeigersinn', () => {
    expect(turnPipe(1, 1)).toBe(2)
    expect(turnPipe(8, 1)).toBe(1)
    expect(turnPipe(3, 2)).toBe(12)
    expect(turnPipe(7, 4)).toBe(7)
  })

  it('verfolgt das Wasser nur durch verbundene Stücke', () => {
    // Zwei Zeilen zu zwei Stücken: links oben nach rechts, dort nach unten, dann hinaus.
    const cells = [10, 12, 5, 3]
    expect([...wetPipes(cells, 2)].sort()).toEqual([0, 1, 3])
    expect(flows(cells, 2)).toBe(true)
    expect(flows([10, 12, 5, 9], 2)).toBe(false)
    expect(flows([5, 12, 5, 3], 2)).toBe(false)
  })

  it('zeigt den offenen Weg zur Gefahrenstelle', () => {
    // 5 × 5, Gefahr in der Mitte, daneben gesperrtes Gebiet, sonst Häuser und eine Straße nach oben.
    const cells = [1, 1, 0, 1, 1, 1, 1, 3, 1, 1, 1, 1, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1]
    expect(openWay(cells, new Set(), 5)).toEqual([2, 7, 12])
    expect(openWay(cells, new Set([2]), 5)).toEqual([])
  })

  it('kennt für jede Einsatzstelle fünf Abschnitte', () => {
    expect(Object.values(ZONES).every((z) => z.length === 5)).toBe(true)
    expect(sectionState({ label: '', needed: 0, vehicles: [] })).toBe('calm')
    expect(sectionState({ label: '', needed: 2, vehicles: [1] })).toBe('short')
    expect(sectionState({ label: '', needed: 1, vehicles: [1, 2] })).toBe('full')
  })

  it('rechnet die Besetzung zwischen zwei Meldungen weiter', () => {
    const start = Date.parse('2026-12-28T10:00:00Z')
    const board = { coveredMs: 0, rate: 1, since: new Date(start + 240_000).toISOString(), startedAt: new Date(start).toISOString() }
    expect(boardQuality(board, start + 240_000)).toBe(0)
    // Vier Minuten verpasst, zwei davon zählen nicht: 4 von 6 Minuten.
    expect(boardQuality(board, start + 480_000)).toBeCloseTo(4 / 6)
    expect(boardQuality(board, start + 36_000_000)).toBeLessThan(1)
  })
})
