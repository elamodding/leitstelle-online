import { afterEach, describe, expect, it, vi } from 'vitest'
import { isCrowded, nearestDot } from '@/lib/dots'
import { bundled, groupBy, keep, keepMap, same } from '@/lib/keep'

describe('Unverändertes bleibt dasselbe Objekt', () => {
  it('vergleicht den Inhalt', () => {
    expect(same({ a: [1, { b: 2 }] }, { a: [1, { b: 2 }] })).toBe(true)
    expect(same({ a: 1 }, { a: 1, b: undefined })).toBe(false)
    expect(same([1], { 0: 1 })).toBe(false)
    const old = { a: 1 }
    expect(keep(old, { a: 1 })).toBe(old)
  })
  it('behält die Sammlung, solange sich nichts tut', () => {
    const old = new Map([[1, { id: 1, x: 1 }], [2, { id: 2, x: 1 }]])
    expect(keepMap(old, [{ id: 1, x: 1 }, { id: 2, x: 1 }])).toBe(old)
    const next = keepMap(old, [{ id: 1, x: 1 }, { id: 2, x: 5 }])
    expect([next === old, next.get(1) === old.get(1), next.get(2)!.x]).toEqual([false, true, 5])
    expect([...keepMap(old, [{ id: 2, x: 1 }]).keys()]).toEqual([2])
    expect([...keepMap(old, [{ id: 2, x: 1 }, { id: 1, x: 1 }]).keys()]).toEqual([2, 1])
  })
  it('gruppiert und behält unveränderte Gruppen', () => {
    const [a, b, c] = [{ g: 1 }, { g: 2 }, { g: undefined as number | undefined }]
    const first = groupBy([a, b, c], (x) => x.g, new Map())
    const second = groupBy([a, b, { g: 2 }], (x) => x.g, first)
    expect([first.size, second.get(1) === first.get(1), second.get(2)!.length]).toEqual([2, true, 2])
  })
})

describe('Bündeln', () => {
  afterEach(() => vi.useRealTimers())
  it('wirkt sofort und fasst den Rest zusammen', () => {
    vi.useFakeTimers()
    const run = vi.fn()
    const call = bundled(run, () => 100)
    call()
    call()
    call()
    expect(run).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(110)
    expect(run).toHaveBeenCalledTimes(2)
    vi.advanceTimersByTime(500)
    expect(run).toHaveBeenCalledTimes(2)
  })
})

describe('Fahrzeuge als Punkte', () => {
  it('springt an der Grenze nicht hin und her', () => {
    expect([isCrowded(80, 80, false), isCrowded(81, 80, false), isCrowded(70, 80, true), isCrowded(64, 80, true)]).toEqual([false, true, true, false])
    expect([isCrowded(1, 0, false), isCrowded(0, 0, false)]).toEqual([true, false])
  })
  it('findet den nächsten Punkt', () => {
    const spots = [{ id: 1, x: 0, y: 0 }, { id: 2, x: 10, y: 0 }]
    expect([nearestDot(spots, 7, 0, 12), nearestDot(spots, 40, 0, 12)]).toEqual([2, undefined])
  })
})
