/** Stellt aus den fehlenden Ausbildungen aller Wachen fertige Anmeldungen für Lehrgänge zusammen. */
import { isAway, isHome, isOpen, missingFor, schoolKeys, taughtAt } from './courses'
import { trainingName } from './staff'
import type { Gap, StationNeed } from './staffing'
import type { Building, BuildingType, GlobalSchool, Member, School, Training, Vehicle, VehicleType } from './types'

/** Ein Ort mit freien Plätzen. Je Eintrag in `rooms` ein Lehrgang, bei globalen Schulen ein fester Termin. */
export interface Offer {
  key: string
  schoolId: number
  name: string
  kind: 'own' | 'member' | 'global'
  price: number
  /** Gebühr eines anderen Mitglieds, im Preis schon enthalten. */
  fee?: number
  rooms: { seats: number; courseId?: number; startsAt?: string }[]
}
/** Die Leute einer Wache in einem Lehrgang und die Fahrzeuge, die sie hinbringen. */
export interface Group { station: StationNeed; people: Member[]; carriers: Vehicle[] }
export interface CourseBatch { offer: Offer; room: Offer['rooms'][number]; groups: Group[] }
export interface CoursePlan {
  training: Training
  offers: Offer[]
  offer?: Offer
  courses: CourseBatch[]
  people: number
  cost: number
  /** Warum an einer Wache noch jemand fehlt. */
  open: { station: StationNeed; missing: number; reason: string }[]
}
export interface PlanData {
  members: Member[]
  vehicles: Iterable<Vehicle>
  vehicleType: (id: number) => VehicleType | undefined
  trainings: Training[]
  offers: (training: Training) => Offer[]
}
export interface PlanChoice {
  /** Gewählte Schule je Lehrgang, sonst die günstigste mit genug Platz. */
  school: Record<string, string>
  /** Abgewählt, als `Lehrgang` oder `Lehrgang|Wache`. */
  off: Set<string>
}

/** Wo dieser Lehrgang gerade noch Platz hat, die günstigsten Schulen zuerst. */
export function offersFor(training: Training, schools: { own: Building[]; members: School[]; global: GlobalSchool[] }, type: (id: number) => BuildingType | undefined, now: number): Offer[] {
  const teaches = (s: Building | School) => taughtAt([training], schoolKeys(type(s.typeId), s.extensions)).length > 0
  const rooms = (free: number, seats: number) => Array.from({ length: Math.max(0, free) }, () => ({ seats }))
  const own = schools.own.filter(teaches).map((s): Offer => ({
    key: `s${s.id}`, schoolId: s.id, name: s.name, kind: 'own', price: training.cost, rooms: rooms(s.classrooms - s.courses.length, s.seats),
  }))
  const members = schools.members.filter(teaches).map((s): Offer => ({
    key: `s${s.id}`, schoolId: s.id, name: `${s.name} von ${s.owner}`, kind: 'member', price: training.cost + s.courseFee, fee: s.courseFee,
    rooms: rooms(Math.min(s.classrooms - s.courses.length, s.sharedRooms - s.courses.filter((c) => c.userId !== s.userId).length), s.seats),
  }))
  const global = schools.global.filter((s) => s.active).flatMap((s): Offer[] => {
    const open = s.courses.filter((c) => c.training === training.key && isOpen(c, now) && c.participants < c.seats).sort((a, b) => a.startsAt.localeCompare(b.startsAt))
    return open.length ? [{
      key: `g${s.id}`, schoolId: s.id, name: s.name, kind: 'global', price: Math.max(...open.map((c) => c.price)),
      rooms: open.map((c) => ({ seats: c.seats - c.participants, courseId: c.id, startsAt: c.startsAt })),
    }] : []
  })
  return [...own, ...members, ...global].filter((o) => o.rooms.length).sort((a, b) => a.price - b.price || b.rooms.length - a.rooms.length)
}

