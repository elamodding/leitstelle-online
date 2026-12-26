import { describe, expect, it } from 'vitest'
import { parseInline, parseMarkup, prefix, wrap, type Edit } from '@/lib/markup'

const apply = (value: string, e: Edit) => value.slice(0, e.from) + e.text + value.slice(e.to)

describe('Formatierung wie auf Discord', () => {
  it('kennt Überschriften, Listen, Zitate und Blöcke', () => {
    const tags = parseMarkup('# Regeln\n## Teil\n### Klein\n#kein\nText\nweiter\n\n- eins\n  - tiefer\n2. zwei\n> Zitat\n> **fett**\n-# leise\n```js\na *b*\n```').map((b) => b.tag)
    expect(tags).toEqual(['h1', 'h2', 'h3', 'p', 'gap', 'list', 'quote', 'small', 'pre'])
    expect(parseMarkup('- a\n  - b\n3. c')).toEqual([{ tag: 'list', items: [{ depth: 0, mark: undefined, inner: ['a'] }, { depth: 1, mark: undefined, inner: ['b'] }, { depth: 0, mark: 3, inner: ['c'] }] }])
    expect(parseMarkup('```\na *b*\n```')).toEqual([{ tag: 'pre', text: 'a *b*' }])
    expect(parseMarkup('>>> a\nb')).toEqual([{ tag: 'quote', blocks: [{ tag: 'p', inner: ['a', '\n', 'b'] }] }])
  })

  it('kennt Auszeichnungen im Text', () => {
    expect(parseInline('**fett** und *kursiv*')).toEqual([{ tag: 'strong', inner: ['fett'] }, ' und ', { tag: 'em', inner: ['kursiv'] }])
    expect(parseInline('***beides***')).toEqual([{ tag: 'em', inner: [{ tag: 'strong', inner: ['beides'] }] }])
    expect(parseInline('**fett *beides***')).toEqual([{ tag: 'strong', inner: ['fett ', { tag: 'em', inner: ['beides'] }] }])
    expect(parseInline('__u__ ~~s~~ ||x|| _k_ `**c**`').filter((p) => typeof p !== 'string').map((p) => (p as { tag: string }).tag)).toEqual(['u', 's', 'spoiler', 'em', 'code'])
    for (const plain of ['2 * 3 * 4', 'snake_case_name', '**offen', 'a ** b']) expect(parseInline(plain)).toEqual([plain])
    expect(parseInline(String.raw`\*nicht\*`)).toEqual(['*nicht*'])
  })

  it('verlinkt nur Webadressen und zeigt das Ziel', () => {
    expect(parseInline('[hier](https://example.org/a)')).toEqual([{ tag: 'a', href: 'https://example.org/a', host: 'example.org', inner: ['hier'] }])
    expect(parseInline('Siehe https://example.org.')).toEqual(['Siehe ', { tag: 'a', href: 'https://example.org/', host: '', inner: ['https://example.org'] }, '.'])
    expect(parseInline('[x](javascript:alert(1))')).toEqual(['[x](javascript:alert(1))'])
  })

  it('bleibt auch bei bösartigem Text schnell', () => {
    const start = performance.now()
    for (const part of ['*', '**a', '_a ', '||', '[', '`', '~~x', '\\', '***a', '> ', '*a **']) parseMarkup(part.repeat(4000 / part.length))
    expect(performance.now() - start).toBeLessThan(1500)
  })

  it('verlinkt keine Adresse, die eine andere vortäuscht', () => {
    expect(JSON.stringify(parseMarkup('https://bank.de@betrug.de/login'))).not.toContain('href')
  })

  it('setzt Zeichen und nimmt sie wieder weg', () => {
    const bold = wrap('ein Wort hier', 4, 9, '**', 'x')
    expect(apply('ein Wort hier', bold)).toBe('ein **Wort** hier')
    expect(apply('ein **Wort** hier', wrap('ein **Wort** hier', bold.start, bold.end, '**', 'x'))).toBe('ein Wort hier')
    expect(apply('ein **Wort** hier', wrap('ein **Wort** hier', 6, 10, '*', 'x'))).toBe('ein ***Wort*** hier')
    expect(apply('', wrap('', 0, 0, '*', 'Text'))).toBe('*Text*')
    expect(apply('a\nb\nc', prefix('a\nb\nc', 0, 3, '1. '))).toBe('1. a\n2. b\nc')
    expect(apply('## a', prefix('## a', 4, 4, '# '))).toBe('# a')
    expect(apply('# a', prefix('# a', 3, 3, '# '))).toBe('a')
  })
})
