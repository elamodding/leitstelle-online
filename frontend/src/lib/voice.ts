import type { Scene } from './radioSound'

/** `c` ist die Leitstelle, alle anderen sind Besatzungen. */
export type Voice = 'a' | 'b' | 'c' | 'd' | 'e'

export interface Voices {
  /** Wie in `seed/situation-reports.json`: Das erste passende Thema bestimmt, wer spricht und was man dabei hört. */
  topics: { orgs: string[]; words: string[]; voice: Voice; scene: { first: Scene[]; progress: Scene[] } }[]
  /** Textvorlage mit Platzhaltern → Aufnahme je Stimme */
  clips: Record<string, Partial<Record<Voice, string>>>
}

type Place = { org: string; keyword: string }

const topicOf = (voices: Voices, place: Place) => {
  const keyword = place.keyword.toLowerCase()
  return voices.topics.find((t) => t.orgs.includes(place.org) && (!t.words.length || t.words.some((w) => keyword.includes(w))))
}

/** Eine Besatzung behält ihre Stimme während des ganzen Einsatzes. */
export const voiceOf = (voices: Voices, place?: Place): Voice => (place && topicOf(voices, place)?.voice) ?? 'a'

/** Was an der Einsatzstelle zu hören ist. @param progress die Arbeiten sind schon fortgeschritten */
export const sceneOf = (voices: Voices, place?: Place, progress = false): Scene[] =>
  (place && topicOf(voices, place)?.scene[progress ? 'progress' : 'first']) ?? ['engine']

const patterns = new Map<string, RegExp>()
/** Ein Platzhalter am Anfang passt auf alles davor, der Vergleich beginnt deshalb erst dahinter. */
function pattern(template: string): RegExp {
  let regex = patterns.get(template)
  if (!regex) {
    const parts = template.replace(/^\{[^}]+\}/, '').split(/\{[^}]+\}/)
    regex = new RegExp(parts.map((p) => p.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('.+?'))
    patterns.set(template, regex)
  }
  return regex
}

/**
 * Sucht die Aufnahmen zu einem Funkspruch, in der Reihenfolge des Textes. Orte, Rufnamen und Zahlen werden nicht
 * gesprochen. Sätze ohne Aufnahme (im Admin-Bereich geändert oder von der KI) bleiben stumm.
 */
export function clipsFor(voices: Voices, text: string, voice: Voice): string[] {
  const found: { at: number; end: number; clip: string }[] = []
  for (const [template, clips] of Object.entries(voices.clips)) {
    const clip = clips[voice] ?? (voice === 'c' ? undefined : clips.a ?? clips.b ?? clips.d ?? clips.e)
    const match = clip && pattern(template).exec(text)
    if (clip && match) found.push({ at: match.index, end: match.index + match[0].length, clip })
  }
  found.sort((x, y) => x.at - y.at || y.end - x.end)
  let end = 0
  return found.filter((f) => f.at >= end && (end = f.end)).map((f) => f.clip)
}
