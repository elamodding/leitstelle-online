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
