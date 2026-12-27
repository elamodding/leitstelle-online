/** Vorschau der Funkrufnamen, ohne DOM. So wie `CallsignService` im Backend. */
import type { VehicleData } from './content'
import type { CallsignScheme } from './types'

export const groupOf = (type: VehicleData) => (type.capabilities as { callsign?: string }).callsign ?? type.org

function fill(pattern: string, values: Record<string, string>): string {
  return pattern.replace(/\{(\w+)(?::(\d))?\}/g, (_, name: string, width?: string) => (values[name] ?? '?').padStart(Number(width ?? 0), '0'))
}

export const example = (pattern: string, code = '44', short = 'LF 20') => fill(pattern, { ort: 'Musterstadt', wache: '3', kennung: code, typ: short, nr: '1', ov: '' })

/** So hieße das erste Fahrzeug dieses Typs an der dritten Wache von Musterstadt. */
export function preview(scheme: Pick<CallsignScheme, 'patterns' | 'codes'>, type: VehicleData): string {
  const pattern = scheme.patterns[groupOf(type) as keyof CallsignScheme['patterns']] ?? ''
  const own = scheme.codes[type.key]?.trim() ?? ''
  const code = (own || type.radioCode).split(',')[0]!.trim()
  return example(pattern, code, own && !pattern.includes('{kennung}') ? code : type.shortName)
}

/** Nur was sich vom gespeicherten Stand unterscheidet. */
export function changedCodes(before: Record<string, string>, now: Record<string, string>): string[] {
  return [...new Set([...Object.keys(before), ...Object.keys(now)])].filter((k) => (before[k] ?? '') !== (now[k] ?? ''))
}
