import { ref } from 'vue'

/** Was ein Fenster zeigt: die Karte oder die Listen (Einsätze, Wachen, Funk, Chat). */
export type SecondView = 'map' | 'lists'
export type SecondMode = SecondView | 'off'

const NAMES: Record<string, SecondView> = { karte: 'map', listen: 'lists' }
/** Aufgabe dieser Seite, wenn sie das zweite Fenster ist. Steht in der Adresse, damit sie beim Neuladen bleibt. */
export const secondRole: SecondView | undefined = NAMES[typeof location === 'undefined' ? '' : new URLSearchParams(location.search).get('fenster') ?? '']
export const secondAddress = (view: SecondView) => `/?fenster=${Object.keys(NAMES).find((key) => NAMES[key] === view)}`

/** Einstellung dieses Geräts. */
const KEY = 'secondWindow'
const stored = typeof localStorage === 'undefined' ? null : localStorage.getItem(KEY)
export const secondMode = ref<SecondMode>(stored === 'map' || stored === 'lists' ? stored : 'off')
export function setSecondMode(mode: SecondMode) {
  secondMode.value = mode
  localStorage.setItem(KEY, mode)
}

/**
 * Welche Teile ein Fenster zeigt.
 * @param role Aufgabe des Fensters, im Hauptfenster leer
 * @param other was im anderen Fenster offen ist, wenn es gerade eins gibt
 */
export function partsOf(role: SecondView | undefined, other: SecondView | undefined): { map: boolean; lists: boolean } {
  if (role) return { map: role === 'map', lists: role === 'lists' }
  return { map: other !== 'map', lists: other !== 'lists' }
}

type Screen = { availLeft: number; availTop: number; availWidth: number; availHeight: number }
type Screens = { screens: Screen[]; currentScreen: Screen }

/** Der Monitor, auf dem dieses Fenster nicht liegt. Beim ersten Mal fragt der Browser um Erlaubnis, nicht jeder kann das. */
export async function otherScreen(): Promise<Screen | undefined> {
  const ask = (window as unknown as { getScreenDetails?: () => Promise<Screens> }).getScreenDetails
  if (!ask || (window.screen as unknown as { isExtended?: boolean }).isExtended === false) return undefined
  try {
    const { screens, currentScreen } = await ask.call(window)
    return screens.find((s) => s !== currentScreen)
  } catch {
    return undefined
  }
}
export const fullOn = (s: Screen) => `popup,left=${s.availLeft},top=${s.availTop},width=${s.availWidth},height=${s.availHeight}`
