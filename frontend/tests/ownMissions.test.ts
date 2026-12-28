import { describe, expect, it } from 'vitest'
import { describeOrigin } from '@/admin/missionText'
import { cleanDraft, emptyMission, firstStation, stateOfMission } from '@/lib/ownMissions'
import type { OwnMission } from '@/lib/types'

const mission = (change: Partial<OwnMission>): OwnMission => ({
  id: 1, data: emptyMission('fire'), published: false, users: 0, consent: false, asked: false, inGame: false, updatedAt: '', ...change,
})

describe('Eigene Einsätze', () => {
  it('sagt, wie es um einen Einsatz steht', () => {
    expect(stateOfMission(mission({ problem: 'Wähle eine Organisation.' }))).toBe('Entwurf. Wähle eine Organisation.')
    expect(stateOfMission(mission({}))).toBe('Fertig, noch nicht eingereicht')
    expect(stateOfMission(mission({ published: true, users: 3, submission: 'PENDING' }))).toBe('In der Galerie, 3-mal übernommen · Neue Fassung wird geprüft')
    expect(stateOfMission(mission({ submission: 'REJECTED', reason: 'Zu kurz' }))).toBe('Nicht freigegeben: Zu kurz')
  })

  it('macht aus leeren Zahlenfeldern gültige Angaben und lässt Texte in Ruhe', () => {
    const draft = { ...emptyMission('fire'), durationSeconds: '' as unknown as number, call: { opening: '', caller: '', what: '', count: '' } }
    expect(cleanDraft(draft).durationSeconds).toBe(0)
    expect(cleanDraft(draft).call).toEqual({ opening: '', caller: '', what: '', count: '' })
  })

  it('schlägt eine Wache der Organisation vor', () => {
    const stations = [{ id: 1, org: 'police' as const }, { id: 2, org: 'fire' as const }]
    expect(firstStation(stations, 'fire', (s) => s.org)).toBe(2)
    expect(firstStation(stations, 'sea', (s) => s.org)).toBe(1)
    expect(firstStation([] as typeof stations, 'sea', (s) => s.org)).toBeUndefined()
  })

  it('beschreibt, wo ein Einsatz entsteht', () => {
    const choices = { templates: [], roles: [], trainings: [], departments: [], capabilities: [], buildings: [{ key: 'wache', name: 'Feuerwache', extensions: [{ key: 'e', name: 'Wasserrettung' }] }] }
    const lines = describeOrigin({ ...emptyMission('fire'), unlock: { buildings: { wache: 2 }, extensions: ['e'] }, locationTypes: ['SCHOOL'] }, choices)
    expect(lines).toEqual([{ label: 'Entsteht bei', text: '2× Feuerwache' }, { label: 'Mit Erweiterung', text: 'Wasserrettung' }, { label: 'Orte', text: 'Schule' }, { label: 'Häufigkeit', text: '15' }])
    const any = describeOrigin({ ...emptyMission('fire'), unlock: { anyBuildings: ['wache', 'ov'] } }, choices)
    expect(any[0]).toEqual({ label: 'Entsteht bei', text: 'Feuerwache oder ov' })
  })
})
