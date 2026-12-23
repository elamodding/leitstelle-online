/** Teilstück einer Nachricht. Bei einer Erwähnung steht in `mention` der Name des Mitglieds. */
export interface ChatPart {
  text: string
  mention?: string
}

const WORD = /[\p{L}\p{N}]/u

/**
 * Zerlegt einen Text in normale Stücke und Erwähnungen (@Name). Der längste Name gewinnt, Groß- und Kleinschreibung
 * zählt nicht. Direkt nach dem Namen darf kein Buchstabe und keine Ziffer folgen, vor dem @ auch nicht.
 */
export function splitMentions(text: string, names: string[]): ChatPart[] {
  const sorted = names.filter(Boolean).sort((a, b) => b.length - a.length)
  const parts: ChatPart[] = []
  let done = 0
  for (let at = text.indexOf('@'); at >= 0; at = text.indexOf('@', at + 1)) {
    if (at < done || WORD.test(text[at - 1] ?? '')) continue
    const name = sorted.find((n) => {
      const end = at + 1 + n.length
      return text.slice(at + 1, end).toLowerCase() === n.toLowerCase() && !WORD.test(text[end] ?? '')
    })
    if (!name) continue
    if (at > done) parts.push({ text: text.slice(done, at) })
    done = at + 1 + name.length
    parts.push({ text: text.slice(at, done), mention: name })
  }
  if (done < text.length) parts.push({ text: text.slice(done) })
  return parts
}

export const mentions = (parts: ChatPart[], name: string | undefined) => parts.some((p) => p.mention === name && !!name)
