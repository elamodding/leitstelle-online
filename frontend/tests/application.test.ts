import { describe, expect, it } from 'vitest'
import { missing, rememberApply, undecided } from '@/lib/application'
import type { ApplicationView } from '@/lib/types'

const view: ApplicationView = {
  open: true, intro: '', minAge: 16, keepDays: 180, own: [],
  posts: [{ key: 'support', name: 'Support', text: '', open: true }],
  questions: [
    { key: 'wer', text: 'Wer bist du?', hint: '', required: true }, { key: 'warum', text: 'Warum?', hint: '', required: true }, { key: 'mehr', text: 'Noch etwas?', hint: '', required: false },
  ],
}

describe('Bewerbung für das Team', () => {
  it('nennt der Reihe nach, was noch fehlt', () => {
    expect(missing(view, '', {}, false)).toBe('Wähle einen Posten')
    expect(missing(view, 'gibtsnicht', {}, false)).toBe('Wähle einen Posten')
    expect(missing(view, 'support', { wer: '  ' }, false)).toBe('2 Pflichtfragen sind noch offen')
    expect(missing(view, 'support', { wer: 'Lena' }, false)).toBe('Eine Pflichtfrage ist noch offen')
    expect(missing(view, 'support', { wer: 'Lena', warum: 'Spaß' }, false)).toBe('Bestätige dein Alter')
    expect(missing(view, 'support', { wer: 'Lena', warum: 'Spaß' }, true)).toBe('')
    expect(missing({ ...view, minAge: 0 }, 'support', { wer: 'Lena', warum: 'Spaß' }, false)).toBe('')
  })
  it('verlangt auch ohne Pflichtfragen eine Antwort', () => {
    const free = { ...view, minAge: 0, questions: view.questions.slice(2) }
    expect(missing(free, 'support', {}, false)).toBe('Beantworte mindestens eine Frage')
    expect(missing(free, 'support', { mehr: 'Ja' }, false)).toBe('')
  })
  it('merkt sich den Link zum Formular', () => {
    const kept: string[] = []
    const store = { setItem: (key: string, value: string) => { kept.push(`${key}=${value}`) } }
    rememberApply('?verbund=5', store)
    expect(kept).toEqual([])
    rememberApply('?bewerben', store)
    rememberApply('?bewerben=', store)
    expect(kept).toHaveLength(2)
  })
  it('kennt offene und entschiedene Bewerbungen', () => {
    expect(undecided('NEW') && undecided('REVIEW')).toBe(true)
    expect(undecided('ACCEPTED') || undecided('REJECTED')).toBe(false)
  })
})
