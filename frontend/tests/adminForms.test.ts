import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick, reactive, ref } from 'vue'
import { trackProblem } from '@/admin/quests'
import { followServer } from '@/admin/pages/players/restrictions'
import type { AdminSession, QuestTrack } from '@/admin/types'

const track = (change: Partial<QuestTrack> = {}): QuestTrack => ({
  count: 3, bonus: { credits: 0, random: false, boosters: [] },
  quests: [{ metric: 'MISSIONS', target: 5, credits: 2000, boosters: [] }], ...change,
})

describe('Formulare im Admin-Bereich', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('findet Fehler in Missionen, auch wenn ihre Felder nicht zu sehen sind', () => {
    expect(trackProblem(track())).toBeUndefined()
    // Ein geleertes Zahlenfeld liefert einen leeren Text.
    expect(trackProblem(track({ bonus: { credits: '' as unknown as number, random: false, boosters: [] } }))).toContain('Bonus')
    expect(trackProblem(track({ count: 21 }))).toContain('1 bis 20')
    expect(trackProblem(track({ quests: [{ metric: 'MISSIONS', target: '' as unknown as number, credits: 1, boosters: [] }] }))).toContain('Anzahl')
    expect(trackProblem(track({ quests: [{ metric: 'MISSIONS', target: 5, credits: 0, boosters: [] }] }))).toContain('keine Belohnung')
  })

  it('übernimmt neue Werte vom Server nur in ein unverändertes Formular', async () => {
    const server = ref('a')
    const form = reactive({ text: 'a' })
    followServer(form, () => ({ text: server.value }))
    server.value = 'b'
    await nextTick()
    expect(form.text).toBe('b')
    form.text = 'eigener Text'
    server.value = 'c'
    await nextTick()
    expect(form.text).toBe('eigener Text')
  })

  it('fragt nur nach, wenn die Akte mit offenen Änderungen verlassen wird', async () => {
    const confirm = vi.fn(() => false)
    vi.stubGlobal('window', { confirm, addEventListener: vi.fn() })
    vi.stubGlobal('history', { pushState: vi.fn() })
    vi.stubGlobal('sessionStorage', { getItem: () => null, setItem: vi.fn() })
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: vi.fn() })
    const { useAdmin } = await import('@/admin/store')
    const admin = useAdmin()
    admin.session = { role: 'OWNER', permissions: ['ALLIANCES'] } as unknown as AdminSession
    admin.go('verbuende', 13)
    admin.unsaved = { inside: '13' }
    admin.go('verbuende', '13/kasse')
    expect([admin.id, confirm.mock.calls.length]).toEqual(['13/kasse', 0])
    admin.go('verbuende', 130)
    expect([admin.id, confirm.mock.calls.length]).toEqual(['13/kasse', 1])
    admin.visit('spieler', 7, 'Name', 'Spieler Nr. 7')
    expect(admin.visited[0]).toMatchObject({ page: 'spieler', entry: '7' })
    vi.unstubAllGlobals()
  })
})
