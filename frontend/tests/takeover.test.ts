import { describe, expect, it } from 'vitest'
import { choicesFor, dependsOn, doubled, namedIn, fromReading, fromSite, givesRoom, isLink, marksText, missingOf, newLine, reportText, totalOf, wishOf } from '../src/lib/takeover'
import type { BuildingType, EquipmentType, StationReading, VehicleType } from '../src/lib/types'

const reading: StationReading = {
  name: 'FF Musterdorf', type: 'feuerwache', staffing: 'VOLUNTEER', address: 'Dorfstraße 4, 04741 Musterdorf',
  lines: [{ text: '11/18-01 - MZF', key: 'mzf', count: 1, sure: true }, { text: '11/44-01 - LF 16', key: 'lf-16', count: 1, sure: false }, { text: 'Sonderwagen', count: 1, sure: false } as StationReading['lines'][number]],
}

describe('Echte Wache übernehmen', () => {
  it('zählt gleiche Fahrzeuge zusammen und lässt Unbekanntes weg', () => {
    const t = fromReading('Liste', reading)
    t.lines.push({ ...newLine(), key: 'mzf', count: 2 })
    const wish = wishOf(t)
    expect(wish.items).toEqual([{ key: 'mzf', count: 3 }, { key: 'lf-16', count: 1 }])
    expect(totalOf(wish)).toBe(4)
    expect(wish).toMatchObject({ type: 'feuerwache', volunteer: true, kind: undefined })
  })
  it('gibt Dienstzeit und Reserve je Fahrzeug weiter', () => {
    const duty = { days: [{ day: 1, from: '07:00', to: '19:00' }] }
    const t = fromReading('Liste', { ...reading, lines: [
      { text: 'NEF', key: 'nef', count: 1, sure: true, duty, reserve: false }, { text: 'NEF (Reserve)', key: 'nef', count: 2, sure: true, reserve: true }, { text: 'RTW', key: 'rtw', count: 1, sure: true, reserve: false },
    ] })
    const wish = wishOf(t)
    expect(wish.items).toEqual([
      { key: 'nef', count: 3, marks: [{ days: duty.days, reserve: false }, { days: undefined, reserve: true }, { days: undefined, reserve: true }] }, { key: 'rtw', count: 1 },
    ])
    expect(marksText(wish, (key) => key.toUpperCase())).toBe('NEF: 2 als Reserve, 1 mit Dienstzeit')
  })
  it('gibt jedem Fahrzeug seinen Funkrufnamen mit', () => {
    const lines = [
      { text: 'Florian Dorf 1/83-1 - RTW', key: 'rtw', count: 1, sure: true, callsigns: ['Florian Dorf 1/83-1'] },
      { text: '2x RTW', key: 'rtw', count: 2, sure: true, callsigns: [] }, { text: 'Drehleiter', key: 'dlk-23', count: 1, sure: true, callsigns: [] },
    ]
    const t = fromReading('Liste', { ...reading, lines })
    t.lines[1]!.callsigns = ['', ' Florian Dorf 1/83-3 ']
    const wish = wishOf(t)
    expect(wish.items[0]!.marks!.map((m) => m.callsign)).toEqual(['Florian Dorf 1/83-1', undefined, 'Florian Dorf 1/83-3'])
    expect(wish.items[1]).toEqual({ key: 'dlk-23', count: 1 })
    expect(namedIn(wish)).toHaveLength(2)
    expect(doubled(wish).size).toBe(0)
    // Ein anderes Gebäude liest neu, die Änderungen bleiben.
    const again = fromReading('Liste', { ...reading, lines }, t)
    expect(again.lines[1]!.callsigns).toEqual(['', ' Florian Dorf 1/83-3 '])
    again.lines[1]!.callsigns = ['Florian Dorf 1/83-1']
    expect([...doubled(wishOf(again))]).toEqual(['Florian Dorf 1/83-1'])
  })
  it('schickt keine Tage ohne Uhrzeit mit', () => {
    const t = fromReading('Liste', reading)
    t.lines[0].duty = { days: [{ day: 1, from: '', to: '19:00' }] }
    expect(wishOf(t).items[0]).toEqual({ key: 'mzf', count: 1 })
  })
  it('gibt eine eigene Art der Wache weiter', () => {
    expect(wishOf({ ...fromReading('Liste', reading), staffing: 'werkfeuerwehr' })).toMatchObject({ volunteer: false, kind: 'werkfeuerwehr' })
    expect(wishOf({ ...fromReading('Liste', reading), staffing: 'PROFESSIONAL' }).kind).toBeUndefined()
  })
  it('behält beim Wechsel des Gebäudes den Namen und verwirft leere Anzahlen', () => {
    const before = { ...fromReading('Liste', reading), name: 'Meine Wache', keep: 5000 }
    const t = fromReading('Liste', { ...reading, type: 'rettungswache' }, before)
    expect(t).toMatchObject({ name: 'Meine Wache', keep: 5000, type: 'rettungswache' })
    t.lines[0].count = '' as unknown as number
    expect(wishOf(t).items).toEqual([{ key: 'lf-16', count: 1 }])
  })
  it('meldet unbekannte Fahrzeuge auch, wenn ein Ersatz gewählt ist', () => {
    const t = fromReading('Liste', reading)
    t.lines.push(newLine())
    expect(missingOf(t).map((l) => l.text)).toEqual(['Sonderwagen'])
    t.lines[2].key = 'mzf'
    const text = reportText(t, 'Feuerwache', missingOf(t), () => 'MZF')
    expect(text).toContain('- Sonderwagen (vorerst ersetzt durch: MZF)')
    expect(text).toContain('Wache: FF Musterdorf')
    expect(reportText(t, 'Feuerwache', Array(200).fill({ ...t.lines[2], text: 'x'.repeat(100) }), () => undefined)).toHaveLength(4000)
  })
  it('erkennt einen Link statt einer Liste', () => {
    expect(isLink(' https://example.org/wache/1 ')).toBe(true)
    expect(isLink('LF 20\nhttps://example.org')).toBe(false)
  })
  it('nennt alles, was mit einer Erweiterung wegfällt', () => {
    const type = { extensions: [{ key: 'zug' }, { key: 'raeumen', requires: ['zug'], unlocks: ['bagger'] }, { key: 'bau', requires: ['raeumen'] }] } as unknown as BuildingType
    const item = (key: string) => ({ key, count: 1, left: 1 })
    const plan = { extensions: ['zug', 'raeumen', 'bau'], items: [item('gkw'), item('bagger')] }
    expect(dependsOn('zug', plan, { extensions: [], constructions: [] }, type)).toEqual(['raeumen', 'bau', 'bagger'])
    expect(dependsOn('bau', plan, { extensions: [], constructions: [] }, type)).toEqual([])
    expect(dependsOn('gkw', plan, { extensions: ['zug'], constructions: [] }, type)).toEqual([])
  })
  it('bietet nur an, was es in diesem Gebäude gibt', () => {
    const vehicle = (key: string, building: string, active = true) => ({ key, name: key, shortName: key, active, allowedBuildings: [building], capabilities: { category: 'Löschfahrzeuge' } }) as unknown as VehicleType
    const trailer = { key: 'anh', name: 'Anh', shortName: 'Anh', active: true, kind: 'TRAILER', allowedBuildings: ['feuerwache'] } as unknown as EquipmentType
    const groups = choicesFor({ key: 'feuerwache' } as BuildingType, [vehicle('lf', 'feuerwache'), vehicle('rtw', 'rettungswache'), vehicle('alt', 'feuerwache', false)], [trailer])
    expect(groups.flatMap((g) => g.types.map((t) => t.key))).toEqual(['lf', 'anh'])
    expect(groups.at(-1)?.name).toBe('Anhänger')
  })
})

