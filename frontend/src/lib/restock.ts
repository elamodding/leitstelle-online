import { formatClock } from './format'
import type { RestockWork, Vehicle } from './types'

const DOING: Record<RestockWork, string> = {
  WATER: 'Wasser auffüllen', HOSES: 'Schläuche tauschen', BREATHING: 'Atemschutzgeräte tauschen', DISINFECTION: 'Desinfektion',
}
const ORDER = Object.keys(DOING) as RestockWork[]

/** Was ein Fahrzeug nach einem Einsatz auf der Wache nachholt, mit Ende oder dem Hinweis, dass es erst dort beginnt. */
export function restockText(vehicle: Pick<Vehicle, 'restock'>): string {
  const restock = vehicle.restock
  if (!restock) return ''
  const work = ORDER.filter((w) => restock.work.includes(w)).map((w) => DOING[w]).join(', ')
  return restock.until ? `${work} bis ${formatClock(restock.until)}` : `Nach der Rückkehr: ${work}`
}
