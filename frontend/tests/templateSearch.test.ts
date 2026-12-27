import { describe, expect, it } from 'vitest'
import { searchTemplates } from '@/lib/templateSearch'

const LIST = [
  { key: 'b2-keller', keyword: 'Kellerbrand', org: 'fire' as const },
  { key: 'h1-wasser', keyword: 'Wasser im Keller', org: 'fire' as const },
  { key: 'pol-1', keyword: 'Ladendiebstahl', org: 'police' as const },
  { key: 'bp-1', keyword: 'Diebstahl im Zug', org: 'federal-police' as const },
]
const keys = (text: string, org?: 'fire' | 'police' | '') => searchTemplates(LIST, text, org).map((t) => t.key)

describe('Suche nach Einsatzvorlagen', () => {
  it('findet jedes Wort, egal in welcher Reihenfolge und Schreibweise', () => {
    expect(keys('keller')).toEqual(['b2-keller', 'h1-wasser'])
    expect(keys('KELLER wasser')).toEqual(['h1-wasser'])
    expect(keys('gibt es nicht')).toEqual([])
  })
  it('sucht auch nach Organisation und Schlüssel', () => {
    expect(keys('landespolizei')).toEqual(['pol-1'])
    expect(keys('b2 keller')).toEqual(['b2-keller'])
    expect(keys('diebstahl', 'police')).toEqual(['pol-1'])
  })
  it('zeigt ohne Suche alles nach dem Alphabet', () => {
    expect(keys('')).toEqual(['bp-1', 'b2-keller', 'pol-1', 'h1-wasser'])
  })
})
