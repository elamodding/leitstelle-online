import { describe, expect, it } from 'vitest'
import { decodePath } from '@/lib/polyline'

describe('Grenzlinien', () => {
  it('liest Punkte mit positiven und negativen Abständen', () => {
    // Bekanntes Beispiel des Verfahrens, dort mit fünf statt vier Nachkommastellen.
    expect(decodePath('_p~iF~ps|U_ulLnnqC_mqNvxq`@')).toEqual([[385, -1202], [407, -1209.5], [432.52, -1264.53]])
  })
  it('kommt mit einer leeren Linie zurecht', () => expect(decodePath('')).toEqual([]))
})
