import type { Limits, VehicleType } from './types'

const SIZES: Record<string, 'speedCar' | 'speedVan' | 'speedHeavy'> = { car: 'speedCar', bus: 'speedVan', command: 'speedVan', ambulance: 'speedVan', ladder: 'speedHeavy', crane: 'speedHeavy', swap: 'speedHeavy' }

/** Schneller fährt das Fahrzeug auch mit Sonderrechten nicht, in km/h. Rechnet wie `Journeys.topSpeed`. */
export const topSpeed = (type: Pick<VehicleType, 'icon' | 'capabilities'>, limits: Pick<Limits, 'speedCar' | 'speedVan' | 'speedTruck' | 'speedHeavy'>) =>
  type.capabilities.speedKmh ?? Math.round((type.capabilities.topSpeed ?? limits[SIZES[type.icon] ?? 'speedTruck']) * (1 + (type.capabilities.tuned ?? 0) / 100))
