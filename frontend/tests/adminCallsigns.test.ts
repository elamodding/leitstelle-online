import { describe, expect, it } from 'vitest'
import { example, preview, wordsOf } from '../src/admin/callsigns'
import type { VehicleData } from '../src/admin/content'
import type { CallsignScheme } from '../src/admin/types'

const at = (word: string) => ({ place: 'Hannover', word, lat: 52.4, lon: 9.7 })
const type = (key: string, org: string, radioCode: string, callsign?: string) => ({ key, org, radioCode, name: key, shortName: key, capabilities: callsign ? { callsign } : {} }) as unknown as VehicleData
const scheme = {
  patterns: { police: '{kennwort} {wache}/{kennung}-{nr}', 'highway-police': '{kennwort} {wache}/{kennung}-{nr}', air: '{kennwort}{folge}' },
  codes: {},
  words: { police: [at('Hanno')], air: [at('Christoph 4')] },
} as unknown as CallsignScheme

describe('Kennwörter in der Vorschau', () => {
  it('nimmt das Kennwort der eigenen Liste', () => {
    expect(preview(scheme, type('fustw', 'police', '30'))).toBe('Hanno 3/30-1')
    expect(preview(scheme, type('rth', 'ems', '89', 'air'))).toBe('Christoph 4')
  })
  it('gibt der Autobahnpolizei ohne eigene Liste die der Polizei, sonst niemandem', () => {
    expect(wordsOf(scheme.words, 'highway-police')[0]?.word).toBe('Hanno')
    expect(wordsOf({ ...scheme.words, 'highway-police': [at('Welfe')] }, 'highway-police')[0]?.word).toBe('Welfe')
    expect(wordsOf(scheme.words, 'customs')).toEqual([])
  })
  it('zeigt ohne Eintrag, wo das Kennwort steht', () => expect(example('{kennwort} {nr:2}')).toBe('Kennwort 01'))
})
