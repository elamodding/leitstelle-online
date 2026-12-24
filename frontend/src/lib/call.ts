import type { CallQuestion, Mission, Protocol, ProtocolField } from './types'

interface Question {
  key: CallQuestion
  label: string
  /** In dieses Feld des Protokolls gehört die Antwort. */
  field: ProtocolField
}

/** Fragen in der Reihenfolge, in der eine Leitstelle sie stellt. */
export const QUESTIONS: Question[] = [
  { key: 'LOCATION', label: 'Wo ist der Notfallort?', field: 'ADDRESS' },
  { key: 'WHAT', label: 'Was ist passiert?', field: 'WHAT' },
  { key: 'COUNT', label: 'Wie viele sind betroffen?', field: 'COUNT' },
  { key: 'INJURIES', label: 'Welche Verletzungen gibt es?', field: 'CONDITION' },
  { key: 'CALLER', label: 'Wer ruft an?', field: 'NOTES' },
  { key: 'CALLBACK', label: 'Name und Rückrufnummer?', field: 'CALLBACK' },
]
/** Fragen zum Patienten, bei mehreren geht es um den am schwersten Betroffenen. */
export const PATIENT_QUESTIONS: Question[] = [
  { key: 'AGE', label: 'Wie alt ist die Person?', field: 'AGE' },
  { key: 'CONSCIOUSNESS', label: 'Ist sie bei Bewusstsein?', field: 'CONDITION' },
  { key: 'BREATHING', label: 'Atmet sie normal?', field: 'CONDITION' },
  { key: 'HISTORY', label: 'Gibt es Vorerkrankungen?', field: 'HISTORY' },
  { key: 'MEDICATION', label: 'Nimmt sie Medikamente?', field: 'MEDICATION' },
]
const ALL = [...QUESTIONS, ...PATIENT_QUESTIONS]
export const questionLabel = (key: CallQuestion) => ALL.find((q) => q.key === key)!.label
export const fieldOf = (key: CallQuestion) => ALL.find((q) => q.key === key)!.field

export const PROTOCOL_FIELDS: { key: ProtocolField; label: string }[] = [
  { key: 'ADDRESS', label: 'Einsatzadresse' },
  { key: 'WHAT', label: 'Meldebild' },
  { key: 'COUNT', label: 'Anzahl Betroffene' },
  { key: 'AGE', label: 'Alter des Patienten' },
  { key: 'CONDITION', label: 'Zustand und Verletzungen' },
  { key: 'HISTORY', label: 'Vorerkrankungen' },
  { key: 'MEDICATION', label: 'Medikamente' },
  { key: 'CALLBACK', label: 'Anrufer und Rückruf' },
  { key: 'NOTES', label: 'Bemerkungen' },
]
export const FIELD_LENGTH = 300

/** In diese Felder gehört eine Antwort. Ohne erkennbares Thema ist es eine Bemerkung. */
export const fieldsOf = (topics: CallQuestion[]): ProtocolField[] => (topics.length ? [...new Set(topics.map(fieldOf))] : ['NOTES'])

/** Ergänzt ein Feld um eine Antwort. Steht sie schon darin, bleibt es unverändert. */
export function noteDown(protocol: Protocol, field: ProtocolField, text: string): Protocol {
  const before = protocol[field]?.trim() ?? ''
  if (before.includes(text)) return protocol
  return { ...protocol, [field]: [before, text].filter(Boolean).join(' ').slice(0, FIELD_LENGTH) }
}

/** Der Notruf ist noch nicht eingestuft, vorher lässt sich niemand alarmieren. */
export const isRinging = (mission: Mission | undefined) => mission?.call?.state === 'RINGING'
/** Noch niemand hat abgehoben. */
export const isUnanswered = (mission: Mission | undefined) => isRinging(mission) && !mission?.call?.answered
