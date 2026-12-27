import type { Scene } from './radioSound'
import type { Speaker } from './types'

/** Was von den Stimmen des Browsers gebraucht wird. */
export interface BrowserVoice { name: string; lang: string; localService: boolean }

const WOMEN = /female|frau|anna|petra|helena|katja|hedda|amala|seraphina|louisa|gisela|klarissa|maja|tanja|elke|ingrid|leni|jana|vicki|marlene|sandy|shelley|flo\b|grandma|google deutsch/i
const MEN = /\bmale|markus|stefan|conrad|killian|florian|yannick|martin|viktor|ralf|bernd|christoph|kasper|klaus|jonas|hans|eddy|reed|rocko|grandpa/i
/** Diese Stimmen klingen deutlich echter als die übrigen eines Geräts. */
const GOOD = /natural|premium|enhanced|erweitert|siri|neural/i

const genderOf = (voice: BrowserVoice) => (MEN.test(voice.name) ? 'MALE' : WOMEN.test(voice.name) ? 'FEMALE' : undefined)

export const isGerman = (voice: BrowserVoice) => /^de([-_]|$)/i.test(voice.lang)

/**
 * Sucht die Stimme für einen Sprecher aus. Der gleiche `seed` ergibt immer die gleiche. Fehlt eine Stimme des passenden
 * Geschlechts, wird eine andere höher oder tiefer gestellt.
 *
 * @param online auch Stimmen, für die der Browser den Text an seinen Hersteller schickt
 */
export function chooseVoice<T extends BrowserVoice>(voices: T[], speaker: Speaker, seed: number, online: boolean) {
  const german = voices.filter((v) => isGerman(v) && (online || v.localService))
  if (!german.length) return undefined
  const wanted = speaker === 'FEMALE' || speaker === 'CHILD' ? 'FEMALE' : 'MALE'
  const matching = german.filter((v) => genderOf(v) === wanted)
  const pool = matching.length ? matching : german
  const good = pool.filter((v) => GOOD.test(v.name))
  const choice = good.length ? good : pool
  const voice = choice[Math.abs(seed) % choice.length]!
  // Drei Tonlagen, damit bei wenigen Stimmen nicht jeder Anrufer gleich klingt.
  let pitch = 0.92 + (Math.abs(Math.trunc(seed / 7)) % 3) * 0.08
  const own = genderOf(voice)
  if (speaker === 'CHILD') pitch += 0.45
  else if (own !== wanted) pitch += wanted === 'MALE' ? -0.35 : 0.3
  return { voice, pitch: Math.round(pitch * 100) / 100, rate: speaker === 'CREW' ? 1.08 : 1.12 }
}

const LONGEST = 180

/** Kurze Stücke, denn manche Browser verstummen bei langen Texten nach einigen Sekunden. */
export function sentences(text: string): string[] {
  const parts = text.match(/[^.!?…]+[.!?…]*["“”]?\s*/g) ?? [text]
  const result: string[] = []
  for (const part of parts) {
    const last = result.at(-1)
    // Eine Abkürzung oder Hausnummer ist kein Satzende, sehr kurze Stücke gehören zusammen.
    if (last !== undefined && (last.length < 25 || part.trim().length < 4) && last.length + part.length <= LONGEST) result[result.length - 1] = last + part
    else result.push(part)
  }
  return result.map((s) => s.trim()).filter(Boolean)
}

/** Rufnummern spricht man Ziffer für Ziffer. */
export const spoken = (text: string) =>
  text.replace(/\b(\d{3,5}) (\d{3,4}) (\d{2,6})\b/g, (_, ...groups: string[]) => groups.slice(0, 3).map((g) => [...g].join(' ')).join(', '))

/** So lange dauert das Vorlesen höchstens, in Sekunden. Danach geht es auch ohne Rückmeldung des Browsers weiter. */
export const patience = (text: string) => 6 + text.length * 0.16

const SURROUNDINGS: [RegExp, Scene][] = [
  [/brenn|feuer(?!wehr)|flamm|qualm|rauch/i, 'fire'],
  [/autobahn|straße|kreuzung|kreisverkehr|\b(unfall|lkw|laster|bus|auto)\b/i, 'traffic'],
  [/konzert|stadion|festzelt|jahrmarkt|markt|kirmes|disko|demo|zuschauer/i, 'crowd'],
  [/\b(sturm|wind|windig|berge?|berghang|gipfel|strand|wald|ufer)\b/i, 'wind'],
]
/** Was hinter dem Anrufer zu hören ist. Es ergibt sich nur aus seinen Worten und verrät nichts über die wirkliche Lage. */
export const surroundings = (opening: string): Scene | undefined => SURROUNDINGS.find(([words]) => words.test(opening))?.[1]
