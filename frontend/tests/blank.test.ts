import { describe, expect, it } from 'vitest'
import { isBlank } from '../src/lib/blank'

const at = (x: number, y: number) => ({ x, y })

describe('Flächen, von denen im Bild nichts zu sehen ist', () => {
  const min = at(0, 0)
  const max = at(100, 100)
  it('zeichnet nichts, wenn sich Rand und Loch genau aufheben', () => {
    const edge = [at(0, 0), at(100, 0), at(100, 100), at(0, 100)]
    expect(isBlank([edge, edge], min, max)).toBe(true)
  })
  it('zeichnet die Fläche, solange ein Stück davon im Bild liegt', () => {
    expect(isBlank([[at(0, 0), at(100, 0), at(100, 100), at(0, 100)], [at(20, 0), at(100, 0), at(100, 100), at(20, 100)]], min, max)).toBe(false)
  })
})
