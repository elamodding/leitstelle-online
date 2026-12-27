import { describe, expect, it } from 'vitest'
import { chooseVoice, patience, sentences, spoken, surroundings } from '@/lib/callVoice'
import { callLines, crewLine } from '@/lib/callLines'
import type { CrewCall, EmergencyCall } from '@/lib/types'

const voice = (name: string, localService = true, lang = 'de-DE') => ({ name, lang, localService })
const katja = voice('Microsoft Katja')
const stefan = voice('Microsoft Stefan')
const online = voice('Microsoft Conrad Online (Natural)', false)

describe('Stimmen des Browsers', () => {
  it('passen zu dem, der spricht, und bleiben für ein Gespräch gleich', () => {
    const all = [voice('Samantha', true, 'en-US'), katja, stefan, online]
    expect(chooseVoice(all, 'FEMALE', 7, false)?.voice).toBe(katja)
    expect(chooseVoice(all, 'MALE', 7, false)?.voice).toBe(stefan)
    expect(chooseVoice(all, 'CREW', 7, false)?.voice).toBe(stefan)
    expect(chooseVoice(all, 'MALE', 7, false)).toEqual(chooseVoice(all, 'MALE', 7, false))
  })
  it('schicken den Text nur auf Wunsch ins Internet', () => {
    expect(chooseVoice([online], 'MALE', 1, false)).toBeUndefined()
    expect(chooseVoice([stefan, online], 'MALE', 1, true)?.voice).toBe(online)
  })
  it('werden verstellt, wenn es nur eine gibt', () => {
    const pitch = (speaker: 'FEMALE' | 'MALE' | 'CHILD') => chooseVoice([katja], speaker, 0, false)!.pitch
    expect(pitch('MALE')).toBeLessThan(pitch('FEMALE'))
    expect(pitch('CHILD')).toBeGreaterThan(pitch('FEMALE'))
    expect(chooseVoice([], 'MALE', 0, true)).toBeUndefined()
  })
  it('lesen lange Texte in Stücken, ohne etwas auszulassen', () => {
    const text = 'Hier brennt es! Das ist an der Adresse Bahnhofstr. 12, Köln. Bitte beeilen Sie sich, die Flammen schlagen schon aus dem Fenster im zweiten Stock.'
    const parts = sentences(text)
    expect(parts.length).toBeGreaterThan(1)
    expect(parts.join(' ')).toBe(text)
    expect(sentences('Hilfe')).toEqual(['Hilfe'])
    expect(patience(text)).toBeGreaterThan(20)
  })
  it('sagen Rufnummern Ziffer für Ziffer und Hausnummern normal', () => {
    expect(spoken('Ich bin Petra, meine Nummer ist 0176 0406 9012.')).toBe('Ich bin Petra, meine Nummer ist 0 1 7 6, 0 4 0 6, 9 0 1 2.')
    expect(spoken('Am Markt 12, 50667 Köln')).toBe('Am Markt 12, 50667 Köln')
  })
  it('haben Geräusche, die zu den Worten passen', () => {
    expect(surroundings('Hier brennt eine Mülltonne!')).toBe('fire')
    expect(surroundings('Auf der Autobahn liegt ein Reifen.')).toBe('traffic')
    expect(surroundings('Mir ist ganz schwindelig.')).toBeUndefined()
  })
})

describe('Zeilen am Telefon', () => {
  const call: EmergencyCall = {
    state: 'RINGING', answered: true, opening: 'Hilfe!', speaker: 'CHILD', options: [],
    answers: [{ topics: ['LOCATION'], text: 'Am Markt 3.' }, { topics: [], said: 'Bleib ruhig.', text: 'Ja.' }],
  }
  it('folgen dem Gespräch, die Leitstelle fragt zuerst', () => {
    const lines = callLines({ id: 5, call }, true)
    expect(lines.map((l) => [l.at, l.speaker, l.text])).toEqual([
      [0, 'CONTROL', 'Notruf Feuerwehr, Rettungsdienst und Polizei, bitte sprechen.'], [0, 'CHILD', 'Hilfe!'],
      [1, 'CONTROL', 'Wo ist der Notfallort?'], [1, 'CHILD', 'Am Markt 3.'], [2, 'CONTROL', 'Bleib ruhig.'], [2, 'CHILD', 'Ja.'],
    ])
    expect(lines[3]!.source).toBe('/api/v1/missions/5/call/voice/1')
    expect(callLines({ id: 5, call }, false)[3]!.source).toBeUndefined()
    expect(callLines({ id: 5, call: { ...call, answered: false } }, true)).toEqual([])
  })
  it('haben im Einzelruf je Fahrzeug eine Stimme', () => {
    const crew = { id: 9, vehicleId: 4, opening: 'Wo bleibt ihr?', talk: [{ said: 'Gleich.', reply: 'Danke.' }] } as unknown as CrewCall
    expect(crewLine(crew, 0, false)).toMatchObject({ text: 'Wo bleibt ihr?', seed: 4, speaker: 'CREW' })
    expect(crewLine(crew, 1, true)).toMatchObject({ text: 'Danke.', source: '/api/v1/crew-calls/9/voice/1' })
  })
})
