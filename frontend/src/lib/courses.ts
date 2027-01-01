import { formatClock } from './format'
import { restockText } from './restock'
import { usefulAt } from './staff'
import type { Building, BuildingType, Course, GlobalPlan, Member, Training, Vehicle, VehicleType } from './types'

/** So lange können andere noch dazukommen, 0 = der Unterricht beginnt sofort. */
export const WAITS = [
  { minutes: 0, label: 'sofort' },
  { minutes: 15, label: 'in 15 Minuten' },
  { minutes: 30, label: 'in 30 Minuten' },
  { minutes: 60, label: 'in 1 Stunde' },
  { minutes: 120, label: 'in 2 Stunden' },
  { minutes: 240, label: 'in 4 Stunden' },
  { minutes: 480, label: 'in 8 Stunden' },
  { minutes: 720, label: 'in 12 Stunden' },
  { minutes: 1440, label: 'in 1 Tag' },
] as const

const LONGEST_SECONDS = 12 * 3600

/** Der Unterricht hat noch nicht begonnen. */
export const isOpen = (course: Pick<Course, 'startsAt'>, now: number) => new Date(course.startsAt).getTime() > now

/** Unterrichtszeit in Sekunden, wie der Server sie rechnet: nie länger als 12 Stunden. */
export const courseSeconds = (training: Training, factor: number, boost: number) =>
  Math.min(LONGEST_SECONDS, Math.max(1, (training.durationMinutes * 60 * factor) / boost))

/** Ausbildungen, die dieser Person vor dem Lehrgang noch fehlen. */
export const missingFor = (training: Training, member: Pick<Member, 'trainings'>) =>
  training.requires.filter((key) => !member.trainings.includes(key))

/** Eigene Leute in einem Lehrgang. */
export const ownIn = (course: Pick<Course, 'id'>, members: Member[]) =>
  members.filter((m) => m.courseId === course.id)

/** Steht auf der Wache, einsatzbereit oder nicht. */
export const isHome = (vehicle: Pick<Vehicle, 'status' | 'schoolTrip' | 'stagingId'> | undefined) =>
  !!vehicle && (vehicle.status === 2 || vehicle.status === 6) && !vehicle.schoolTrip && !vehicle.stagingId

/** Im Lehrgang oder mit einem Fahrzeug dorthin oder von dort unterwegs. */
export const isAway = (member: Pick<Member, 'course' | 'tripVehicleId'>) => !!member.course || !!member.tripVehicleId

/** Was ein Fahrzeug gerade für einen Lehrgang oder beim Verlegen von Personal tut, auf dem Heimweg auch nach dem Umrüsten. Leer, wenn es damit nichts zu tun hat. */
export function tripText(vehicle: Pick<Vehicle, 'schoolTrip' | 'courseId' | 'arriveAt' | 'movingTo' | 'restock'>): string {
  if (!vehicle.schoolTrip) return ''
  if (vehicle.restock?.work.includes('REPAIR')) return restockText(vehicle)
  if (vehicle.movingTo) return vehicle.arriveAt ? `Bringt Personal zu einer anderen Wache, Ankunft um ${formatClock(vehicle.arriveAt)}` : 'Bringt Personal zu einer anderen Wache'
  if (!vehicle.courseId) return vehicle.arriveAt ? `Auf dem Heimweg, zurück um ${formatClock(vehicle.arriveAt)}` : 'Auf dem Heimweg'
  return vehicle.arriveAt ? `Fährt Teilnehmer zur Schule, Ankunft um ${formatClock(vehicle.arriveAt)}` : 'Wartet an der Schule auf das Ende des Lehrgangs'
}

/** Gebäudetypen, deren Lehrgänge es in dieser Schule gibt, der eigene zuerst. */
export const schoolKeys = (type: BuildingType | undefined, extensions: string[]) =>
  type ? [type.key, ...type.extensions.filter((e) => e.teaches && extensions.includes(e.key)).map((e) => e.teaches!)] : []

