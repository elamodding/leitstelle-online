/** Formatierung wie auf Discord. Heraus kommt ein Baum statt fertigem HTML, so kann kein Text eigene Elemente einschleusen. */
export type Inline =
  | string
  | { tag: 'strong' | 'em' | 'u' | 's' | 'spoiler'; inner: Inline[] }
  | { tag: 'code'; text: string }
  | { tag: 'a'; href: string; host: string; inner: Inline[] }
export interface Item { depth: number; mark?: number; inner: Inline[] }
export type Block =
  | { tag: 'h1' | 'h2' | 'h3' | 'small' | 'p'; inner: Inline[] }
  | { tag: 'quote'; blocks: Block[] }
  | { tag: 'list'; items: Item[] }
  | { tag: 'pre'; text: string }
  | { tag: 'gap' }

/** Ohne Rückblick in den Ausdrücken, ältere Safari-Versionen kennen ihn nicht und zeigten gar nichts. */
const WORD = /[\p{L}\p{N}_]/u
/** Länge begrenzt, damit auch absichtlich verschachtelter Text schnell bleibt. */
const MAX_DEPTH = 8
const INLINE = new RegExp([
  /\\([\\*_~|`>#[\]()\-])/u.source,
  /(`+)([^\n]+?)\2(?!`)/u.source,
  /\*\*\*((?:[^*\\]|\\.)+?)\*\*\*(?!\*)/u.source,
  /\*\*((?:[^*\\]|\\.|\*(?!\*)|\*(?=\*\*(?!\*)))+?)\*\*(?!\*)/u.source,
  /__((?:[^_\\]|\\.|_(?!_))+?)__(?!_)/u.source,
  /~~((?:[^~\\]|\\.|~(?!~))+?)~~/u.source,
  /\|\|((?:[^|\\]|\\.|\|(?!\|))+?)\|\|/u.source,
  /\*(?![\s*])((?:[^*\\]|\\.|\*\*)*?(?:[^\s*\\]|\\.|\*\*))\*(?!\*)/u.source,
  /_((?:[^_\\]|\\.|__)+?)_(?![\p{L}\p{N}_])/u.source,
  /\[([^\]\n]+)\]\((https?:\/\/[^\s()]+)\)/u.source,
  /(https?:\/\/[^\s<>"'()]+[^\s<>"'().,;:!?])/u.source,
].join('|'), 'gu')

function link(href: string, inner: Inline[], shown: boolean): Inline | undefined {
  try {
    const url = new URL(href)
    // „https://bank.de@betrug.de“ sieht aus wie eine andere Adresse.
    if (url.username || url.password) return undefined
    return { tag: 'a', href: url.href, host: shown ? url.host : '', inner }
  } catch {
    return undefined
  }
}

export function parseInline(text: string, depth = 0): Inline[] {
  if (depth > MAX_DEPTH) return [text]
  const result: Inline[] = []
  const push = (part: Inline) => {
    const last = result.length - 1
    if (typeof part === 'string' && typeof result[last] === 'string') result[last] += part
    else if (part !== '') result.push(part)
  }
  let at = 0
  let seen = 0
  for (;;) {
    // Der Ausdruck wird auch weiter innen benutzt und merkt sich sonst dessen Stelle.
    INLINE.lastIndex = seen
    const match = INLINE.exec(text)
    if (!match) break
    const [all, escaped, , code, both, bold, underline, strike, spoiler, star, line, label, target, bare] = match
    if (line !== undefined && WORD.test(text[match.index - 1] ?? '')) {
      seen = match.index + 1
      continue
    }
    push(text.slice(at, match.index))
    at = seen = match.index + all.length
    const inner = (part: string) => parseInline(part, depth + 1)
    if (escaped !== undefined) push(escaped)
    else if (code !== undefined) push({ tag: 'code', text: code.trim() || code })
    else if (both !== undefined) push({ tag: 'em', inner: [{ tag: 'strong', inner: inner(both) }] })
    else if (bold !== undefined) push({ tag: 'strong', inner: inner(bold) })
    else if (underline !== undefined) push({ tag: 'u', inner: inner(underline) })
    else if (strike !== undefined) push({ tag: 's', inner: inner(strike) })
    else if (spoiler !== undefined) push({ tag: 'spoiler', inner: inner(spoiler) })
    else if (star !== undefined || line !== undefined) push({ tag: 'em', inner: inner((star ?? line)!) })
    // Hinter einem eigenen Text steht immer, wohin der Link wirklich führt.
    else push(link((target ?? bare)!, label === undefined ? [bare!] : [label], label !== undefined) ?? all)
  }
  push(text.slice(at))
  return result
}

export function parseMarkup(text: string, nested = false): Block[] {
  const blocks: Block[] = []
  const lines = text.replaceAll('\r\n', '\n').split('\n')
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i]!
    const last = blocks.at(-1)
    const fence = /^```(.*)$/.exec(line)
    if (fence) {
      const rest = [fence[1]!, ...lines.slice(i + 1)]
      const end = rest.findIndex((l) => l.trimEnd().endsWith('```'))
      if (end >= 0) {
        const body = rest.slice(0, end + 1)
        body[end] = body[end]!.trimEnd().slice(0, -3)
        // Die Angabe einer Sprache hinter den Strichen ist kein Inhalt.
        if (end > 0 && /^\w*$/.test(body[0]!)) body.shift()
        blocks.push({ tag: 'pre', text: body.join('\n').replace(/\n$/, '') })
        i += end
        continue
      }
    }
    if (!nested && line.startsWith('>>> ')) {
      blocks.push({ tag: 'quote', blocks: parseMarkup([line.slice(4), ...lines.slice(i + 1)].join('\n'), true) })
      break
    }
    if (!nested && /^> ?/.test(line) && (line.startsWith('> ') || line === '>')) {
      const quoted = [line.slice(2)]
      while (lines[i + 1] !== undefined && (lines[i + 1]!.startsWith('> ') || lines[i + 1] === '>')) quoted.push(lines[++i]!.slice(2))
      blocks.push({ tag: 'quote', blocks: parseMarkup(quoted.join('\n'), true) })
      continue
    }
    const heading = /^(#{1,3}|-#) +(\S.*)$/.exec(line)
    if (heading) {
      const tag = heading[1] === '-#' ? 'small' : (`h${heading[1]!.length}` as 'h1' | 'h2' | 'h3')
      blocks.push({ tag, inner: parseInline(heading[2]!) })
      continue
    }
    const item = /^( *)(?:[-*]|(\d{1,9})\.) +(\S.*)$/.exec(line)
    if (item) {
      const next: Item = { depth: Math.min(4, Math.ceil(item[1]!.length / 2)), mark: item[2] === undefined ? undefined : Number(item[2]), inner: parseInline(item[3]!) }
      if (last?.tag === 'list') last.items.push(next)
      else blocks.push({ tag: 'list', items: [next] })
      continue
    }
    if (!line.trim()) blocks.push({ tag: 'gap' })
    else if (last?.tag === 'p') last.inner = [...last.inner, '\n', ...parseInline(line)]
    else blocks.push({ tag: 'p', inner: parseInline(line) })
  }
  return blocks
}

/** Was nach einem Druck auf einen Knopf im Feld steht: Ersatz für `from` bis `to` und die neue Auswahl. */
export interface Edit { from: number; to: number; text: string; start: number; end: number }
/** Setzt Zeichen um die Auswahl oder nimmt sie wieder weg. */
export function wrap(value: string, start: number, end: number, sign: string, sample: string): Edit {
  // Leerzeichen am Rand gehören nicht dazu, sonst wirkt die Formatierung nicht.
  while (start < end && /\s/.test(value[start]!)) start++
  while (end > start && /\s/.test(value[end - 1]!)) end--
  const n = sign.length
  const edge = sign[0]!
  // Ein einzelner Stern neben einem doppelten gehört zu diesem.
  const run = (at: number, step: number) => {
    let length = 0
    while (value[at + length * step] === edge) length++
    return length
  }
  const [left, right] = [run(start - 1, -1), run(end, 1)]
  const has = (length: number) => (n === 1 ? length === 1 || length === 3 : length >= n)
  if (end > start && has(left) && has(right)) return { from: start - n, to: end + n, text: value.slice(start, end), start: start - n, end: end - n }
  const inner = value.slice(start, end) || sample
  return { from: start, to: end, text: sign + inner + sign, start: start + n, end: start + n + inner.length }
}
const PREFIX = /^(?:#{1,3} |-# |> |- |\d+\. )/
/** Setzt ein Zeichen vor jede ausgewählte Zeile, ein zweiter Druck nimmt es wieder weg. `1. ` zählt weiter. */
export function prefix(value: string, start: number, end: number, sign: string): Edit {
  const from = value.lastIndexOf('\n', start - 1) + 1
  const stop = value.indexOf('\n', Math.max(from, end))
  const to = stop < 0 ? value.length : stop
  const lines = value.slice(from, to).split('\n')
  const counted = sign === '1. '
  const all = lines.every((l) => (counted ? /^\d+\. /.test(l) : l.startsWith(sign)))
  const text = lines.map((l, i) => (all ? l.replace(PREFIX, '') : (counted ? `${i + 1}. ` : sign) + l.replace(PREFIX, ''))).join('\n')
  // Bei einer einzelnen Zeile schreibt man an ihrem Ende weiter.
  return { from, to, text, start: lines.length > 1 ? from : from + text.length, end: from + text.length }
}
