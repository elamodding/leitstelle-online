import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { compact, draw, hasIcon, shorten, split } from '../src/face.ts'
import { DIALS, dialOf, faceOf, KEYS, pressable } from '../src/keys.ts'
import { originOf } from '../src/link.ts'
import { FLEET, ORGS, WINDOWS, type GameState, type Link } from '../src/model.ts'

const root = new URL('../', import.meta.url)
const read = (path: string) => readFileSync(new URL(path, root), 'utf8')
const manifest = JSON.parse(read('de.leitstelle-live.spiel.sdPlugin/manifest.json')) as { Actions: { UUID: string; Controllers: string[] }[] }

const state: GameState = {
  player: 'Lena', credits: 1_234_567, browser: true, calls: 0, crewCall: false, requests: 0, mail: 0,
  view: { selected: 0, missing: 0, open: 3, lacking: 1, muted: false, volume: 100 },
  fms: { fire: { 1: 2, 2: 3, 4: 1 }, ems: { 2: 4 } }, vehicles: [{ id: 7, callsign: 'Florian 1/44-1', type: 'LF 20', org: 'fire', status: 5 }],
}
const ready = (change: Partial<GameState> = {}): Link => ({ kind: 'ready', state: { ...state, ...change } })

test('jede Taste steht auch in der Beschreibung für die App', () => {
  const names = manifest.Actions.map((a) => a.UUID.split('.').at(-1)).sort()
  assert.deepEqual(names, [...Object.keys(KEYS), ...Object.keys(DIALS)].map((n) => n.toLowerCase()).sort())
  for (const { UUID, Controllers } of manifest.Actions) assert.deepEqual(Controllers, [UUID.endsWith('dial') ? 'Encoder' : 'Keypad'])
})
test('Fenster, Organisationen und Gruppen stimmen mit Spiel und Einstellungsseite überein', () => {
  const game = read('../frontend/src/deck.ts')
  const block = game.slice(game.indexOf('const WINDOWS'), game.indexOf('function openWindow'))
  assert.deepEqual([...block.matchAll(/^ {4}(\w+): \{ dialog/gm)].map((m) => m[1]), Object.keys(WINDOWS))
  const page = read('de.leitstelle-live.spiel.sdPlugin/ui/taste.js')
  const keys = (name: string) => [...page.slice(page.indexOf(name)).split('\n')[0]!.matchAll(/[{,] '?([\w-]*)'?: '/g)].map((m) => m[1]).filter(Boolean)
  assert.deepEqual(keys('const WINDOWS'), Object.keys(WINDOWS))
  assert.deepEqual(keys('const ORGS'), Object.keys(ORGS))
  assert.deepEqual(keys("label: 'Zählen'").filter((k) => k !== 'choices'), Object.keys(FLEET))
  for (const action of [...game.matchAll(/case '([\w.]+)'/g)].map((m) => m[1]!)) assert.match(action, /^[a-zA-Z.]{1,40}$/)
})
test('jedes Symbol gibt es', () => {
  for (const { icon } of [...Object.values(KEYS), ...Object.values(DIALS), ...Object.values(WINDOWS)]) assert.ok(hasIcon(icon), icon)
})
test('jede Taste lässt sich in jedem Zustand zeichnen', () => {
  const links: Link[] = [{ kind: 'new' }, { kind: 'ended' }, { kind: 'waiting' }, { kind: 'offline', text: 'Wartung' }, ready(), ready({ view: null, browser: false }), ready({ calls: 2, crewCall: true, requests: 1, mail: 3 })]
  for (const link of links) {
    for (const name of Object.keys(KEYS)) for (const lit of [true, false]) assert.match(draw(faceOf(name, link, {}), lit), /^<svg .*<\/svg>$/)
    for (const name of Object.keys(DIALS)) assert.ok(dialOf(name, link).value)
  }
})
test('Notruf blinkt, solange er wartet', () => {
  assert.equal(faceOf('call', ready(), {}).blink, undefined)
  const face = faceOf('call', ready({ calls: 2 }), {})
  assert.equal(face.big, '2')
  assert.notEqual(draw(face, true), draw(face, false))
})
test('zählt Fahrzeuge nach Status und Organisation', () => {
  assert.equal(faceOf('fleet', ready(), {}).big, '9')
  assert.equal(faceOf('fleet', ready(), { org: 'fire', status: 'free' }).big, '5')
  assert.equal(faceOf('fleet', ready(), { org: 'police', status: 'scene' }).big, '0')
})
test('zeigt Status, Rufnamen und fehlende Fahrzeuge', () => {
  assert.deepEqual(faceOf('vehicle', ready(), { vehicle: '7' }), { label: 'LF 20', big: '5', line: 'Florian 1/44-1', color: '#e3121b', alarm: true })
  assert.equal(faceOf('vehicle', ready(), { vehicle: '8', vehicleName: 'Weg' }).line, 'nicht gefunden')
})
test('drückt nur, was gerade geht', () => {
  const inside = ready({ view: { ...state.view!, mission: 4 } })
  assert.equal(pressable(KEYS.alarm!.press({}), ready()), false)
  assert.equal(pressable(KEYS.alarm!.press({}), inside), true)
  assert.equal(pressable(KEYS.alarm!.press({}), ready(), true), true)
  assert.equal(pressable(KEYS.preset!.press({}), inside), false)
  assert.equal(pressable(KEYS.missions!.press({}), ready()), true)
  assert.equal(pressable(KEYS.missions!.press({}), ready({ browser: false })), false)
  assert.equal(pressable(KEYS.missions!.press({}), { kind: 'new' }), false)
  assert.deepEqual(KEYS.alarm!.press({ mode: 'next' }), { action: 'mission.alarmNext' })
  assert.deepEqual(DIALS.volumeDial!.rotate(-3), { action: 'sound.step', value: '-15' })
})
test('Text passt auf die Taste und bleibt Text', () => {
  assert.equal(compact(99_999), '99.999')
  assert.equal(compact(1_239_999), '1,23 Mio.')
  assert.equal(compact(-250_500), '-250 Tsd.')
  assert.deepEqual(split('Zimmerbrand mit Person'), ['Zimmerbrand', 'mit Person'])
  assert.equal(shorten('Donaudampfschifffahrt', 30, 130), 'Donaud…')
  assert.ok(!draw({ label: '<script>&"', text: '<b>' }).includes('<script>'))
})
test('der Schlüssel geht nur verschlüsselt hinaus', () => {
  assert.equal(originOf(''), 'https://leitstelle-live.de')
  assert.equal(originOf('leitstelle-live.de/spiel'), 'https://leitstelle-live.de')
  assert.equal(originOf('http://leitstelle-live.de'), 'https://leitstelle-live.de')
  assert.equal(originOf('http://localhost:8080'), 'http://localhost:8080')
  assert.equal(originOf('javascript:alert(1)'), undefined)
  assert.equal(originOf('ftp://example.org'), undefined)
})
