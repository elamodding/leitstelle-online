import { formatNumber } from './lib/format'
import type { EmailState, LoginProvider } from './lib/types'

export const PROVIDERS: Record<LoginProvider, string> = { DISCORD: 'Discord', GOOGLE: 'Google' }

const RESULTS: Record<string, { text: string; kind: 'success' | 'error' }> = {
  verbunden: { text: 'Verbunden. Ab jetzt kannst du dich auch damit anmelden.', kind: 'success' },
  abgebrochen: { text: 'Du hast die Anmeldung abgebrochen.', kind: 'error' },
  geschlossen: { text: 'Für dich gibt es noch kein Konto, und neue Konten sind zurzeit nicht möglich.', kind: 'error' },
  fehler: { text: 'Die Anmeldung hat nicht geklappt. Versuche es noch einmal.', kind: 'error' },
}
const kind = (search: string) => new URLSearchParams(search).get('anmeldung') ?? ''
/** Womit der Anbieter den Spieler zurückgeschickt hat, steht in der Adresse. */
export const externalResult = (search: string) => RESULTS[kind(search)]
/** Dann hält der Server noch etwas bereit: den Grund einer Ablehnung oder ein neues Konto, dem der Name fehlt. */
export const externalWaits = (search: string) => ['neu', 'grund'].includes(kind(search))

/** Meldung nach dem Bestätigen der Adresse. */
export const confirmedText = (credits: number) => 'E-Mail-Adresse bestätigt' + (credits ? `. Du bekommst ${formatNumber(credits)} Credits.` : '')

/** Vor einer anderen Adresse als bisher fragt das Spiel nach dem Passwort. */
export const needsPassword = (state: EmailState, typed: string) =>
  state.password && typed.trim().toLowerCase() !== (state.email ?? '').toLowerCase()
