import { isHome } from './courses'
import type { Vehicle } from './types'

/** Läuft ein Voralarm? Er endet von selbst, ohne dass der Server das eigens meldet. */
export const isPrealerted = (vehicle: Pick<Vehicle, 'prealert'>, now: number) => !!vehicle.prealert && new Date(vehicle.prealert.until).getTime() > now

/** Angefangene Minuten bis zum Ende des Voralarms. */
export const prealertMinutes = (vehicle: Pick<Vehicle, 'prealert'>, now: number) =>
  isPrealerted(vehicle, now) ? Math.ceil((new Date(vehicle.prealert!.until).getTime() - now) / 60_000) : 0

/** Steht es einsatzbereit auf der Wache und ist noch nicht voralarmiert? */
export const canPrealert = (vehicle: Vehicle, now: number) =>
  isHome(vehicle) && vehicle.status === 2 && !vehicle.missionId && !vehicle.offDuty && !isPrealerted(vehicle, now)

/** Wie weit die Besatzung ist und wie lange sie noch wartet. */
export function prealertText(vehicle: Pick<Vehicle, 'prealert'>, now: number): string {
  const left = prealertMinutes(vehicle, now)
  if (!left) return ''
  const minutes = `noch ${left} ${left === 1 ? 'Minute' : 'Minuten'}`
  return new Date(vehicle.prealert!.readyAt).getTime() > now ? `Voralarmiert, die Besatzung macht sich fertig, ${minutes}` : `Voralarmiert und abfahrbereit, ${minutes}`
}
