/** `a` und `b` sind Besatzungen, `c` ist die Leitstelle. */
export type Voice = 'a' | 'b' | 'c'

export interface Voices {
  /** Wie in `seed/situation-reports.json`: Das erste passende Thema bestimmt, wer spricht. */
  topics: { orgs: string[]; words: string[]; voice: Voice }[]
  /** Textvorlage mit Platzhaltern → Aufnahme je Stimme */
  clips: Record<string, Partial<Record<Voice, string>>>
}

/** Eine Besatzung behält ihre Stimme während des ganzen Einsatzes. */
export function voiceOf(voices: Voices, mission?: { org: string; keyword: string }): Voice {
  if (!mission) return 'a'
  const keyword = mission.keyword.toLowerCase()
  return voices.topics.find((t) => t.orgs.includes(mission.org) && (!t.words.length || t.words.some((w) => keyword.includes(w))))?.voice ?? 'a'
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
    const clip = clips[voice] ?? (voice === 'c' ? undefined : clips.a ?? clips.b)
    const match = clip && pattern(template).exec(text)
    if (clip && match) found.push({ at: match.index, end: match.index + match[0].length, clip })
  }
  found.sort((x, y) => x.at - y.at || y.end - x.end)
  let end = 0
  return found.filter((f) => f.at >= end && (end = f.end)).map((f) => f.clip)
}
