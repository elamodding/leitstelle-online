import { describe, expect, it } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { targetPage } from '@/admin/audit'
import { evenColumns, fits, usePart } from '@/admin/lists'
import type { AuditEntry } from '@/admin/types'

describe('Listen im Admin-Bereich', () => {
  it('findet alle Wörter der Suche in beliebiger Reihenfolge und leere Suchen immer', () => {
    expect(fits('nord  FEUER', 'Feuerwache Nord', undefined)).toBe(true)
    expect(fits('nord süd', 'Feuerwache Nord')).toBe(false)
    expect(fits('', 'egal')).toBe(true)
  })

  it('füllt die Reihen mit Kacheln gleichmäßig', () => {
    expect(evenColumns(0, 4)).toBe(1)
    expect(evenColumns(3, 4)).toBe(3)
    expect(evenColumns(6, 4)).toBe(3)
    expect(evenColumns(8, 4)).toBe(4)
  })
  it('zeigt lange Listen stückweise und nach einer neuen Suche wieder von vorn', async () => {
    const search = ref('')
    const scope = effectScope()
    const { part, rest, more } = scope.run(() => usePart(() => Array.from({ length: 25 }, (_, i) => i), 10, () => search.value))!
    expect([part.value.length, rest.value]).toEqual([10, 15])
    more()
    more()
    expect([part.value.length, rest.value]).toEqual([25, 0])
    search.value = 'x'
    await nextTick()
    expect(part.value).toHaveLength(10)
    scope.stop()
  })
  it('führt vom Protokoll nur zu Einträgen mit eigener Akte', () => {
    const entry = (targetType?: string, targetId?: string) => ({ targetType, targetId }) as AuditEntry
    expect(targetPage(entry('player', '13'))).toEqual({ page: 'spieler', id: '13' })
    expect(targetPage(entry('player'))).toBeUndefined()
    expect(targetPage(entry('system', 'ai'))).toBeUndefined()
  })
})