describe('Vorgeplante echte Wache', () => {
  it('kommt mit Dienstzeiten und Reserve zurück in den Vergleich', () => {
    const days = [{ day: 1, from: '07:00', to: '19:00' }] as never
    const plan = { type: 'feuerwache', volunteer: true, extensions: ['drohne'], items: [{ key: 'ktlf', count: 3, marks: [{ reserve: false }, { days, reserve: false }, { reserve: true }] }, { key: 'elw-1', count: 2 }] }
    const t = fromSite({ id: 7, typeId: 1, name: 'FF Musterdorf', lat: 1, lon: 2, wish: { keep: 500, plan } }, (k) => k.toUpperCase())!
    expect(t).toMatchObject({ name: 'FF Musterdorf', staffing: 'VOLUNTEER', keep: 500, site: { id: 7, lat: 1, lon: 2 } })
    expect(t.lines.map((l) => [l.key, l.count, !!l.duty, l.reserve])).toEqual([['ktlf', 1, false, false], ['ktlf', 1, true, false], ['ktlf', 1, false, true], ['elw-1', 2, false, false]])
    const again = wishOf(t)
    expect(again.items[0]!.count).toBe(3)
    expect(again.items[0]!.marks!.filter((m) => m.reserve)).toHaveLength(1)
    expect(again.extensions).toEqual(['drohne'])
    expect(fromSite({ id: 8, typeId: 1, name: 'Leer', lat: 1, lon: 2 }, (k) => k)).toBeUndefined()
  })
})

