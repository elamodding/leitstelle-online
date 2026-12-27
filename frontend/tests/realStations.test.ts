import { describe, expect, it, vi } from 'vitest'

vi.mock('leaflet', () => ({ default: {} }))
const { sortIntoCells, within } = await import('@/lib/realStations')

describe('Echte Wachen', () => {
  it('findet nur, was im Ausschnitt liegt, auch über Zellgrenzen', () => {
    const cells = sortIntoCells([[50.49, 11.49, 'A'], [50.51, 11.51, 'B'], [50.9, 11.5, 'C'], [48, 8, '']])
    expect(within(cells, 50.4, 11.4, 50.6, 11.6).map((s) => s[2]).sort()).toEqual(['A', 'B'])
    expect(within(cells, 50.5, 11.4, 51, 11.6).map((s) => s[2]).sort()).toEqual(['B', 'C'])
    expect(within(cells, 52, 9, 53, 10)).toEqual([])
  })
})
