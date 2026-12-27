import type { RefitKind, RefitOption, RefitOverview, Vehicle, VehicleType } from './types'
import { formatClock } from './format'

export const REFIT_NAMES: Record<RefitKind, string> = { TANK: 'Löschwassertank', PUMP: 'Pumpenleistung', LOAD: 'Ladefläche', SPEED: 'Tempo' }
const UNITS: Record<RefitKind, string> = { TANK: 'Liter', PUMP: 'Liter je Minute', LOAD: 'Lagerplätze', SPEED: '%' }
const format = new Intl.NumberFormat('de-DE')
export const refitValue = (kind: RefitKind, value: number) => `${format.format(value)} ${UNITS[kind]}`
export type Targets = Partial<Record<RefitKind, number>>
export const refitText = (targets: Targets) => (Object.keys(REFIT_NAMES) as RefitKind[]).filter((k) => targets[k]).map((k) => `${REFIT_NAMES[k]} +${targets[k]} %`).join(', ')

/** Rüstet das Feuerwehrtechnische Zentrum solche Fahrzeuge um? */
export const refittable = (type?: Pick<VehicleType, 'org' | 'capabilities'>) => type?.org === 'fire' && !type.capabilities.air

export const improved = (value: number, percent = 0) => Math.round(value * (1 + percent / 100))

/** Das Fahrzeug mit allen Umrüstungen. Rechnet wie der Server in `Catalog.typeOf`. */
export function refittedType(type: VehicleType | undefined, vehicle: Pick<Vehicle, 'refits'>): VehicleType | undefined {
  const refits = vehicle.refits
  if (!type || !refits || !Object.keys(refits).length) return type
  const { water, pump, load } = type.capabilities
  return {
    ...type,
    speedFactor: type.speedFactor * (1 + (refits.SPEED ?? 0) / 100),
    capabilities: {
      ...type.capabilities,
      ...(water && { water: improved(water, refits.TANK) }),
      ...(pump && { pump: improved(pump, refits.PUMP) }),
      ...(load && { load: improved(load, refits.LOAD) }),
      ...(refits.SPEED && { tuned: refits.SPEED }),
    },
  }
}

/** Preis, um von einem Prozentwert auf einen höheren zu kommen. Jedes weitere Prozent kostet mehr. Wie `RefitService.cost`. */
export const refitCost = (price: number, rate: number, from: number, to: number) => Math.round((price * rate * (to * to - from * from)) / 10_000)

/** Preis und Zeit in der Werkstatt für alles, was eingestellt ist. */
export function refitOffer(overview: Pick<RefitOverview, 'options' | 'price' | 'minutesPer10' | 'minMinutes' | 'maxMinutes'>, targets: Targets) {
  const more = (o: RefitOption) => Math.max(o.now, targets[o.kind] ?? o.now)
  const points = overview.options.reduce((sum, o) => sum + more(o) - o.now, 0)
  return {
    cost: overview.options.reduce((sum, o) => sum + refitCost(overview.price, o.rate, o.now, more(o)), 0),
    minutes: points ? Math.min(overview.maxMinutes, Math.max(overview.minMinutes, Math.round((overview.minutesPer10 * points) / 10))) : 0,
  }
}

/** Wo ein Fahrzeug gerade steht, das umgerüstet wird. */
export const refitState = (vehicle: Pick<Vehicle, 'refitUntil' | 'schoolTrip' | 'arriveAt'>) => !vehicle.refitUntil ? ''
  : vehicle.schoolTrip && vehicle.arriveAt ? `Fährt zum Umrüsten in die Werkstatt, Ankunft um ${formatClock(vehicle.arriveAt)}` : `Wird umgerüstet bis ${formatClock(vehicle.refitUntil)}`