describe('Funkrufnamen einer vorgeplanten Wache', () => {
  it('kommen einzeln zurück', () => {
    const plan = { type: 'feuerwache', volunteer: true, extensions: [], items: [{ key: 'lf', count: 4, marks: [{ reserve: false, callsign: 'Florian Dorf 1' }, { reserve: false }, { reserve: false }, { reserve: true, callsign: 'Florian Dorf 2' }] }] }
    const t = fromSite({ id: 7, typeId: 1, name: 'FF Dorf', lat: 1, lon: 2, wish: { keep: 0, plan } }, (k) => k.toUpperCase())!
    expect(t.lines.map((l) => [l.text, l.count, l.callsigns])).toEqual([['Florian Dorf 1 - LF', 1, ['Florian Dorf 1']], ['LF', 2, undefined], ['Florian Dorf 2 - LF', 1, ['Florian Dorf 2']]])
    expect(wishOf(t).items[0]!.marks!.map((m) => m.callsign)).toEqual(['Florian Dorf 1', undefined, undefined, 'Florian Dorf 2'])
  })
})

describe('Eigene Funkrufnamen', () => {
  const plan = { type: 'feuerwache', volunteer: true, extensions: [], items: [{ key: 'lf', count: 2 }] }
  it('bleiben beim Wechsel des Gebäudes, auch wenn die Liste eine Anzahl nennt', () => {
    const t = fromSite({ id: 7, typeId: 1, name: 'FF Dorf', lat: 1, lon: 2, wish: { keep: 0, plan } }, (k) => k.toUpperCase())!
    expect(t.text).toBe('2x LF')
    t.lines[0]!.callsigns = ['Florian Dorf 1', 'Florian Dorf 2']
    const reading = { name: 'FF Dorf', type: 'feuerwache', staffing: 'VOLUNTEER', lines: [{ text: '2x LF', key: 'lf', count: 2, sure: true }] } as never
    expect(fromReading(t.text, reading, t).lines[0]!.callsigns).toEqual(['Florian Dorf 1', 'Florian Dorf 2'])
  })
  it('zählen nur bei Fahrzeugen, die Platz haben, Reserve zuletzt', () => {
    const wish = { ...plan, items: [{ key: 'lf', count: 3, marks: [{ reserve: true, callsign: 'C' }, { reserve: false }, { reserve: false, callsign: 'A' }] }] }
    expect(namedIn(wish, () => 2).map((n) => n.callsign)).toEqual(['A'])
    expect(namedIn(wish).map((n) => n.callsign)).toEqual(['A', 'C'])
  })
})

describe('Weglassen von Stellplätzen', () => {
  const type = { extensions: [{ key: 'halle', slots: 5, bays: [], storage: 0 }, { key: 'zug', slots: 0, bays: [], storage: 0 }] } as unknown as BuildingType
  const plan = (left: number) => ({ items: [{ key: 'lf', count: 1, left }] })
  it('warnt nur, wenn noch etwas einen Platz braucht', () => {
    expect(givesRoom('level', plan(1), type)).toBe(true)
    expect(givesRoom('halle', plan(1), type)).toBe(true)
    expect(givesRoom('zug', plan(1), type)).toBe(false)
    expect(givesRoom('level', plan(0), type)).toBe(false)
  })
})
