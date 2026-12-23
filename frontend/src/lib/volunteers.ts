import type { Building } from './types'

/** Stand der Anfahrt zu einer Freiwilligen Feuerwehr, `undefined` wenn gerade niemand kommt. */
export function musterOf(building: Building | undefined, now: number) {
  const muster = building?.muster
  const seconds = muster ? (new Date(muster.readyAt).getTime() - now) / 1000 : 0
  if (!muster || seconds <= 0) return undefined
  const arrived = muster.responders.filter((r) => new Date(r.arriveAt).getTime() <= now).length
  return { arrived, total: muster.responders.length, seconds }
}

/** Noch nicht ausgerückt, weil die Freiwilligen erst zur Wache fahren. */
export const isWaiting = (vehicle: { status: number; departAt?: string }, now: number) =>
  vehicle.status === 3 && !!vehicle.departAt && new Date(vehicle.departAt).getTime() > now
