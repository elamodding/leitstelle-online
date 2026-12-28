import type { Goal } from './types'

/** Füllstand des Balkens in Prozent, nie über den Rand hinaus. */
export const share = (goal: Goal) => (goal.target > 0 ? Math.min(100, Math.floor((goal.received / goal.target) * 100)) : 0)
/** „paypal.me“ aus der ganzen Adresse, damit vor dem Klick klar ist, wohin er führt. */
export const host = (url: string) => { try { return new URL(url).hostname.replace(/^www\./, '') } catch { return url } }
/** „12,50“ oder „1.000“ in Cent. `undefined`, wenn das kein Betrag ist. */
export function cents(text: string): number | undefined {
  const clean = text.replace(/[\s€]/g, '').replace(/\.(?=\d{3}(\D|$))/g, '').replace(',', '.')
  return /^\d{1,7}(\.\d{1,2})?$/.test(clean) ? Math.round(Number(clean) * 100) : undefined
}
/** 1250 wird zu „12,50 €“, 500 zu „5 €“. */
export const euro = (value: number) => `${(value / 100).toLocaleString('de-DE', { minimumFractionDigits: value % 100 ? 2 : 0 })} €`
