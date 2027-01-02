import { expect, it } from 'vitest'
import { chunks, listHeight } from '@/lib/stationRows'

it('teilt die Wachenliste in Stücke und hält den Platz für ihre Fahrzeuge frei', () => {
  expect(chunks([1, 2, 3, 4, 5], 2)).toEqual([[1, 2], [3, 4], [5]])
  expect(chunks([], 2)).toEqual([])
  // Ohne Fahrzeuge steht dort ein Hinweis in einer Zeile.
  expect(listHeight(0)).toBe(listHeight(1))
  expect(listHeight(3) - listHeight(2)).toBe(listHeight(2) - listHeight(1))
})
