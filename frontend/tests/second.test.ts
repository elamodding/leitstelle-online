import { describe, expect, it } from 'vitest'
import { spread } from '@/lib/layout'
import { partsOf, secondAddress } from '@/lib/second'
import type { Vehicle } from '@/lib/types'
import { partnersOf } from '@/lib/vehicles'

describe('Zweites Fenster', () => {
  it('teilt Karte und Listen auf', () => {
    expect(partsOf(undefined, undefined)).toEqual({ map: true, lists: true })
    expect(partsOf(undefined, 'map')).toEqual({ map: false, lists: true })
    expect(partsOf('map', undefined)).toEqual({ map: true, lists: false })
    expect(partsOf(undefined, 'lists')).toEqual({ map: true, lists: false })
    expect(secondAddress('map')).toBe('/?fenster=karte')
  })
  it('füllt die ganze Fläche ohne Karte', () => {
    const two = spread(['missions', 'stations', 'radio', 'chat'], 1206, 806)
    expect(two.windows.chat).toEqual({ x: 606, y: 406, width: 600, height: 400 })
    const three = spread(['missions', 'stations', 'radio'], 1206, 806)
    expect(three.windows.radio).toEqual({ x: 0, y: 406, width: 1206, height: 400 })
    expect(Object.keys(spread(['missions', 'stations', 'radio', 'chat'], 1920, 900).windows)).toHaveLength(4)
    expect(spread([], 100, 100).windows).toEqual({})
  })
})

describe('Gekoppelte Fahrzeuge', () => {
  it('kommen nur mit, wenn sie frei und noch nicht dabei sind', () => {
    const vehicle = (id: number, partnerId?: number, status = 2) => ({ id, partnerId, status, nextMissionIds: [] }) as unknown as Vehicle
    const [a, b, c, d] = [vehicle(1, 2), vehicle(2, 1), vehicle(3, 4), vehicle(4, 3, 6)]
    expect(partnersOf([a], [a, b, c, d], 9)).toEqual([b])
    expect(partnersOf([a, b], [a, b, c, d], 9)).toEqual([])
    expect(partnersOf([c], [a, b, c, d], 9)).toEqual([])
  })
})
