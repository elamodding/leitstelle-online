import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { AUDIBLE_SECONDS, loudness } from '@/lib/radioSound'
import { clipsFor, speakerOf, type Voice, type Voices } from '@/lib/voice'
import recorded from '@/lib/voices.json'

const voices = recorded as unknown as Voices
const reports = JSON.parse(readFileSync('../seed/situation-reports.json', 'utf8')) as {
  openings: string[]; onePerson: string[]; severalPersons: string[]; missing: string[]; enough: string[]
  topics: { orgs: string[]; words: string[]; first: string[]; progress: string[] }[]
}
/** Zu diesen Themen gibt es noch keine Aufnahmen, solche Meldungen stehen nur im Text. */
const silent = (i: number) => !voices.topics[i]!.clips.first.length
const settings = JSON.parse(readFileSync('../seed/settings.json', 'utf8')) as Record<string, string[]>
const clip = (template: string, voice: Voice) => voices.clips[template]![voice]!

describe('Gesprochene Funksprüche', () => {
  it('haben jede Aufnahme an Bord und keine zu viel', () => {
    const used = Object.values(voices.clips).flatMap((c) => Object.values(c))
    expect(used.filter((c) => !existsSync(`public/funk/${c}.mp3`))).toEqual([])
    expect(readdirSync('public/funk').filter((f) => f.endsWith('.mp3'))).toHaveLength(used.length)
  })
  it('decken alle voreingestellten Lagemeldungen in der richtigen Stimme ab', () => {
    const shared = [...reports.openings, ...reports.onePerson, ...reports.severalPersons, ...reports.missing, ...reports.enough]
    for (const text of shared) expect(Object.keys(voices.clips[text] ?? {}), text).toEqual(['a', 'b', 'd', 'e'])
    reports.topics.forEach((topic, i) => {
      expect(voices.topics[i]).toMatchObject({ orgs: topic.orgs, words: topic.words })
      if (silent(i)) return
      for (const text of [...topic.first, ...topic.progress]) expect(clipsFor(voices, text, voices.topics[i]!.voice), text).toEqual([clip(text, voices.topics[i]!.voice)])
    })
  })
  it('decken alle voreingestellten Sätze aus Einzelruf und Leitstellenfunk ab', () => {
    const keys = Object.keys(settings).filter((k) => k.startsWith('texts.crew.') || k.startsWith('texts.talk.'))
    expect(keys).toHaveLength(10)
    for (const key of keys) {
      const voice = /answer|repeat/.test(key) ? 'c' : 'a'
      for (const text of settings[key]!) expect(clipsFor(voices, text.replace('{rufname}', 'Florian Köln 1-44-1').replace('{ort}', 'Am Markt 3').replace('{kräfte}', '1 RTW'), voice), text).toHaveLength(1)
    }
  })
  it('haben zu jedem Thema Geräusche der Einsatzstelle', () => {
    const scenes = voices.topics.flatMap((t) => [...t.scene.first, ...t.scene.progress])
    const files = readdirSync('public/funk/umgebung').map((f) => f.replace('.mp3', ''))
    expect(files.sort()).toEqual([...new Set([...scenes, 'rotor'])].sort())
    const fire = { org: 'fire', keyword: 'Küchenbrand' }
    expect(speakerOf(voices, '', fire).scene).toContain('fire')
    expect(speakerOf(voices, '').scene).toEqual(['engine'])
  })
  it('kennen Stimme und Geräusche einer Lagemeldung auch nach dem Einsatz', () => {
    reports.topics.forEach((topic, i) => {
      if (silent(i)) return
      const { voice, scene } = voices.topics[i]!
      for (const text of topic.first) expect(speakerOf(voices, `Hier die Einsatzstelle Am Markt 3. ${text}`)).toEqual({ voice, scene: scene.first })
      for (const text of topic.progress) expect(speakerOf(voices, text, { org: 'ems', keyword: 'Sturz' })).toEqual({ voice, scene: scene.progress })
    })
  })
  it('sprechen auch die Frage nach einem Transportziel', () => {
    for (const kind of ['Patiententransport', 'Gefangenentransport, 2 Personen']) {
      for (const voice of ['a', 'b', 'd', 'e'] as const) expect(clipsFor(voices, `Sprechwunsch: Ziel für ${kind}`, voice)).toHaveLength(1)
    }
    expect(clipsFor(voices, 'Hier Leitstelle, kommen.', 'c')).toHaveLength(1)
  })
  it('lassen ein Fahrzeug lauter werden, je näher es kommt', () => {
    expect([AUDIBLE_SECONDS, 20, 10, 0, -1].map(loudness).map((v) => Math.round(v * 100))).toEqual([0, 11, 44, 100, 0])
  })
  it('spielen die Sätze einer Lagemeldung in der Reihenfolge des Textes', () => {
    const topic = reports.topics[0]!
    const text = `Lagemeldung aus Hauptstr. 12, Köln: ${topic.first[0]} 3 Personen sind an der Einsatzstelle zu versorgen. Wir brauchen noch: 2 LF, 1 RTW.`
    expect(clipsFor(voices, text, 'b')).toEqual([
      clip('Lagemeldung aus {ort}:', 'b'), clip(topic.first[0]!, 'a'),
      clip('{anzahl} Personen sind an der Einsatzstelle zu versorgen.', 'b'), clip('Wir brauchen noch: {kräfte}.', 'b'),
    ])
  })
  it('lassen die Leitstelle nicht mit der Stimme der Besatzung reden', () => {
    const lage = `${reports.topics[0]!.first[0]} ${reports.enough[0]}`
    expect(clipsFor(voices, `So verstanden, Sie mit Lagemeldung: „${lage}“ Kommen.`, 'c')).toHaveLength(1)
    expect(clipsFor(voices, `Wir mit Lagemeldung: ${lage} Kommen.`, 'a')).toHaveLength(3)
  })
  it('schweigen bei fremden Texten und behalten je Einsatz eine Stimme', () => {
    expect(clipsFor(voices, 'Hier ist alles anders als sonst.', 'a')).toEqual([])
    expect(speakerOf(voices, '', { org: 'fire', keyword: 'Müllcontainer brennt' }).voice).toBe('a')
    expect(speakerOf(voices, '', { org: 'fire', keyword: 'Rauchmelder in Wohnung' }).voice).toBe('d')
    expect(speakerOf(voices, '').voice).toBe('a')
  })
})
