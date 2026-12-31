import { describe, expect, it } from 'vitest'
import { rightsByArea, setArea, switchRight } from '@/admin/permissions'
import type { PermissionInfo } from '@/admin/types'

const right = (key: string, area: string, needs?: string) => ({ key, area, needs, label: key, hint: '' }) as PermissionInfo
const all = [
  right('DASHBOARD', 'Überblick'), right('AUDIT', 'Überblick'),
  right('LIVE_VIEW', 'Live-Leitstand'), right('LIVE_CREATE', 'Live-Leitstand', 'LIVE_VIEW'), right('LIVE_FINISH', 'Live-Leitstand', 'LIVE_VIEW'),
]

describe('Rechte eines Teamrangs', () => {
  it('ordnet nach Bereichen und kennt das Recht zum Ansehen', () => {
    const [overview, live] = rightsByArea(all)
    expect([overview!.area, overview!.view]).toEqual(['Überblick', []])
    expect([live!.area, live!.list.length, live!.view]).toEqual(['Live-Leitstand', 3, ['LIVE_VIEW']])
  })
  it('nimmt das Ansehen mit dazu und mit ihm das Ändern weg', () => {
    const on = switchRight(['AUDIT'], all, all[3]!, true)
    expect(on).toEqual(['AUDIT', 'LIVE_CREATE', 'LIVE_VIEW'])
    expect(switchRight(on, all, all[3]!, false)).toEqual(['AUDIT', 'LIVE_VIEW'])
    expect(switchRight(on, all, all[2]!, false)).toEqual(['AUDIT'])
  })
  it('setzt einen Bereich, ohne die anderen anzufassen', () => {
    const [, live] = rightsByArea(all)
    expect(setArea(['AUDIT', 'LIVE_FINISH'], live!.list, live!.view)).toEqual(['AUDIT', 'LIVE_VIEW'])
    expect(setArea(['AUDIT', 'LIVE_VIEW'], live!.list, [])).toEqual(['AUDIT'])
  })
})
