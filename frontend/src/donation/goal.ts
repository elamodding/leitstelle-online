import type { Goal } from './types'

/** Füllstand des Balkens in Prozent, nie über den Rand hinaus. */
export const share = (goal: Goal) => (goal.target > 0 ? Math.min(100, Math.floor((goal.received / goal.target) * 100)) : 0)
/** „paypal.me“ aus der ganzen Adresse, damit vor dem Klick klar ist, wohin er führt. */
export const host = (url: string) => { try { return new URL(url).hostname.replace(/^www\./, '') } catch { return url } }
