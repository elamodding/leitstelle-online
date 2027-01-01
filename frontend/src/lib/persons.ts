import type { Mission, Person, PersonKind, Severity, TransportDestination, Vehicle } from './types'

const AT_SCENE = new Set<Person['state']>(['WAITING', 'TREATING', 'READY'])
/** Kurznamen der Fahrzeuge, die Personen versorgen. Unbekannte Funktionen erscheinen mit ihrem Schlüssel. */
const ROLE_LABEL: Record<string, string> = { FUSTW: 'FuStW' }
export const DOCTOR = 'NEF'

export const SEVERITY: Record<Severity, string> = { 1: 'Rot', 2: 'Gelb', 3: 'Grün' }
export const SEVERITY_TEXT: Record<Severity, string> = { 1: 'schwer, sofort behandeln', 2: 'dringend', 3: 'leicht' }

/** Was der Spieler für diese Person jetzt noch festlegen kann. */
export const openDecisions = (person: Person): number =>
  person.state !== 'TREATING' ? 0
    : [person.condition && !person.measures, person.condition && person.needsTransport && !person.course, person.needsTransport && !person.targetId].filter(Boolean).length

/** Alter für die Anzeige, bei Kindern und Jugendlichen mit dem Wort davor. */
export const ageText = (age?: number) => (age === undefined || age === null ? ''
  : age < 1 ? 'Baby' : `${age < 14 ? 'Kind, ' : age < 18 ? 'Jugendlich, ' : ''}${age} ${age === 1 ? 'Jahr' : 'Jahre'}`)

export const isAtScene = (person: Person) => AT_SCENE.has(person.state)
export const personsAtScene = (mission: Mission, kind?: PersonKind) =>
  mission.persons.filter((p) => isAtScene(p) && (!kind || p.kind === kind))

export const usable = (d: TransportDestination) => d.free > 0 && d.seconds !== undefined

/** Fortschritt der Versorgung von 0 bis 1. */
export function treatmentProgress(person: Person, now: number): number {
  if (!isAtScene(person) || person.state === 'READY') return 1
  const remaining = person.treatedUntil ? new Date(person.treatedUntil).getTime() - now : person.remainingMs
  return Math.min(1, Math.max(0, 1 - remaining / person.treatmentMs))
}

/** Könnte der Rettungswagen mit diesem Patienten schon losfahren und dem Notarzt entgegenkommen? Ob es Zeit spart, steht in der Akte. */
export function mayMeetDoctor(person: Person, persons: Person[], doctorOnSite: boolean, doctors: Vehicle[], leastSeconds: number, now: number) {
  const others = persons.filter((p) => p.id !== person.id && isAtScene(p))
  const coming = doctors.filter((v) => v.status === 3 && !v.doctorDue && v.arriveAt).map((v) => new Date(v.arriveAt!).getTime()).sort((a, b) => a - b)
    .slice(others.filter((p) => p.rendezvous).length)
  // Auf den einzigen Notarzt wartet vielleicht noch jemand.
  const enough = coming.length > 1 || !others.some((p) => p.needsDoctor && !p.rendezvous && p.state !== 'READY' && p.remainingMs > 0)
  return leastSeconds > 0 && enough && !doctorOnSite && coming.length > 0 && coming[0]! - now >= leastSeconds * 1000
    && person.state === 'WAITING' && person.assessed && person.needsDoctor && person.needsTransport && !person.rendezvous && person.remainingMs > 0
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
      return person.rendezvous ? 'Wird versorgt, dann Rendezvous' : person.targetId ? 'Ziel angemeldet' : patient ? 'Wird versorgt' : 'Wird festgenommen'
    case 'READY':
      return person.targetId ? 'Fährt gleich los' : 'Wartet auf Transportziel'
    case 'TRANSPORT':
      return 'Transport läuft'
    case 'HANDOVER':
      return 'Wird übergeben'
    default:
      return person.postId && person.state === 'ADMITTED' ? 'Auf dem Behandlungsplatz' : person.buildingId ? (patient ? 'Im Krankenhaus' : 'In Gewahrsam') : 'Vor Ort versorgt'
  }
}