/** So wenige Fahrzeuge wie möglich, zuerst eines, das gerade so reicht. Fehlen Plätze, fahren alle, die es gibt. */
export function carriersFor(people: Member[], parked: Vehicle[], seats: (v: Vehicle) => number): Vehicle[] {
  const aboard = (v: Vehicle) => people.filter((m) => m.vehicleId === v.id).length
  const usable = parked.filter((v) => seats(v) > 0)
  const single = usable.filter((v) => seats(v) >= people.length).sort((a, b) => Number(!!b.reserve) - Number(!!a.reserve) || aboard(b) - aboard(a) || seats(a) - seats(b) || a.id - b.id)[0]
  if (single) return [single]
  const chosen: Vehicle[] = []
  let left = people.length
  for (const v of [...usable].sort((a, b) => seats(b) - seats(a) || a.id - b.id)) {
    if (left <= 0) break
    chosen.push(v)
    left -= seats(v)
  }
  return chosen
}

/** Mehr nimmt der Server je Anmeldung nicht an. */
const PEOPLE = 200
const CARRIERS = 20
const carriersIn = (groups: Group[]) => groups.reduce((n, g) => n + g.carriers.length, 0)

/** Teilt die Fahrten zu einem Termin in Anmeldungen auf, die der Server annimmt. */
export function tripsOf(course: CourseBatch): Group[][] {
  const trips: Group[][] = []
  for (const group of course.groups) {
    const last = trips.at(-1)
    if (last && carriersIn(last) + group.carriers.length <= CARRIERS && last.reduce((n, g) => n + g.people.length, group.people.length) <= PEOPLE) last.push(group)
    else trips.push([group])
  }
  return trips
}

const lack = (gap: Gap) => Math.max(0, gap.missing - gap.learning)

/** Lehrgänge, die an diesen Wachen fehlen und in denen noch niemand dafür sitzt. */
export function neededTrainings(stations: StationNeed[], trainings: Training[]): Training[] {
  const sum = (t: Training) => stations.reduce((n, s) => n + s.gaps.filter((g) => g.key === t.key).reduce((k, g) => k + lack(g), 0), 0)
  return trainings.filter((t) => t.active && sum(t) > 0).sort((a, b) => sum(b) - sum(a) || a.name.localeCompare(b.name, 'de'))
}

/**
 * Verteilt die Leute aller Wachen auf freie Lehrsäle. Niemand sitzt in zwei Lehrgängen, kein Fahrzeug fährt zu zwei Schulen,
 * und die Leute einer Wache bleiben je Lehrgang zusammen.
 */
