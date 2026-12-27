import { formatClock } from './format'
import { contribution, type Types } from './needs'
import type { MissionPlan, RequirementStatus, Vehicle } from './types'
import { airlineMeters } from './vehicles'

/** Erst ab dieser Dauer gibt es eine Ablösung. */
export const RELIEF_MINUTES = 60

/** Voraussichtliches Ende. Ein Krankentransport hat keine feste Dauer, dafür zählt eine halbe Stunde. */
export const planEnd = (plan: MissionPlan) => new Date(plan.startsAt).getTime() + (plan.minutes || 30) * 60_000

/** Zeitraum, in dem ein Fahrzeug für diesen Auftrag gebraucht wird, je Schicht. */
function span(plan: MissionPlan, shift: number): [number, number] {
  const start = new Date(plan.startsAt).getTime()
  const change = plan.reliefAt && plan.shifts[1]?.length ? new Date(plan.reliefAt).getTime() : planEnd(plan)
  return shift ? [change, planEnd(plan)] : [start, change]
}

/** Zugesagter Auftrag, der dieses Fahrzeug zur selben Zeit braucht. */
export function clash(vehicleId: number, plan: MissionPlan, plans: MissionPlan[]): MissionPlan | undefined {
  const [from, to] = [new Date(plan.startsAt).getTime(), planEnd(plan)]
  return plans.find((p) => p.id !== plan.id && p.accepted && p.shifts.some((ids, shift) => {
    const [start, end] = span(p, shift)
    return ids.includes(vehicleId) && start < to && from < end
  }))
}

/** Fahrzeuge, die etwas Nötiges mitbringen, das nächste zuerst. Reservefahrzeuge stehen ganz hinten. */
export function fitting(needs: RequirementStatus[], pool: Vehicle[], types: Types, place: { lat: number; lon: number }, stationOf: (v: Vehicle) => { lat: number; lon: number } | undefined): Vehicle[] {
  const away = new Map(pool.map((v) => {
    const at = stationOf(v)
    return [v.id, (at ? airlineMeters(at, place) : 1e8) + (v.reserve ? 1e9 : 0)]
  }))
  return pool.filter((v) => needs.some((n) => contribution(n, v, types) > 0)).sort((a, b) => away.get(a.id)! - away.get(b.id)!)
}

/** „heute 19:30 bis 21:45 Uhr“ */
export function planTime(plan: MissionPlan, now: number): string {
  const start = new Date(plan.startsAt)
  const day = dayOf(start.getTime()) === dayOf(now) ? 'heute' : dayOf(start.getTime()) === dayOf(now + 86_400_000) ? 'morgen' : days.format(start)
  return plan.minutes ? `${day} ${formatClock(plan.startsAt)} bis ${formatClock(new Date(planEnd(plan)).toISOString())} Uhr` : `${day} ${formatClock(plan.startsAt)} Uhr`
}
const days = new Intl.DateTimeFormat('de-DE', { timeZone: 'Europe/Berlin', weekday: 'short', day: '2-digit', month: '2-digit' })
const key = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Berlin' })
const dayOf = (time: number) => key.format(time)
