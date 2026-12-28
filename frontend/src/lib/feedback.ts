import type { PopupAnswer, PopupQuestion, QuestionKind } from './types'

export const FACES = [{ sign: '😡', name: 'Sehr schlecht' }, { sign: '🙁', name: 'Schlecht' }, { sign: '😐', name: 'Geht so' }, { sign: '🙂', name: 'Gut' }, { sign: '😍', name: 'Super' }]
/** Arten zu antworten, mit Beispiel für das Team. */
export const KINDS: { key: QuestionKind; name: string; hint: string }[] = [
  { key: 'STARS', name: 'Sterne', hint: '1 bis 5 Sterne' },
  { key: 'FACES', name: 'Gesichter', hint: 'von sehr schlecht bis super' },
  { key: 'SCALE', name: 'Skala', hint: 'eine Zahl von 0 bis 10' },
  { key: 'YES_NO', name: 'Ja oder Nein', hint: 'zwei Knöpfe' },
  { key: 'CHOICE', name: 'Eine Auswahl', hint: 'genau eine deiner Antworten' },
  { key: 'MULTI', name: 'Mehrere Auswahlen', hint: 'so viele deiner Antworten, wie passen' },
  { key: 'TEXT', name: 'Freitext', hint: 'Spieler schreiben selbst' },
]
export const hasOptions = (kind: QuestionKind) => kind === 'CHOICE' || kind === 'MULTI'

export const emptyAnswer = (): PopupAnswer => ({ picks: [], text: '' })
export function answered(question: PopupQuestion, answer: PopupAnswer) {
  if (question.kind === 'TEXT') return !!answer.text.trim()
  return hasOptions(question.kind) ? answer.picks.length > 0 : answer.rating !== undefined
}
