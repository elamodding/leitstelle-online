import type { Scene } from './radioSound'

/** `c` ist die Leitstelle, alle anderen sind Besatzungen. */
export type Voice = 'a' | 'b' | 'c' | 'd' | 'e'

interface Topic<T> {
  first: T
  /** Die Arbeiten sind schon fortgeschritten, dann klingt auch die Einsatzstelle anders. */
  progress: T
}

export interface Voices {
  /** Wie in `seed/situation-reports.json`: Das erste passende Thema bestimmt, wer spricht und was man dabei hört. */
  topics: { orgs: string[]; words: string[]; voice: Voice; scene: Topic<Scene[]>; clips: Topic<string[]> }[]
  /** Textvorlage mit Platzhaltern → Aufnahme je Stimme */
  clips: Record<string, Partial<Record<Voice, string>>>
}

type Place = { org: string; keyword: string }

/**
 * Wer den Text spricht und was dabei zu hören ist. Ein Satz zu einem Thema verrät beides, auch wenn der Einsatz schon
 * vorbei ist. Sonst entscheidet das Stichwort, damit eine Besatzung ihre Stimme den ganzen Einsatz lang behält.
 */
export function speakerOf(voices: Voices, text: string, place?: Place): { voice: Voice; scene: Scene[] } {
  const clips = clipsFor(voices, text, 'a')
  for (const { voice, scene, clips: own } of voices.topics) {
    for (const part of ['first', 'progress'] as const) if (own[part].some((c) => clips.includes(c))) return { voice, scene: scene[part] }
  }
  const keyword = place?.keyword.toLowerCase() ?? ''
  const topic = place && voices.topics.find((t) => t.orgs.includes(place.org) && (!t.words.length || t.words.some((w) => keyword.includes(w))))
  return { voice: topic?.voice ?? 'a', scene: topic?.scene.first ?? ['engine'] }
}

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
