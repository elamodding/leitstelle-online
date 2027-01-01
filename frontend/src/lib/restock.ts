import { formatClock } from './format'
import type { RestockWork, Vehicle } from './types'

const DOING: Record<RestockWork, string> = {
  WATER: 'Wasser auffüllen', HOSES: 'Schläuche tauschen', BREATHING: 'Atemschutzgeräte tauschen', DISINFECTION: 'Desinfektion',
  SERVICE: 'Wartung in der Werkstatt', REPAIR: 'Reparatur',
}
const ORDER = Object.keys(DOING) as RestockWork[]

/** Steht es mit einer Panne auf der Straße und wartet auf die Pannenhilfe? */
export const isStranded = (vehicle: Pick<Vehicle, 'restock' | 'schoolTrip' | 'courseId' | 'movingTo'>) =>
  !!vehicle.schoolTrip && !vehicle.courseId && !vehicle.movingTo && !!vehicle.restock?.until && vehicle.restock.work.includes('REPAIR')

/** Was ein Fahrzeug auf der Wache nachholt, mit Ende oder dem Hinweis, dass es erst dort beginnt. */
export function restockText(vehicle: Pick<Vehicle, 'restock' | 'schoolTrip' | 'courseId' | 'movingTo' | 'arriveAt'>): string {
  const restock = vehicle.restock
  if (!restock) return ''
  if (isStranded(vehicle)) return `Mit einer Panne liegen geblieben, Pannenhilfe bis ${formatClock(restock.until!)}`
  if (vehicle.schoolTrip && restock.work.includes('REPAIR')) {
    return vehicle.arriveAt ? `Fährt nach der Panne zur Reparatur heim, Ankunft um ${formatClock(vehicle.arriveAt)}` : 'Fährt nach der Panne zur Reparatur heim'
  }
  const work = ORDER.filter((w) => restock.work.includes(w)).map((w) => DOING[w]).join(', ')
  return restock.until ? `${work} bis ${formatClock(restock.until)}` : `Nach der Rückkehr: ${work}`
}

/** Kilometerstand und Abstand zur nächsten Wartung. */
export function serviceText(vehicle: Pick<Vehicle, 'sinceService'>, intervalKm: number): string {
  const left = Math.ceil(intervalKm - (vehicle.sinceService ?? 0) / 1000)
  return left > 0 ? `Nächste Wartung in ${left.toLocaleString('de-DE')} km` : 'Wartung fällig, bei der nächsten Rückkehr geht es in die Werkstatt'
}
