import type { Limits, RefitKind, Vehicle, VehicleType } from './types'

export const REFIT_NAMES: Record<RefitKind, string> = { TANK: 'Löschwassertank', PUMP: 'Pumpenleistung', LOAD: 'Ladefläche', SPEED: 'Tempo' }
const UNITS: Record<RefitKind, string> = { TANK: 'Liter', PUMP: 'Liter je Minute', LOAD: 'Lagerplätze', SPEED: '%' }
const format = new Intl.NumberFormat('de-DE')
export const refitValue = (kind: RefitKind, value: number) => `${format.format(value)} ${UNITS[kind]}`

/** Rüstet das Feuerwehrtechnische Zentrum solche Fahrzeuge um? */
export const refittable = (type?: Pick<VehicleType, 'org' | 'capabilities'>) => type?.org === 'fire' && !type.capabilities.air

/** Das Fahrzeug mit allen Umrüstungen. Rechnet wie der Server in `Catalog.typeOf`. */
export function refittedType(type: VehicleType | undefined, vehicle: Pick<Vehicle, 'refits'>, limits: Pick<Limits, 'refitTank' | 'refitPump' | 'refitLoad' | 'refitSpeed'>): VehicleType | undefined {
  const refits = vehicle.refits
  if (!type || !refits || !Object.keys(refits).length) return type
  const factor = (percent: number, level = 0) => 1 + (percent * level) / 100
  const { water, pump, load } = type.capabilities
  return {
    ...type,
    speedFactor: type.speedFactor * factor(limits.refitSpeed, refits.SPEED),
    capabilities: {
      ...type.capabilities,
      ...(water && { water: Math.round(water * factor(limits.refitTank, refits.TANK)) }),
      ...(pump && { pump: Math.round(pump * factor(limits.refitPump, refits.PUMP)) }),
      ...(load && { load: Math.round(load * factor(limits.refitLoad, refits.LOAD)) }),
    },
  }
}
