import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { exactRoutes, visibleDeviation, type Way } from '@/lib/exactRoutes'
import type { Route } from '@/lib/types'

const route = (points: number, deviation = 0): Route => ({
  distance: 1000, timeMs: 1000, deviation,
  points: Array.from({ length: points }, (_, i): [number, number] => [10 + i / 100, 50]), times: Array.from({ length: points }, (_, i) => i),
})
const car = (id: number, version = 1, deviation = 300) => ({ id, version, route: route(3, deviation) })
const exact = (id: number, version = 1): Way => ({ id, version, route: route(50) })

describe('Genaue Strecken', () => {
  beforeEach(() => void vi.useFakeTimers())
  afterEach(() => void vi.useRealTimers())

  it('rechnet aus, ab wann man eine Abweichung sieht', () => {
    expect(visibleDeviation(6)).toBeGreaterThan(2000)
    expect(visibleDeviation(13)).toBeGreaterThan(15)
    expect(visibleDeviation(13)).toBeLessThan(30)
    expect(visibleDeviation(19)).toBe(4)
  })

  it('holt die genaue Strecke erst, wenn die grobe auffällt', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const changed = vi.fn()
    const roads = exactRoutes(load, changed)
    const one = car(1)
    expect(roads.of(one, 2000)).toBe(one.route)
    expect(roads.of({ ...one, route: undefined }, 4)).toBeUndefined()
    expect(roads.of(car(2, 1, 0), 4)!.points).toHaveLength(3)
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).not.toHaveBeenCalled()

    expect(roads.of(one, 20)).toBe(one.route)
    roads.of(one, 20)
    await vi.advanceTimersByTimeAsync(60)
    expect(load.mock.calls).toEqual([[[1]]])
    expect(changed).toHaveBeenCalledTimes(1)
    // Auch weiter draußen bleibt es bei der genauen, sonst spränge das Fahrzeug beim Zoomen.
    expect(roads.of(one, 2000)!.points).toHaveLength(50)
  })

  it('fragt in Gruppen und mit Pause, nach einer Änderung neu', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const roads = exactRoutes(load, () => undefined)
    for (let id = 1; id <= 30; id++) roads.of(car(id), 20)
    await vi.advanceTimersByTimeAsync(60)
    expect(load.mock.calls.map(([ids]) => ids.length)).toEqual([25])
    await vi.advanceTimersByTimeAsync(600)
    expect(load.mock.calls.map(([ids]) => ids.length)).toEqual([25, 5])
    await vi.advanceTimersByTimeAsync(600)
    load.mockResolvedValueOnce([exact(1, 2)])
    expect(roads.of(car(1, 2), 20)!.points).toHaveLength(3)
    await vi.advanceTimersByTimeAsync(60)
    expect(roads.of(car(1, 2), 20)!.points).toHaveLength(50)
    expect(load).toHaveBeenCalledTimes(3)
  })

  it('fragt nicht endlos nach Fahrzeugen ohne Antwort und wartet nach einem Fehler', async () => {
    const load = vi.fn(async (): Promise<Way[]> => [])
    const roads = exactRoutes(load, () => undefined)
    for (let i = 0; i < 20; i++) {
      roads.of(car(1), 20)
      await vi.advanceTimersByTimeAsync(600)
    }
    expect(load).toHaveBeenCalledTimes(1)
    load.mockRejectedValueOnce(new Error('weg'))
    for (let i = 0; i < 8; i++) {
      roads.of(car(2), 20)
      await vi.advanceTimersByTimeAsync(600)
    }
    expect(load).toHaveBeenCalledTimes(2)
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).toHaveBeenCalledTimes(3)
  })

  it('hört auf, wenn die Karte zu ist', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const roads = exactRoutes(load, () => undefined)
    roads.of(car(1), 20)
    roads.close()
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).not.toHaveBeenCalled()
  })
})
