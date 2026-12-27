import type { Org, VehicleType } from './types'
import { isAirborne } from './vehicles'

/** Wer Kontrollstellen einrichtet und welche Fahrzeuge dort gebraucht werden. Steht gleichlautend in `Operations.Guard`. */
export const GUARDS = {
  POLICE: { org: 'police', role: 'FUSTW', label: 'Landespolizei: Verkehrskontrolle' },
  FEDERAL: { org: 'federal-police', role: 'BPOL', label: 'Bundespolizei: Grenzraum' },
  CUSTOMS: { org: 'customs', role: 'ZOLL', label: 'Zoll: Waren und Verstecke' },
  FREIGHT: { org: 'police', role: 'BALM', label: 'Güterverkehrskontrolle' },
} satisfies Record<string, { org: Org; role: string; label: string }>
export type GuardKey = keyof typeof GUARDS

/** Wie `PatrolService.ROLES`. */
const PATROL = ['FUSTW', 'BPOL', 'ZOLL', 'FJG', 'MOTORRAD', 'ZIVIL', 'WSP']
export const canPatrol = (type?: VehicleType) => !!type && !isAirborne(type) && PATROL.some((r) => type.capabilities.roles?.includes(r))