export function planCourses(stations: StationNeed[], trainings: Training[], data: PlanData, choice: PlanChoice): CoursePlan[] {
  const busy = new Set<number>()
  const gone = new Set<number>()
  /** Belegte Lehrsäle je Schule: Alle Lehrgänge teilen sie sich. */
  const taken = new Map<string, number>()
  const vehicles = new Map([...data.vehicles].map((v) => [v.id, v]))
  const parked = new Map<number, Vehicle[]>()
  for (const v of vehicles.values()) if (isHome(v) && !v.outOfService && !v.refitUntil) parked.set(v.buildingId, [...(parked.get(v.buildingId) ?? []), v])
  const people = new Map<number, Member[]>()
  for (const m of data.members) people.set(m.buildingId, [...(people.get(m.buildingId) ?? []), m])
  const seats = (v: Vehicle) => data.vehicleType(v.typeId)?.maxCrew ?? 0

  return trainings.map((training): CoursePlan => {
    const wanted = stations.flatMap((station) => {
      const gap = station.gaps.find((g) => g.key === training.key)
      return gap && lack(gap) ? [{ station, count: lack(gap) }] : []
    })
    const offers = data.offers(training).map((o) => ({ ...o, rooms: o.kind === 'global' ? o.rooms : o.rooms.slice(taken.get(o.key) ?? 0) })).filter((o) => o.rooms.length)
    const total = wanted.reduce((n, w) => n + (choice.off.has(`${training.key}|${w.station.id}`) ? 0 : w.count), 0)
    const space = (o: Offer) => o.rooms.reduce((n, r) => n + r.seats, 0)
    const offer = offers.find((o) => o.key === choice.school[training.key]) ?? offers.find((o) => space(o) >= total) ?? [...offers].sort((a, b) => space(b) - space(a))[0]
    const plan: CoursePlan = { training, offers, offer, courses: [], people: 0, cost: 0, open: [] }
    if (choice.off.has(training.key)) return plan

    for (const { station, count } of wanted) {
      if (choice.off.has(`${training.key}|${station.id}`)) continue
      const without = (people.get(station.id) ?? []).filter((m) => !m.trainings.includes(training.key) && m.course !== training.key)
      const present = without.filter((m) => {
        const vehicle = vehicles.get(m.vehicleId ?? 0)
        return !isAway(m) && !busy.has(m.id) && (!vehicle || isHome(vehicle))
      })
      const short = new Map(station.vehicles.map((v) => [v.id, v.gaps.find((g) => g.key === training.key)?.missing ?? 0]))
      // Zuerst die Besatzung des Fahrzeugs, dem die Ausbildung fehlt, dann freie Leute. Wer schon viel kann, bleibt eher da.
      const rank = (m: Member) => (short.get(m.vehicleId ?? 0) ? 0 : m.vehicleId ? 2 : 1)
      const able = present.filter((m) => !missingFor(training, m).length).sort((a, b) => rank(a) - rank(b) || a.trainings.length - b.trainings.length || a.id - b.id)
      const first: Member[] = []
      const rest: Member[] = []
      for (const m of able) {
        const need = short.get(m.vehicleId ?? 0) ?? 0
        if (need > 0) short.set(m.vehicleId!, need - 1)
        ;(need > 0 ? first : rest).push(m)
      }
      let chosen = [...first, ...rest.sort((a, b) => Number(!!a.vehicleId) - Number(!!b.vehicleId))].slice(0, count)
      let reason = present.length > able.length ? `braucht vorher: ${training.requires.map((k) => trainingName(k, data.trainings)).join(', ')}`
        : without.length > present.length ? 'die übrigen Leute sind gerade unterwegs oder in einem Lehrgang' : 'es gibt niemanden mehr, der noch lernen kann'
      const free = (parked.get(station.id) ?? []).filter((v) => !gone.has(v.id))
      const places = free.reduce((n, v) => n + seats(v), 0)
      if (chosen.length > places) {
        chosen = chosen.slice(0, places)
        reason = 'es steht kein Fahrzeug mit genug Plätzen für die Fahrt bereit'
      }
      const most = Math.min(PEOPLE, carriersFor(chosen, free, seats).slice(0, CARRIERS).reduce((n, v) => n + seats(v), 0))
      if (chosen.length > most) {
        chosen = chosen.slice(0, most)
        reason = 'mehr Leute gehen auf einmal nicht, starte danach noch einmal'
      }
      if (chosen.length) {
        const cars = carriersFor(chosen, free, seats).length
        // Ein Lehrgang an einer Schule ist eine einzige Anmeldung, bei festen Terminen sind mehrere möglich.
        const fits = (c: CourseBatch) => !!c.room.courseId || carriersIn(c.groups) + cars <= CARRIERS
        const used = (c: CourseBatch) => c.groups.reduce((n, g) => n + g.people.length, 0)
        let batch = plan.courses.find((c) => fits(c) && c.room.seats - used(c) >= chosen.length)
        const room = batch ? undefined : offer?.rooms[plan.courses.length]
        if (!batch && room) plan.courses.push(batch = { offer: offer!, room, groups: [] })
        batch ??= plan.courses.filter(fits).sort((a, b) => (b.room.seats - used(b)) - (a.room.seats - used(a)))[0]
        const left = batch ? batch.room.seats - used(batch) : 0
        if (chosen.length > left) {
          chosen = chosen.slice(0, left)
          reason = offer ? 'die Schule hat keinen Platz mehr' : 'keine Schule hat dafür gerade Platz'
        }
        if (batch && chosen.length) {
          const carriers = carriersFor(chosen, free, seats)
          batch.groups.push({ station, people: chosen, carriers })
          for (const m of chosen) busy.add(m.id)
          for (const v of carriers) gone.add(v.id)
        }
      }
      plan.people += chosen.length
      if (chosen.length < count) plan.open.push({ station, missing: count - chosen.length, reason })
    }
    if (offer && offer.kind !== 'global') taken.set(offer.key, (taken.get(offer.key) ?? 0) + plan.courses.length)
    plan.cost = plan.people * (offer?.price ?? 0)
    return plan
  })
}
