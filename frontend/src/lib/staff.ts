import { isHome, tripText } from './courses'
import { offDutyText } from './duty'
import { formatClock } from './format'
import { refitState } from './refit'
import { restockText } from './restock'
import type { BuildingType, Member, Training, Vehicle, VehicleType } from './types'

export const trainingName = (key: string, trainings: Training[]) => trainings.find((t) => t.key === key)?.name ?? key

/** Pflichtausbildungen eines Fahrzeugtyps oder einer Ausrüstung, z. B. „1 Notarzt“. */
export const requiredText = (type: Pick<VehicleType, 'requiredTrainings'>, trainings: Training[]) =>
  type.requiredTrainings.map((n) => `${n.count} ${trainingName(n.key, trainings)}`).join(', ')

/** Warum ein Fahrzeug mit dieser Besatzung nicht ausrücken kann. Leer, wenn es das kann. */
export function crewProblem(crew: number, present: Record<string, number>, type: VehicleType, trainings: Training[], pickup = false): string {
  const parts: string[] = []
  if (crew < 1) parts.push('Keine Besatzung')
  const missing = needs(type, present, pickup)
    .filter((n) => (present[n.key] ?? 0) < n.count)
    .map((n) => `${n.count - (present[n.key] ?? 0)} ${trainingName(n.key, trainings)}`)
  if (missing.length) parts.push(`Fehlende Ausbildungen: ${missing.join(', ')}`)
  if (pickup && canPickUpDoctor(type) && crew >= type.maxCrew && !present[DOCTOR]) parts.push('Für den Notarzt muss ein Platz frei bleiben')
  return parts.join(' · ')
}

const DOCTOR = 'notarzt'
/** Holt der Spieler den Notarzt im Krankenhaus ab, genügt bis dahin ein Notfallsanitäter. */
export const needs = (type: VehicleType, present: Record<string, number>, pickup: boolean) => type.requiredTrainings
  .map((n) => (pickup && n.key === DOCTOR && !present[DOCTOR] ? { key: 'notfallsanitaeter', count: 1 } : n))
/** Braucht einen Notarzt und kann ihn unterwegs aufnehmen. */
export const canPickUpDoctor = (type: VehicleType) => !type.capabilities.air && type.requiredTrainings.some((n) => n.key === DOCTOR)

/** Rückt mit weniger Leuten aus als vorgesehen. Bei Einsätzen fehlen sie dann. */
export const understaffed = (crew: number, type: VehicleType) =>
  crew > 0 && crew < type.minCrew ? `Unterbesetzt: ${crew} statt mindestens ${type.minCrew} Kräfte` : ''

/** Fehlt zum Ausrücken oder für die Mindeststärke noch jemand? Der Platz eines Notarztes, der unterwegs zusteigt, bleibt leer. */
export const lacksCrew = (vehicle: Vehicle, type: VehicleType | undefined, trainings: Training[]) =>
  !!type && (vehicle.crew < type.minCrew - (vehicle.doctorPickup && canPickUpDoctor(type) && !vehicle.trainings[DOCTOR] ? 1 : 0) || !!crewProblem(vehicle.crew, vehicle.trainings, type, trainings, vehicle.doctorPickup))

/** Ausbildung zum Atemschutzgeräteträger. */
export const BREATHING = 'agt'
const LEADER = 'zugfuehrer'

/** Sitzt auf diesem Einsatzleitwagen ein Zugführer, der den Einsatz führen kann? */
export const isLed = (vehicle: Pick<Vehicle, 'trainings'>, type: Pick<VehicleType, 'capabilities'> | undefined) =>
  !!vehicle.trainings[LEADER] && !!type?.capabilities.roles?.some((r) => r === 'ELW1' || r === 'ELW2')
export const crewText = (vehicle: Vehicle) =>
  vehicle.trainings[BREATHING] ? `${vehicle.crew}, ${vehicle.trainings[BREATHING]} AGT` : String(vehicle.crew)

/** Steht auf der Wache und könnte noch Leute gebrauchen. */
export const wantsCrew = (vehicle: Vehicle, type: VehicleType | undefined) =>
  isHome(vehicle) && !vehicle.outOfService && !vehicle.restock?.until && ((vehicle.status === 6 && !vehicle.offDuty)
    || ((vehicle.status === 2 || vehicle.status === 6) && vehicle.crew < (type?.minCrew ?? 0)))

/** Mindestzahl an AGT bei einer Freiwilligen Feuerwehr. Neben den Pflichtausbildungen muss dafür Platz sein. */
export const breathingNeed = (type: VehicleType, minimum: number) => {
  const others = type.requiredTrainings.reduce((sum, n) => sum + (n.key === BREATHING ? 0 : n.count), 0)
  return type.org === 'fire' ? Math.min(minimum, Math.max(0, type.maxCrew - others)) : 0
}

/** @param minimum nötige AGT, nur bei Fahrzeugen einer Freiwilligen Feuerwehr */
export function notReadyReason(vehicle: Vehicle, type: VehicleType | undefined, trainings: Training[], minimum = 0): string {
  if (vehicle.status !== 6 || !type) return ''
  if (vehicle.refitUntil) return refitState(vehicle)
  if (vehicle.schoolTrip) return tripText(vehicle)
  if (vehicle.restock?.until) return restockText(vehicle)
  if (vehicle.outOfService) return 'Außer Dienst'
  if (vehicle.offDuty) return offDutyText(vehicle)
  const problem = crewProblem(vehicle.crew, vehicle.trainings, type, trainings, vehicle.doctorPickup)
  if (problem) return problem
  if ((vehicle.trainings[BREATHING] ?? 0) < breathingNeed(type, minimum)) {
    return `Auf der Wache gibt es keine ${breathingNeed(type, minimum)} AGT`
  }
  return vehicle.unavailableUntil
    ? `Keine Besatzung gefunden, wieder bereit um ${formatClock(vehicle.unavailableUntil)}` : ''
}

export function countTrainings(members: Member[]): Record<string, number> {
  const result: Record<string, number> = {}
  for (const key of members.flatMap((m) => m.trainings)) result[key] = (result[key] ?? 0) + 1
  return result
}

/** Kann Personal dieser Wache den Lehrgang brauchen? Auch für Fahrzeuge anderer Organisationen, die dort stehen dürfen, und als Voraussetzung dafür. */
export const usefulAt = (training: Training, station: BuildingType | undefined, types: Pick<VehicleType, 'allowedBuildings' | 'requiredTrainings'>[], all: Training[] = []): boolean =>
  !!station && (station.org === training.org
    || types.some((t) => t.allowedBuildings.includes(station.key) && t.requiredTrainings.some((n) => n.key === training.key))
    || all.some((t) => t.requires.includes(training.key) && usefulAt(t, station, types, all)))
