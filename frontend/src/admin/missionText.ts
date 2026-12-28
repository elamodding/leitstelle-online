/** Lesbare Fassung eines Einsatzes für die Vorschau, ohne DOM. */
import { formatDuration, formatNumber } from '@/lib/format'
import type { MissionChoices } from '@/lib/missionChoices'
import { PLACE_GROUPS } from '@/lib/places'
import { WEATHER_LABEL } from '@/lib/weather'
import { ORG_LABEL } from './content-labels'
import type { MissionContent, Requirement } from './types'

export interface PreviewLine {
  label: string
  text: string
}

const percent = (value: number) => `${formatNumber(Math.round(value * 1000) / 10)} %`

function requirement(r: Requirement, choices?: MissionChoices): string {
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

const requirements = (list: Requirement[] | undefined, choices?: MissionChoices) =>
  list?.map((r) => requirement(r, choices)).join(', ') || 'keine'

export function describeMission(mission: MissionContent, choices?: MissionChoices): PreviewLine[] {
  const lines: PreviewLine[] = [
    { label: 'Stichwort', text: mission.keyword || '–' },
    { label: 'Organisation', text: ORG_LABEL[mission.org] ?? '–' },
    { label: 'Meldebild', text: mission.description || '–' },
    { label: 'Anforderungen', text: requirements(mission.requirements, choices) },
    { label: 'Credits', text: formatNumber(mission.credits ?? 0) },
    { label: 'Dauer', text: formatDuration(mission.durationSeconds ?? 0) },
  ]
  for (const [label, group] of [['Patienten', mission.patients], ['Gefangene', mission.prisoners]] as const) {
    if (group?.max) lines.push({ label, text: `${group.min} bis ${group.max}, Wahrscheinlichkeit ${percent(group.probability)}, Versorgung ${formatDuration(group.treatmentSeconds ?? 0)}` })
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

const PROCEDURES = { CLOSURE: 'Bahnstrecke sperren', SEARCH: 'Suche', BOMB: 'Sperrkreis, Evakuierung, Entschärfung', CHASE: 'Verfolgung eines flüchtenden Wagens', GUARD: 'Absicherung, bindet Fahrzeuge oft für Stunden' }
const HELPERS = { TOW: 'Abschleppdienst', PSNV: 'Krisenintervention', CARE: 'Betreuungsdienst', BREATHING: 'Atemschutz-Nachschub' }

/** Alles Übrige: wo und wann der Einsatz entsteht, was der Anrufer sagt und wie er abläuft. */
export function describeOrigin(mission: MissionContent, choices?: MissionChoices): PreviewLine[] {
  const buildings = choices?.buildings ?? []
  const needed = Object.entries(mission.unlock?.buildings ?? {}).map(([key, count]) => `${count}× ${buildings.find((b) => b.key === key)?.name ?? key}`)
  const any = (mission.unlock?.anyBuildings ?? []).map((key) => buildings.find((b) => b.key === key)?.name ?? key)
  const extensions = (mission.unlock?.extensions ?? []).map((key) => buildings.flatMap((b) => b.extensions).find((e) => e.key === key)?.name ?? key)
  const places = PLACE_GROUPS.flatMap((g) => g.places).filter((p) => mission.locationTypes?.includes(p.key)).map((p) => p.name)
  const call = mission.call
  const care = mission.patients?.role && (choices?.roles.find((r) => r.key === mission.patients?.role)?.label ?? mission.patients.role)
  return [
    { label: 'Entsteht bei', text: [...needed, any.join(' oder ')].filter(Boolean).join(', ') || '–' },
    { label: 'Mit Erweiterung', text: extensions.join(' oder ') },
    { label: 'Ab Fahrzeugen', text: mission.unlock?.vehicles ? String(mission.unlock.vehicles) : '' },
    { label: 'Orte', text: places.join(', ') || '–' },
    { label: 'Nur bei', text: (mission.weather ?? []).map((w) => WEATHER_LABEL[w]).join(', ') },
    { label: 'Ablauf', text: mission.procedure ? PROCEDURES[mission.procedure] : '' },
    { label: 'Willkommen', text: (mission.extras ?? []).map((e) => HELPERS[e]).join(', ') },
    { label: 'Fachabteilungen', text: mission.patients?.max ? (mission.patients.departments ?? []).join(', ') : '' },
    { label: 'Versorgung', text: mission.patients?.max ? [care && `durch ${care}`, `Notarzt ${percent(mission.patients.doctorProbability ?? 0)}`, `Transport ${percent(mission.patients.transportProbability ?? 0)}`].filter(Boolean).join(', ') : '' },
    { label: 'Häufigkeit', text: String(mission.weight ?? '') },
    { label: 'Notruf', text: call ? [call.caller, `„${call.opening}“`, call.what, call.count, call.injuries].filter(Boolean).join(' · ') : '' },
    { label: 'Ähnlich klingt', text: (call?.similar ?? []).map((key) => choices?.templates.find((t) => t.key === key)?.keyword ?? key).join(', ') },
  ].filter((line) => line.text)
}
