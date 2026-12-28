import { describe, expect, it } from 'vitest'
import { left, when } from '@/news/news'
import { listPath, parse } from '@/news/router'
import type { Entry } from '@/news/types'

const event = (more: Partial<Entry>): Entry => ({ kind: 'EVENT', path: '/events/1-x', title: 'x', teaser: '', day: false, pinned: false, at: '2026-12-31T17:00:00Z', until: '2027-01-01T11:00:00Z', ...more })

describe('News-Website', () => {
  it('liest die Adresse', () => {
    expect(parse('/', '?seite=3')).toEqual({ name: 'list', kind: '', page: 3 })
    expect(parse('/updates/', '')).toEqual({ name: 'list', kind: 'updates', page: 1 })
    expect(parse('/updates', '?seite=-2')).toEqual({ name: 'list', kind: 'updates', page: 1 })
    expect(parse('/updates/0.99.0', '')).toEqual({ name: 'page', kind: 'updates', key: '0.99.0' })
    expect(parse('/unsinn', '')).toEqual({ name: 'missing' })
    expect(parse('/events/1/2', '')).toEqual({ name: 'missing' })
    expect(listPath('events', 2)).toBe('/events?seite=2')
    expect(listPath('')).toBe('/')
  })
  it('sagt, wann ein Event ist und wie lange noch', () => {
    const soon = event({ phase: 'SOON' })
    expect(left(soon, Date.parse('2026-12-31T15:00:00Z'))).toContain('beginnt in 2')
    expect(left(soon, Date.parse('2026-12-28T14:58:30Z'))).toMatch(/^beginnt in \d Tagen \d+ Std\.$/)
    expect(left(event({ phase: 'RUNNING' }), Date.parse('2027-01-01T10:00:00Z'))).toMatch(/^noch /)
    expect(left(event({ phase: 'OVER' }))).toBe('')
    expect(left(soon, Date.parse('2026-12-31T18:00:00Z'))).toBe('')
    expect(when(soon)).toContain(' bis ')
    expect(when({ ...soon, at: undefined })).toBe('')
  })
})
