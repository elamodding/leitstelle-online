import type { DiscordOffer, Profile } from './lib/types'

/** So lange bleibt der Hinweis aufs Verknüpfen weg, wenn ihn jemand schließt. */
const PAUSE_MS = 3 * 24 * 3_600_000
const KEY = 'discordHint'

const BROUGHT = 'weeklyCode'
const LATER = 'weeklyCodeLater'

/** Der Knopf unter dem Code auf Discord führt auf `/?wochencode=…`. Gemerkt übersteht er auch eine Anmeldung über Discord oder Google. */
export function rememberCode(search: string, store: Pick<Storage, 'setItem'> = sessionStorage) {
  const code = new URLSearchParams(search).get('wochencode')?.trim()
  if (code) store.setItem(BROUGHT, code.slice(0, 40))
}
/** Muss sich der Spieler erst verknüpfen, wartet der eingetragene Code so lange. */
export const keepCode = (code: string) => { if (code.trim()) sessionStorage.setItem(LATER, code.trim()) }
/** Gibt ihn einmal heraus und nimmt ihn aus der Adresse. Einen aufgehobenen erst, wenn das Konto verknüpft ist. */
export function takeBrought(offer?: DiscordOffer): string {
  const key = !sessionStorage.getItem(BROUGHT) && codeOpen(offer) && !needsLink(offer) ? LATER : BROUGHT
  const code = sessionStorage.getItem(key) ?? ''
  sessionStorage.removeItem(key)
  if (code && location.search.includes('wochencode=')) history.replaceState(history.state, '', location.pathname)
  return code
}

/** In Einführung, Übung, Sitzung und in der Ansicht eines anderen Spielers bleibt Discord außen vor. */
export const offerFor = (me: Profile | null | undefined, offer: DiscordOffer | undefined, viewed: boolean) =>
  viewed || !me || me.settings.tutorial || me.practice || me.session ? undefined : offer

/** Den Code nimmt das Spiel nur von verknüpften Konten an, und dieses ist es noch nicht. */
export const needsLink = (offer?: DiscordOffer) => !!offer?.code?.locked
/** Ein Code wartet. Lässt sich gerade kein Konto verknüpfen, wirbt das Spiel nicht mit einem gesperrten. */
export const codeOpen = (offer?: DiscordOffer) => !!offer?.code && !offer.code.redeemed && (offer.open || !offer.code.locked)
/** Credits, die Discord dem Spieler gerade noch bringt. */
export const discordCredits = (offer?: DiscordOffer) => (offer?.open ? offer.reward : 0) + (codeOpen(offer) ? offer!.code!.credits : 0)

/** Was der Spieler zuletzt weggeklickt hat: wann die Einladung und welchen Code. */
export interface Seen { at?: number; code?: number }
export function readSeen(): Seen {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? '{}') as Seen
  } catch {
    return {}
  }
}
export const writeSeen = (seen: Seen) => localStorage.setItem(KEY, JSON.stringify(seen))

/** Welcher Hinweis oben steht: die Einladung für alle ohne Verknüpfung, sonst ein Code, der noch nicht eingelöst ist. */
export function hintFor(offer: DiscordOffer | undefined, seen: Seen, now: number): 'JOIN' | 'CODE' | undefined {
  if (codeOpen(offer) && seen.code !== offer!.code!.id) return offer!.open ? 'JOIN' : 'CODE'
  return offer?.open && now - (seen.at ?? 0) > PAUSE_MS ? 'JOIN' : undefined
}
