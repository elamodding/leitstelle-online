import type { Mission, Person, PersonKind } from './types'

const AT_SCENE = new Set<Person['state']>(['WAITING', 'TREATING', 'READY'])
/** Kurznamen der Fahrzeuge, die Personen versorgen. Unbekannte Funktionen erscheinen mit ihrem Schlüssel. */
const ROLE_LABEL: Record<string, string> = { FUSTW: 'FuStW' }
export const DOCTOR = 'NEF'

export const isAtScene = (person: Person) => AT_SCENE.has(person.state)
export const personsAtScene = (mission: Mission, kind?: PersonKind) =>
  mission.persons.filter((p) => isAtScene(p) && (!kind || p.kind === kind))

/** Fortschritt der Versorgung von 0 bis 1. */
export function treatmentProgress(person: Person, now: number): number {
  if (!isAtScene(person) || person.state === 'READY') return 1
  const remaining = person.treatedUntil ? new Date(person.treatedUntil).getTime() - now : person.remainingMs
  return Math.min(1, Math.max(0, 1 - remaining / person.treatmentMs))
}

/** Beschreibt, was gerade geschieht oder fehlt, z. B. „Wir benötigen: RTW, NEF“. */
export function personStatus(person: Person, doctorOnSite: boolean, vehicleOnSite = false): string {
  const patient = person.kind === 'PATIENT'
  switch (person.state) {
    case 'WAITING': {
      const wanted = vehicleOnSite ? [] : [ROLE_LABEL[person.role] ?? person.role]
      if (person.needsDoctor && person.remainingMs > 0 && !doctorOnSite) wanted.push(DOCTOR)
      return wanted.length ? `Wir benötigen: ${wanted.join(', ')}` : 'Wartet auf Versorgung'
    }
    case 'TREATING':
      return patient ? 'Wird versorgt' : 'Wird festgenommen'
    case 'READY':
      return 'Wartet auf Transportziel'
    case 'TRANSPORT':
      return 'Transport läuft'
    case 'HANDOVER':
      return 'Wird übergeben'
    default:
      return person.buildingId ? (patient ? 'Im Krankenhaus' : 'In Gewahrsam') : 'Vor Ort versorgt'
  }
}
