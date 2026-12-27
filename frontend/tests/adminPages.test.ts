import { describe, expect, it } from 'vitest'
import { findPages, GROUPS, PAGES, TABS } from '@/admin/pages'

describe('Seiten des Admin-Bereichs', () => {
  it('hat jede Seite genau einmal und Reiter nur zu vorhandenen Seiten', () => {
    const keys = PAGES.map((p) => p.key)
    expect(new Set(keys).size).toBe(keys.length)
    for (const [page, tabs] of Object.entries(TABS)) {
      expect(keys).toContain(page)
      expect(new Set(tabs.map((t) => t.key)).size).toBe(tabs.length)
    }
    expect(GROUPS.every((g) => g.pages.length > 0)).toBe(true)
  })
  it('findet Seiten und Reiter, auch über Stichwörter und ohne Umlaute', () => {
    expect(findPages('spiel', PAGES)[0]).toMatchObject({ page: 'spieler' })
    expect(findPages('tone', PAGES)).toContainEqual({ page: 'moderation', entry: 'toene', label: 'Töne', note: 'Moderation' })
    expect(findPages('smtp', PAGES).map((h) => h.entry)).toContain('mail')
    expect(findPages('  ', PAGES)).toEqual([])
  })
  it('zeigt nur, was jemand öffnen darf', () => {
    const allowed = PAGES.filter((p) => p.key === 'tickets')
    expect(findPages('system', allowed)).toEqual([])
  })
})
