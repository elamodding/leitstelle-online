/** Lesbare Fassung eines Einsatzes für die Vorschau, ohne DOM. */
import { formatDuration, formatNumber } from '@/lib/format'
import { ORG_LABEL } from './content'
import type { Choices, MissionContent, Requirement } from './types'

export interface PreviewLine {
  label: string
  text: string
}

const percent = (value: number) => `${formatNumber(Math.round(value * 1000) / 10)} %`

function requirement(r: Requirement, choices?: Choices): string {
  switch (r.type) {
    case 'vehicle': {
      const role = choices?.roles.find((x) => x.key === r.role)
      return `${r.count}× ${(r.count === 1 ? role?.label : role?.labelPlural) ?? r.role}`
    }
    case 'personnel':
      return `${r.count} Einsatzkräfte ${ORG_LABEL[r.org] ?? r.org}`
    case 'capability':
      return `${formatNumber(r.amount ?? 0)} ${r.label}`
    case 'training':
      return `${r.count}× Ausbildung ${choices?.trainings.find((t) => t.key === r.key)?.name ?? r.key}`
  }
}

const requirements = (list: Requirement[] | undefined, choices?: Choices) =>
  list?.map((r) => requirement(r, choices)).join(', ') || 'keine'

export function describeMission(mission: MissionContent, choices?: Choices): PreviewLine[] {
  const lines: PreviewLine[] = [
    { label: 'Stichwort', text: mission.keyword || '–' },
    { label: 'Organisation', text: ORG_LABEL[mission.org] ?? '–' },
    { label: 'Meldebild', text: mission.description || '–' },
    { label: 'Anforderungen', text: requirements(mission.requirements, choices) },
    { label: 'Credits', text: formatNumber(mission.credits ?? 0) },
    { label: 'Dauer', text: formatDuration(mission.durationSeconds ?? 0) },
  ]
  for (const [label, group] of [['Patienten', mission.patients], ['Gefangene', mission.prisoners]] as const) {
    if (group?.max) lines.push({ label, text: `${group.min} bis ${group.max}, Wahrscheinlichkeit ${percent(group.probability)}` })
  }
  for (const r of mission.reinforcements ?? []) {
    lines.push({
      label: 'Nachforderung',
      text: `${percent(r.probability)}: ${r.text} (${requirements(r.requirements, choices)}, +${formatNumber(r.credits ?? 0)} Credits)`,
    })
  }
  for (const e of mission.escalations ?? []) {
    const target = choices?.templates.find((t) => t.key === e.template)?.keyword ?? e.template
    lines.push({ label: 'Folgeeinsatz', text: `${percent(e.probability)} nach ${formatDuration(e.afterSeconds)}: ${target}` })
  }
  return lines
}
