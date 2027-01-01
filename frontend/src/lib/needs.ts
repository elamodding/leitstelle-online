import { formatNumber } from './format'
import { rolesFrom, usable } from './equipment'
import { DOCTOR, personsAtScene } from './persons'
import type { Capabilities, EquipmentType, Mission, RequirementStatus, Vehicle, VehicleType } from './types'

/** Nachschlagen im Katalog, meist direkt aus dem Spielstand. */
export interface Types {
  typeOf: (vehicle: Vehicle) => VehicleType | undefined
  equipmentType: ReadonlyMap<number, EquipmentType>
  /** So viele Leute sind auf einer ehrenamtlichen Wache. Ihre Fahrzeuge teilen sie sich. `undefined`: feste Besatzungen. */
  peopleAt?: (buildingId: number) => number | undefined
}

/** Stand einer Anforderung. Die vier Teile ergeben zusammen `required`. */
export interface NeedRow {
  need: RequirementStatus
  label: string
  required: number
  here: number
  coming: number
  /** Was die angehakten, noch nicht alarmierten Fahrzeuge davon abdecken. */
  chosen: number
  missing: number
}

const lack = (r: RequirementStatus) => Math.max(0, r.required - r.present)

/** Ausrüstung zählt nur, wenn die Besatzung sie bedienen kann. */
function loads(vehicle: Vehicle, { typeOf, equipmentType }: Types): Capabilities[] {
  const carried = vehicle.equipment.map((id) => equipmentType.get(id)).filter((e) => !!e)
  return [...[typeOf(vehicle)?.capabilities].filter((c) => !!c), ...carried.map((e) => (usable(e, vehicle) ? e.capabilities : { roles: rolesFrom(e, vehicle) }))]
}

/** Wie viel ein Fahrzeug zu einer Anforderung beiträgt. Rechnet wie der Server in `RequirementRules`. */
export function contribution(need: RequirementStatus, vehicle: Vehicle, types: Types): number {
  switch (need.type) {
    case 'vehicle': return loads(vehicle, types).some((c) => c.roles?.includes(need.key)) ? 1 : 0
    case 'personnel': return types.typeOf(vehicle)?.org === need.key ? vehicle.crew : 0
    case 'training': return vehicle.trainings[need.key] ?? 0
    default: return loads(vehicle, types).reduce((sum, c) => sum + (Number(c[need.key]) || 0), 0)
  }
}

/** Summe über mehrere Fahrzeuge. Leute einer ehrenamtlichen Wache fahren nur auf einem davon mit. */
function together(need: RequirementStatus, vehicles: Vehicle[], types: Types): number {
  if (need.type !== 'personnel' && need.type !== 'training') return vehicles.reduce((sum, v) => sum + contribution(need, v, types), 0)
  const stations = new Map<number, number>()
  let aboard = 0
  for (const v of vehicles) {
    // Wer schon unterwegs ist, hat seine Leute dabei.
    if (v.missionId) aboard += contribution(need, v, types)
    else stations.set(v.buildingId, (stations.get(v.buildingId) ?? 0) + contribution(need, v, types))
  }
  return [...stations].reduce((sum, [id, people]) => sum + Math.min(people, types.peopleAt?.(id) ?? Infinity), aboard)
}

/** Was für die Rechnung nötig ist, auch ohne laufenden Einsatz. */
type Demand = Pick<Mission, 'requirements' | 'withEnroute'>

export function needRows(mission: Demand, chosen: Vehicle[] = [], types?: Types): NeedRow[] {
  return mission.requirements.map((now, i) => {
    const later = mission.withEnroute[i] ?? now
    const open = lack(later)
    const here = Math.min(now.present, now.required)
    const required = Math.max(now.required, here + open)
    const added = types ? Math.min(open, together(now, chosen, types)) : 0
    return { need: now, label: open ? later.label : now.label, required, here, coming: required - here - open, chosen: added, missing: open - added }
  })
}

/** Was auch mit allen anfahrenden und vorgemerkten Fahrzeugen noch fehlt. */
export function lacking(mission: Mission): RequirementStatus[] {
  const open = mission.withEnroute.filter((r) => lack(r) > 0)
  if (mission.workRemainingMs > 0 || mission.workEndsAt) return open
  // Die Arbeit ist getan, jetzt zählen nur noch Fahrzeuge für die wartenden Personen.
  const roles = new Set([DOCTOR, ...personsAtScene(mission).map((p) => p.role)])
  return open.filter((r) => r.type === 'vehicle' && roles.has(r.key))
}

/**
 * Ob ein beschäftigtes Fahrzeug von selbst weiteralarmiert werden darf: Seine Einsätze davor müssen enden können. Dort fehlt also nichts,
 * und keiner wartet auf ein Fahrzeug, das erst nach `missionId` frei wird. Sonst kämen beide nie voran.
 */
export function canFollow(vehicle: Vehicle, missionId: number, missions: ReadonlyMap<number, Mission>, vehicles: ReadonlyMap<number, Vehicle>): boolean {
  /** Solange ein Einsatz noch geprüft wird, steht er auf `false`: Wer im Kreis wartet, kommt nie. */
  const known = new Map<number, boolean>()
  const ends = (id: number | undefined): boolean => {
    if (id === undefined || id === missionId) return false
    const before = known.get(id)
    if (before !== undefined) return before
    known.set(id, false)
    const mission = missions.get(id)
    // Von Fahrzeugen anderer Mitglieder ist nicht bekannt, was sie davor noch tun.
    // Ein Notruf kann sich vor Ort noch als größer erweisen.
    const result = !!mission && !mission.call && !lacking(mission).length && mission.queued.every((q) => {
      const v = vehicles.get(q.id)
      return !v || [v.missionId, ...v.nextMissionIds.slice(0, v.nextMissionIds.indexOf(id))].every(ends)
    })
    known.set(id, result)
    return result
  }
  return [vehicle.missionId, ...vehicle.nextMissionIds].every(ends)
}

/** Zum Beispiel „2 Löschfahrzeuge, 9 Einsatzkräfte der Feuerwehr“. */
export const lackText = (list: RequirementStatus[]) => list.map((r) => `${formatNumber(lack(r))} ${r.label}`).join(', ')

const ORDER = { vehicle: 0, training: 1, capability: 2, personnel: 3 }

/**
 * Sucht aus `pool` (das nächste Fahrzeug zuerst) so viele heraus, bis zusammen mit den schon angehakten nichts mehr fehlt.
 * Was der Fuhrpark nicht hergibt, bleibt offen.
 */
export function suggest(mission: Demand, chosen: Vehicle[], pool: Vehicle[], types: Types): Vehicle[] {
  const found: Vehicle[] = []
  const wanted = needRows(mission).map((r) => r.need).sort((a, b) => ORDER[a.type] - ORDER[b.type])
  for (const need of wanted) {
    for (const vehicle of pool) {
      if (!needRows(mission, [...chosen, ...found], types).some((r) => r.need === need && r.missing > 0)) break
      if (!found.includes(vehicle) && !chosen.includes(vehicle) && contribution(need, vehicle, types) > 0) found.push(vehicle)
    }
  }
  // Spätere Fahrzeuge bringen oft mit, wofür eines davor allein gedacht war.
  const missing = (list: Vehicle[]) => needRows(mission, [...chosen, ...list], types).reduce((sum, r) => sum + r.missing, 0)
  const open = missing(found)
  return found.reduceRight((rest, vehicle) => {
    const without = rest.filter((v) => v !== vehicle)
    return missing(without) <= open ? without : rest
  }, found)
}
