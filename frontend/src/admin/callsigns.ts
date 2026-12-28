/** Vorschau der Funkrufnamen, ohne DOM. So wie `CallsignService` im Backend. */
import type { VehicleData } from './content'
import type { CallsignGroup, CallsignScheme } from './types'

export const groupOf = (type: VehicleData) => (type.capabilities as { callsign?: string }).callsign ?? type.org

function fill(pattern: string, values: Record<string, string>): string {
  return pattern.replace(/\{(\w+)(?::(\d))?\}/g, (_, name: string, width?: string) => (values[name] ?? '?').padStart(Number(width ?? 0), '0'))
}

export const example = (pattern: string, code = '44', short = 'LF 20', word = 'Kennwort') => fill(pattern, { ort: 'Musterstadt', wache: '3', kennung: code, typ: short, nr: '1', ov: '', kennwort: word, folge: '' })

/** Ohne eigene Liste nimmt die Autobahnpolizei die Kennwörter der Polizei. */
export function wordsOf(words: CallsignScheme['words'], group: CallsignGroup) {
  const own = words[group] ?? []
  return own.length || group !== 'highway-police' ? own : words.police ?? []
}

/** So hieße das erste Fahrzeug dieses Typs an der dritten Wache von Musterstadt. */
export function preview(scheme: Pick<CallsignScheme, 'patterns' | 'codes' | 'words'>, type: VehicleData): string {
  const group = groupOf(type) as CallsignGroup
  const pattern = scheme.patterns[group] ?? ''
  const own = scheme.codes[type.key]?.trim() ?? ''
  const code = (own || type.radioCode).split(',')[0]!.trim()
  return example(pattern, code, own && !pattern.includes('{kennung}') ? code : type.shortName, wordsOf(scheme.words, group)[0]?.word)
}

/** Nur was sich vom gespeicherten Stand unterscheidet. */
export function changedCodes(before: Record<string, string>, now: Record<string, string>): string[] {
  return [...new Set([...Object.keys(before), ...Object.keys(now)])].filter((k) => (before[k] ?? '') !== (now[k] ?? ''))
}
