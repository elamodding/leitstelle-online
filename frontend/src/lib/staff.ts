import type { Member, Training, Vehicle, VehicleType } from './types'

export const trainingName = (key: string, trainings: Training[]) => trainings.find((t) => t.key === key)?.name ?? key

/** Pflichtausbildungen eines Fahrzeugtyps, z. B. „1 Notarzt“. */
export const requiredText = (type: VehicleType, trainings: Training[]) =>
  type.requiredTrainings.map((n) => `${n.count} ${trainingName(n.key, trainings)}`).join(', ')

/** Warum ein Fahrzeug mit dieser Besatzung nicht ausrücken kann. Leer, wenn es das kann. */
export function crewProblem(crew: number, present: Record<string, number>, type: VehicleType, trainings: Training[]): string {
  const parts: string[] = []
  if (crew < 1) parts.push('Keine Besatzung')
  const missing = type.requiredTrainings
    .filter((n) => (present[n.key] ?? 0) < n.count)
    .map((n) => `${n.count - (present[n.key] ?? 0)} ${trainingName(n.key, trainings)}`)
  if (missing.length) parts.push(`Fehlende Ausbildungen: ${missing.join(', ')}`)
  return parts.join(' · ')
}

/** Rückt mit weniger Leuten aus als vorgesehen. Bei Einsätzen fehlen sie dann. */
export const understaffed = (crew: number, type: VehicleType) =>
  crew > 0 && crew < type.minCrew ? `Unterbesetzt: ${crew} statt mindestens ${type.minCrew} Kräfte` : ''

/** Ausbildung zum Atemschutzgeräteträger. */
export const BREATHING = 'agt'
export const crewText = (vehicle: Vehicle) =>
  vehicle.trainings[BREATHING] ? `${vehicle.crew}, ${vehicle.trainings[BREATHING]} AGT` : String(vehicle.crew)

/** Steht auf der Wache und könnte noch Leute gebrauchen. */
export const wantsCrew = (vehicle: Vehicle, type: VehicleType | undefined) =>
  !vehicle.outOfService && (vehicle.status === 6 || (vehicle.status === 2 && vehicle.crew < (type?.minCrew ?? 0)))

export function notReadyReason(vehicle: Vehicle, type: VehicleType | undefined, trainings: Training[]): string {
  if (vehicle.status !== 6 || !type) return ''
  return vehicle.outOfService ? 'Außer Dienst' : crewProblem(vehicle.crew, vehicle.trainings, type, trainings)
}

export function countTrainings(members: Member[]): Record<string, number> {
  const result: Record<string, number> = {}
  for (const key of members.flatMap((m) => m.trainings)) result[key] = (result[key] ?? 0) + 1
  return result
}
