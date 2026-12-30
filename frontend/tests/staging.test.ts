import { describe, expect, it } from 'vitest'
import { announcedAreas, gathering, isOpen } from '@/lib/staging'
import type { StagingArea } from '@/lib/types'

const NOW = Date.parse('2026-12-27T12:00:00Z')
const area = (id: number, more: Partial<StagingArea>): StagingArea => ({ id, name: 'Raum', address: '', lat: 50, lon: 10, opensAt: '2026-12-27T11:00:00Z', missionIds: [], keep: false, ...more })

describe('Hinweis auf eine globale Lage', () => {
  it('steht bis zum Beginn da, die nächste zuerst', () => {
    const list = announcedAreas([
      area(1, { startsAt: '2026-12-29T12:00:00Z', opensAt: '2026-12-29T00:00:00Z' }),
      area(2, { startsAt: '2026-12-27T18:00:00Z' }),
      area(3, { startsAt: '2026-12-27T12:00:00Z' }),
      area(4, {}),
      area(5, { startsAt: '2026-12-27T18:00:00Z', userId: 7 }),
    ], NOW)
    expect(list.map((a) => a.area.id)).toEqual([2, 1])
    expect(list.map((a) => a.open)).toEqual([true, false])
  })

  it('meldet sich beim Öffnen neu, auch wenn die Ankündigung weg ist, und bei laufenden Lagen', () => {
    const coming = area(1, { startsAt: '2026-12-29T12:00:00Z', opensAt: '2026-12-29T00:00:00Z' })
    const [before, after] = [NOW, Date.parse('2026-12-29T01:00:00Z')].map((now) => announcedAreas([coming], now)[0]!.key)
    expect(before).not.toBe(after)
    expect(announcedAreas([area(6, { missionIds: [9] }), area(7, {})], NOW)).toMatchObject([{ area: { id: 6 }, open: true, startsAt: undefined }])
  })

  it('kennt offene Räume, eigene sind es immer', () => {
    const later = { opensAt: '2026-12-28T00:00:00Z' }
    expect([isOpen(area(1, later), NOW), isOpen(area(1, { ...later, userId: 7 }), NOW), isOpen(area(1, {}), NOW)]).toEqual([false, true, true])
  })

  it('ruft je Lage einmal zum Sammeln auf, auch wenn ein Raum mehreren dient', () => {
    const calls = [{ id: 4, startsAt: '2026-12-27T14:00:00Z' }, { id: 5, startsAt: '2026-12-27T22:00:00Z' }]
    const shared = area(1, { startsAt: calls[0]!.startsAt, calls, keep: true })
    expect(gathering([shared], NOW, [])).toMatchObject({ id: 4, area: { id: 1 } })
    expect(gathering([shared], NOW, [4])).toMatchObject({ id: 5 })
    expect(gathering([shared], NOW, [4, 5])).toBeUndefined()
    expect(gathering([shared], Date.parse('2026-12-27T15:00:00Z'), [])).toMatchObject({ id: 5 })
    expect(gathering([area(2, { startsAt: '2026-12-29T12:00:00Z' }), area(3, { userId: 7, calls })], NOW, [])).toBeUndefined()
  })
})
