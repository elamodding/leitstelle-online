import { beforeEach, describe, expect, it, vi } from 'vitest'
import { local, parse, pathTo } from '@/forum/router'
import { quote } from '@/forum/forum'

describe('Adressen im Forum', () => {
  it('erkennt Bereich, Thema und Seite', () => {
    expect(parse('/', '')).toEqual({ name: 'home' })
    expect(parse('/bereich/3-fragen', '?seite=2')).toEqual({ name: 'board', id: 3, page: 2, write: false, tag: null })
    expect(parse('/bereich/3', '?markierung=8')).toMatchObject({ tag: 8, page: 1 })
    expect(parse('/bereich/3', '?neu=1')).toMatchObject({ write: true, page: 1 })
    expect(parse('/thema/12-x', '')).toEqual({ name: 'topic', id: 12, page: 0, post: null })
    expect(parse('/thema/12', '?beitrag=99')).toMatchObject({ post: 99 })
    expect(parse('/suche', '?q=THW%20Kran')).toEqual({ name: 'search', q: 'THW Kran' })
    expect(parse('/thema/abc', '')).toEqual({ name: 'missing' })
  })
  it('baut lesbare Pfade, die wieder dasselbe ergeben', () => {
    const path = pathTo('thema', 7, 'Größere Löschzüge – wie?', { seite: 3, beitrag: undefined })
    expect(path).toBe('/thema/7-groessere-loeschzuege-wie?seite=3')
    const [name, query] = path.split('?')
    expect(parse(name!, `?${query}`)).toMatchObject({ id: 7, page: 3 })
    expect(pathTo('bereich', 4, '???')).toBe('/bereich/4')
  })
  it('führt nach der Anmeldung nie auf fremde Seiten', () => {
    expect(local('/thema/1')).toBe('/thema/1')
    for (const bad of ['//boese.example', '/\\boese.example', 'https://boese.example', null]) expect(local(bad)).toBe('/')
  })
  it('zitiert ohne Zitate im Zitat', () => {
    expect(quote('Anna', '> alt\nneu\nzwei')).toBe('> **Anna** schrieb:\n> neu\n> zwei\n\n')
    expect(quote('Anna', 'x'.repeat(900)).length).toBeLessThan(660)
  })
})

describe('Anmeldung aus dem Spiel', () => {
  const store = new Map<string, string>()
  beforeEach(() => {
    store.clear()
    vi.stubGlobal('sessionStorage', { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v), removeItem: (k: string) => store.delete(k) })
  })
  it('merkt sich den Wunsch des Forums höchstens eine Viertelstunde', async () => {
    const { forumWish, rememberForum } = await import('@/forumLogin')
    expect(rememberForum('?forum=/thema/1')).toBe(false)
    expect(rememberForum('?forum=/thema/1&state=abc')).toBe(true)
    expect(forumWish()).toMatchObject({ path: '/thema/1', state: 'abc' })
    vi.useFakeTimers()
    vi.setSystemTime(Date.now() + 16 * 60_000)
    expect(forumWish()).toBeNull()
    vi.useRealTimers()
  })
})
