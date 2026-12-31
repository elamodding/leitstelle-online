import { describe, expect, it } from 'vitest'
import { evaluate, isFresh, lagData, type LongFrame } from '../src/lib/lagTest'

const steady = (ms: number, n: number) => Array.from({ length: n }, () => ms)
const frame = (blockingDuration: number, name = 'draw'): LongFrame => ({ duration: blockingDuration + 50, blockingDuration, scripts: [{ duration: blockingDuration, invoker: 'TimerHandler:setInterval', sourceFunctionName: name, sourceURL: 'https://spiel.example/assets/index-a1.js?token=geheim' }] })

describe('Ruckeln messen', () => {
  it('findet nichts, wenn alles flüssig läuft', () => {
    const report = evaluate({ gaps: [...steady(16.7, 1190), 60], frames: [], pings: [40, 50, 45] })
    expect(report).toMatchObject({ fps: 60, screen: 60, jerks: 1, blocked: 0, ping: 45, slowestPing: 50, causes: [] })
  })
  it('erkennt, dass das Spiel selbst rechnet, und nennt die Stelle ohne Adresse', () => {
    const report = evaluate({ gaps: [...steady(16.7, 900), ...steady(150, 30)], frames: Array.from({ length: 30 }, () => frame(90)), pings: [40] })
    expect(report.causes).toEqual(['game'])
    expect(report.scripts).toEqual(['draw (index-a1.js) 2700 ms'])
  })
  it('hält späte Bilder ohne Rechenzeit für ein Problem des Browsers', () => {
    const gaps = Array.from({ length: 1500 }, (_, i) => (i % 2 ? 6.9 : 18.7))
    expect(evaluate({ gaps, frames: [], pings: [40] })).toMatchObject({ fps: 78, screen: 145, causes: ['browser'] })
    expect(evaluate({ gaps, pings: [40] }).causes).toEqual(['unknown'])
  })
  it('trennt eine langsame Verbindung davon', () => {
    expect(evaluate({ gaps: steady(16.7, 1190), frames: [], pings: [500, 700, 600] }).causes).toEqual(['network'])
    expect(evaluate({ gaps: steady(16.7, 1190), frames: [], pings: [50, 2500, 60] }).causes).toEqual(['network'])
  })
  it('nennt ein gleichmäßig langsames Gerät nicht flüssig, feste 30 Bilder schon', () => {
    expect(evaluate({ gaps: steady(40, 500), frames: [], pings: [40] }).causes).toEqual(['browser'])
    expect(evaluate({ gaps: steady(33.3, 600), frames: [], pings: [40] }).causes).toEqual([])
    expect(evaluate({ gaps: Array.from({ length: 2900 }, (_, i) => (i % 2 ? 4.2 : 9.6)), frames: [], pings: [40] }).causes).toEqual([])
  })
  it('lastet wenige lange Hänger dem Spiel an, wenn es dabei gerechnet hat', () => {
    expect(evaluate({ gaps: [...steady(16.7, 1130), ...steady(145, 8)], frames: Array.from({ length: 8 }, () => frame(95)), pings: [40, 2500, 45] }).causes).toEqual(['game'])
    expect(evaluate({ gaps: [...steady(16.7, 1140), 900], frames: [frame(850)], pings: [40] }).causes).toEqual(['game'])
  })
  it('zählt gescheiterte Anfragen als Problem der Verbindung', () => {
    expect(evaluate({ gaps: steady(16.7, 1190), frames: [], pings: [], lost: 7 }).causes).toEqual(['network'])
  })
  it('gilt eine Stunde lang', () => {
    expect([isFresh({}), isFresh({ at: 1 }, 3_500_000), isFresh({ at: 1 }, 3_700_000)]).toEqual([false, true, false])
  })
  it('passt in ein Ticket', () => {
    const data = lagData(evaluate({ gaps: steady(200, 100), frames: [frame(100, 'a'.repeat(200)), frame(90, 'b'.repeat(200)), frame(80, 'c'.repeat(200))], click: 300, pings: [900] }))
    for (const [key, value] of Object.entries(data)) expect(key.length <= 40 && value.length <= 200).toBe(true)
    expect(Object.keys(data)).toHaveLength(6)
  })
})