/** Lehrgänge dieser Schulen, zuerst die eigenen der ersten Schule. */
export function taughtAt<T extends Pick<Training, 'school' | 'alsoAt'>>(trainings: T[], keys: string[]): T[] {
  const rank = (t: T) => keys.includes(t.school) ? keys.indexOf(t.school) : t.alsoAt.some((s) => keys.includes(s)) ? keys.length : -1
  return trainings.filter((t) => rank(t) >= 0).sort((a, b) => rank(a) - rank(b))
}

/** Eine Feuerwehrschule heißt mit der Erweiterung „Feuerwehr- und Katastrophenschutzschule“. */
export function schoolTitle(type: BuildingType, extensions: string[], types: BuildingType[]): string {
  const names = schoolKeys(type, extensions).map((key) => types.find((t) => t.key === key)?.name).filter((n): n is string => !!n)
  if (names.length < 2) return type.name
  const last = names.pop()!
  return `${names.map((n) => n.replace(/schule$/, '-')).join(', ')} und ${last}`
}

/** Was an der Auswahl der Fahrzeuge einer Wache noch fehlt. Leer, wenn alle einen Platz haben und keines leer fährt. */
export function carrierProblem(people: Pick<Member, 'vehicleId'>[], carriers: Vehicle[], types: Map<number, VehicleType>): string {
  const seats = (v: Vehicle) => types.get(v.typeId)?.maxCrew ?? 0
  const free = people.length - carriers.reduce((sum, v) => sum + seats(v), 0)
  if (free > 0) {
    const places = `${free} ${free === 1 ? 'Person braucht' : 'Personen brauchen'}`
    return carriers.length ? `${places} noch einen Platz in einem weiteren Fahrzeug.` : `${places} ein Fahrzeug zur Schule.`
  }
  if (carriers.length > people.length || carriers.some((v) => people.length <= carriers.reduce((sum, o) => sum + (o === v ? 0 : seats(o)), 0) && carriers.length > 1)) {
    return 'So viele Fahrzeuge sind nicht nötig, eines würde leer fahren.'
  }
  return ''
}

/** Lehrgang, der gleich im Anschluss an derselben Schule möglich ist. `price` gilt je Person. */
export interface FollowOffer { training: Training; price: number; seats?: number }
/** So geht die Wahl an den Server. `followUpPrice` ist der angezeigte Preis, teurer wird es dann nicht. */
export interface Follow { followUp?: string; followUpPrice?: number }
export const toFollow = (offer?: FollowOffer): Follow => (offer ? { followUp: offer.training.key, followUpPrice: offer.price } : {})

/** Was eine Schule als Folgelehrgang anbietet. `fee` ist die Gebühr eines anderen Mitglieds. */
export const followsAt = (school: Pick<Building, 'typeId' | 'extensions'>, type: BuildingType | undefined, trainings: Training[], fee = 0): FollowOffer[] =>
  taughtAt(trainings.filter((t) => t.active), schoolKeys(type, school.extensions)).map((training) => ({ training, price: training.cost + fee }))

/** Folgelehrgänge einer globalen Schule: alles aus ihrem Plan, je Lehrgang der günstigste. */
export function followsIn(plans: Pick<GlobalPlan, 'id' | 'training' | 'price' | 'seats'>[], trainings: Training[]): FollowOffer[] {
  return trainings.flatMap((training) => {
    const plan = plans.filter((p) => p.training === training.key).sort((a, b) => a.price - b.price || (a.id ?? 0) - (b.id ?? 0))[0]
    return plan ? [{ training, price: plan.price, seats: plan.seats }] : []
  })
}

/** Kann diese Person nach `running` gleich mit `next` weitermachen? */
export function canFollow(member: Pick<Member, 'trainings'>, running: Training, next: Training, station: BuildingType | undefined, types: Pick<VehicleType, 'allowedBuildings' | 'requiredTrainings'>[], all: Training[]): boolean {
  return next.key !== running.key && !member.trainings.includes(next.key)
    && missingFor(next, member).every((key) => key === running.key) && usefulAt(next, station, types, all)
}
