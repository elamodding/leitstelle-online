import { formatDateTime, formatNumber } from './lib/format'
import type { NewsletterState } from './lib/types'

/** Was man über die Credits wissen muss, bevor man den Newsletter aktiviert. */
export const offerText = (state: NewsletterState) =>
  `Einmalig ${formatNumber(state.reward)} Credits, wenn du ihn aktivierst.` +
  (state.keepHours ? ` Schaltest du ihn in den ersten ${formatNumber(state.keepHours)} Stunden wieder ab, werden sie abgezogen, auch wenn dein Konto dadurch ins Minus rutscht.` : '')

/** Warnung vor dem Abbestellen, leer wenn es nichts kostet. */
export const lossText = (state: NewsletterState) =>
  state.loss ? `Bis ${formatDateTime(state.lossUntil!)} Uhr kostet das Abbestellen die ${formatNumber(state.loss)} Credits wieder, auch wenn dein Konto dadurch ins Minus rutscht. Ein zweites Mal gibt es sie nicht.` : ''

/** Meldung nach dem Umschalten. */
export function savedText(active: boolean, credits: number): string {
  if (active) return 'Newsletter aktiviert' + (credits ? `. Du bekommst ${formatNumber(credits)} Credits.` : '')
  return 'Newsletter abbestellt' + (credits ? `. ${formatNumber(-credits)} Credits wurden abgezogen.` : '')
}
