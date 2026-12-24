import type { Building, Limits, Org } from './types'

/** So heißen die beiden Arten, eine Wache zu besetzen. */
export function staffingNames(org: Org | undefined): { volunteer: string; professional: string } {
  if (org === 'fire') return { volunteer: 'Freiwillige Feuerwehr', professional: 'Berufsfeuerwehr' }
  if (org === 'ems') return { volunteer: 'Ehrenamtlicher Rettungsdienst', professional: 'Hauptamtlicher Rettungsdienst' }
  if (org === 'thw') return { volunteer: 'Ehrenamtlicher Ortsverband', professional: 'Hauptamtlicher Ortsverband' }
  return { volunteer: 'Ehrenamtliche Kräfte', professional: 'Hauptamtliche Kräfte' }
}

/** Ausrückzeit einer hauptamtlich besetzten Wache als Text. */
export function professionalTurnout(org: Org | undefined, limits: Limits): string {
  const key = org === 'fire' || org === 'ems' || org === 'police' ? org : 'other'
  const min = limits[`${key}TurnoutMin`]
  const max = Math.max(min, limits[`${key}TurnoutMax`])
  if (!max) return 'Rückt sofort aus'
  return `Rückt nach ${min === max ? max : `${min} bis ${max}`} Sekunden aus`
}

/** Stand der Anfahrt zu einer ehrenamtlichen Wache, `undefined` wenn gerade niemand kommt. */
export function musterOf(building: Building | undefined, now: number) {
  const muster = building?.muster
  const seconds = muster ? (new Date(muster.readyAt).getTime() - now) / 1000 : 0
  if (!muster || seconds <= 0) return undefined
  const arrived = muster.responders.filter((r) => new Date(r.arriveAt).getTime() <= now).length
  return { arrived, total: muster.responders.length, seconds }
}

/** Alarmiert, aber noch nicht ausgerückt. */
export const isWaiting = (vehicle: { status: number; departAt?: string }, now: number) =>
  vehicle.status === 3 && !!vehicle.departAt && new Date(vehicle.departAt).getTime() > now
