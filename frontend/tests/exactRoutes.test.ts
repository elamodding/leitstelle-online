import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { exactRoutes, keepFiner, visibleDeviation, within, type Way } from '@/lib/exactRoutes'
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
    expect(roads.of(one, Infinity)).toBe(one.route)
    expect(roads.of({ ...one, route: undefined }, 4)).toBeUndefined()
    expect(roads.of(car(2, 1, 0), 4)!.points).toHaveLength(3)
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).not.toHaveBeenCalled()

    expect(roads.of(one, 20)).toBe(one.route)
    roads.of(one, 20)
    await vi.advanceTimersByTimeAsync(60)
    expect(load.mock.calls).toEqual([[[1], 5, false]])
    expect(changed).toHaveBeenCalledTimes(1)
    // Auch weiter draußen bleibt es bei der genauen, sonst spränge das Fahrzeug beim Zoomen.
    expect(roads.of(one, 2000)!.points).toHaveLength(50)
    // Etwas näher reicht sie noch, ganz nah nicht mehr.
    roads.of(one, 6)
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).toHaveBeenCalledTimes(1)
    expect(roads.of(one, 4)!.points).toHaveLength(50)
    await vi.advanceTimersByTimeAsync(60)
    expect(load.mock.calls[1]).toEqual([[1], 4, false])
  })

  it('holt das nächste Stück, bevor das genaue zu Ende ist', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => ({ ...exact(id), exactMs: 300_000 })))
    const roads = exactRoutes(load, () => undefined)
    for (let s = 0; s < 1000; s++) {
      roads.of(car(1), 20)
      await vi.advanceTimersByTimeAsync(1000)
    }
    // Alle vier Minuten.
    expect(load).toHaveBeenCalledTimes(5)
  })

  it('lädt die Linie des ausgewählten Fahrzeugs ganz und zuerst', async () => {
    const load = vi.fn(async (ids: number[], _: number, whole: boolean) => ids.map((id) => ({ ...exact(id), exactMs: whole ? undefined : 300_000 })))
    const roads = exactRoutes(load, () => undefined)
    const look = () => {
      for (let id = 1; id <= 3; id++) roads.of(car(id), 20)
      roads.of(car(2), 20, true)
      roads.of(car(2), 20)
    }
    for (let i = 0; i < 20; i++) {
      look()
      await vi.advanceTimersByTimeAsync(100)
    }
    expect(load.mock.calls).toEqual([[[2], 5, true], [[1, 3], 5, false]])
  })

  it('fragt in Gruppen und mit Pause, nach einer Änderung neu', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const roads = exactRoutes(load, () => undefined)
    const look = () => {
      for (let id = 1; id <= 60; id++) roads.of(car(id), 20)
    }
    look()
    await vi.advanceTimersByTimeAsync(60)
    expect(load.mock.calls.map(([ids]) => ids.length)).toEqual([50])
    look()
    await vi.advanceTimersByTimeAsync(500)
    expect(load.mock.calls.map(([ids]) => ids.length)).toEqual([50, 10])
    await vi.advanceTimersByTimeAsync(600)
    load.mockResolvedValueOnce([exact(1, 2)])
    expect(roads.of(car(1, 2), 20)!.points).toHaveLength(3)
    await vi.advanceTimersByTimeAsync(60)
    expect(roads.of(car(1, 2), 20)!.points).toHaveLength(50)
    expect(load).toHaveBeenCalledTimes(3)
  })

  it('hat nie zwei Anfragen zugleich offen', async () => {
    let open = 0
    let most = 0
    const asked: number[] = []
    const roads = exactRoutes(async (ids) => {
      most = Math.max(most, ++open)
      asked.push(...ids)
      await new Promise((done) => setTimeout(done, 700))
      open--
      return ids.map((id) => exact(id))
    }, () => undefined)
    for (let i = 0; i < 100; i++) {
      for (let id = 1; id <= 180; id++) roads.of(car(id), 20)
      await vi.advanceTimersByTimeAsync(100)
    }
    expect(most).toBe(1)
    expect(asked).toHaveLength(180)
  })

  it('lädt zuerst, was jetzt im Bild ist, nicht was es vorhin war', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const roads = exactRoutes(load, () => undefined)
    for (let id = 1; id <= 600; id++) roads.of(car(id), 20)
    await vi.advanceTimersByTimeAsync(60)
    for (let id = 590; id <= 600; id++) roads.of(car(id), 20)
    await vi.advanceTimersByTimeAsync(500)
    expect(roads.of(car(600), 20)!.points).toHaveLength(50)
    await vi.advanceTimersByTimeAsync(5000)
    expect(load).toHaveBeenCalledTimes(2)
  })

  it('macht bei vollem Speicher Platz für das, was im Bild ist', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => ({ ...exact(id), route: route(2000) })))
    const roads = exactRoutes(load, () => undefined)
    const look = async (from: number, to: number, seconds: number) => {
      for (let i = 0; i < seconds * 10; i++) {
        for (let id = from; id <= to; id++) roads.of(car(id), 20)
        // Außerhalb des Bildes fragt die Karte weiter nach der Lage, das hält nichts fest.
        for (let id = 1; id <= 450; id++) roads.of(car(id), Infinity)
        await vi.advanceTimersByTimeAsync(100)
      }
    }
    await look(1, 400, 10)
    expect(load.mock.calls.length).toBeLessThan(8)
    await look(421, 440, 8)
    for (let id = 421; id <= 440; id++) expect(roads.of(car(id), 20)!.points).toHaveLength(2000)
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

  it('fährt nach dem Ende des genauen Stücks nie gröber als nach dem Spielstand', async () => {
    const piece = { ...route(50), deviation: 300 }
    const load = vi.fn(async (ids: number[]) => ids.map((id) => ({ ...exact(id), route: piece, exactMs: 300_000 })))
    const roads = exactRoutes(load, () => undefined)
    const one = car(1, 1, 30)
    roads.of(one, 10)
    await vi.advanceTimersByTimeAsync(300)
    expect(roads.of(one, 10)).toBe(piece)
    expect(roads.off(one)).toBeLessThanOrEqual(10)
    // Hinausgezoomt genügt die grobe, das genaue Stück bleibt bis zu seinem Ende. Die Linie ist außerhalb davon falsch.
    expect(roads.of(one, 100)).toBe(piece)
    expect(roads.of(one, 100, true)).toBe(one.route)
    await vi.advanceTimersByTimeAsync(300_000)
    expect(roads.of(one, 100)).toBe(one.route)
    expect(roads.of(one, Infinity)).toBe(one.route)
    expect(roads.off(one)).toBe(30)
    expect(load).toHaveBeenCalledTimes(1)
  })

  it('erneuert auch bei vollem Speicher, was im Bild fährt', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => ({ ...exact(id), route: route(2000), exactMs: 120_000 })))
    const roads = exactRoutes(load, () => undefined)
    for (let s = 0; s < 300; s++) {
      for (let id = 1; id <= 300; id++) roads.of(car(id), 20)
      await vi.advanceTimersByTimeAsync(1000)
    }
    const exactNow = Array.from({ length: 300 }, (_, i) => roads.off(car(i + 1))).filter((m) => m <= 20)
    expect(exactNow).toHaveLength(200)
  })

  it('fragt auch nach Fahrzeugen, die nur ihrer groben Strecke nach außerhalb liegen', () => {
    const view = {
      contains: ({ lat, lng }: { lat: number; lng: number }) => lat >= 50 && lat <= 50.1 && lng >= 10 && lng <= 10.1,
      getSouth: () => 50, getNorth: () => 50.1, getWest: () => 10, getEast: () => 10.1,
    }
    expect(within(view, { lat: 50.05, lng: 10.05 }, 0)).toBe(true)
    expect(within(view, { lat: 50.105, lng: 10.05 }, 0)).toBe(false)
    expect(within(view, { lat: 50.105, lng: 10.05 }, 400)).toBe(false)
    expect(within(view, { lat: 50.105, lng: 10.05 }, 600)).toBe(true)
    expect(within(view, { lat: 50.05, lng: 9.991 }, 600)).toBe(false)
    expect(within(view, { lat: 50.05, lng: 9.991 }, 700)).toBe(true)
  })

  it('hört auf, wenn die Karte zu ist', async () => {
    const load = vi.fn(async (ids: number[]) => ids.map((id) => exact(id)))
    const roads = exactRoutes(load, () => undefined)
    roads.of(car(1), 20)
    roads.close()
    await vi.advanceTimersByTimeAsync(1000)
    expect(load).not.toHaveBeenCalled()
  })

  it('behält die genaue Strecke aus einer Live-Meldung', () => {
    const fine = { ...car(1, 3), route: route(500) }
    const old = new Map([[1, fine], [2, { ...car(2, 1), route: route(500) }]])
    const [one, two, three] = keepFiner(old, [car(1, 3), car(2, 2), car(3)])
    expect(one!.route).toBe(fine.route)
    expect(two!.route.points).toHaveLength(3)
    expect(three!.route.points).toHaveLength(3)
  })
})
