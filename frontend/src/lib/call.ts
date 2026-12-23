import type { CallQuestion, Mission } from './types'

/** Fragen in der Reihenfolge, in der eine Leitstelle sie stellt. */
export const QUESTIONS: { key: CallQuestion; label: string }[] = [
  { key: 'LOCATION', label: 'Wo ist der Notfallort?' },
  { key: 'WHAT', label: 'Was ist passiert?' },
  { key: 'COUNT', label: 'Wie viele sind betroffen?' },
  { key: 'INJURIES', label: 'Welche Verletzungen gibt es?' },
  { key: 'CALLER', label: 'Wer ruft an?' },
]
export const questionLabel = (key: CallQuestion) => QUESTIONS.find((q) => q.key === key)!.label

/** Der Notruf ist noch nicht eingestuft, vorher lässt sich niemand alarmieren. */
export const isRinging = (mission: Mission | undefined) => mission?.call?.state === 'RINGING'
