import { ORG_NAMES } from './orgs'
import type { Org } from './types'

export interface TemplateChoice { key: string; keyword: string; org?: Org; credits?: number }

const plain = (text: string) => text.toLocaleLowerCase('de').normalize('NFD').replace(/[^\p{L}\p{N}]/gu, '')

/**
 * Vorlagen, die jedes Wort der Suche im Stichwort, im Schlüssel oder in der Organisation enthalten. Wer mit dem Gesuchten
 * anfängt, steht vorn, danach geht es nach dem Alphabet.
 */
export function searchTemplates<T extends TemplateChoice>(list: T[], text: string, org?: Org | ''): T[] {
  const words = text.split(/\s+/).map(plain).filter(Boolean)
  const wanted = plain(text)
  const rank = (t: T) => (wanted && plain(t.keyword).startsWith(wanted) ? 0 : words.length && words.every((w) => plain(t.keyword).includes(w)) ? 1 : 2)
  return list
    .filter((t) => (!org || t.org === org) && words.every((w) => [t.keyword, t.key, t.org ? ORG_NAMES[t.org] : ''].some((f) => plain(f).includes(w))))
    .map((t) => ({ t, rank: rank(t) }))
    .sort((a, b) => a.rank - b.rank || a.t.keyword.localeCompare(b.t.keyword, 'de'))
    .map((x) => x.t)
}
