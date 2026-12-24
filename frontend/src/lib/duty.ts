import type { DutyHours, Vehicle } from './types'

export const WEEKDAYS = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So']

/** Ein Dienst, der nicht nach seinem Beginn endet, reicht in den nächsten Tag. */
export const overnight = (duty: Pick<DutyHours, 'from' | 'to'>) => duty.to < duty.from

/** Zum Beispiel „Mo bis Fr“, „Mo, Mi“ oder leer für jeden Tag. */
export function daysText(days: number[]): string {
  if (days.length === 7) return ''
  const names = days.map((d) => WEEKDAYS[d - 1])
  const connected = days.length > 2 && days[days.length - 1]! - days[0]! === days.length - 1
  return connected ? `${names[0]} bis ${names[names.length - 1]}` : names.join(', ')
}

/** Zum Beispiel „06:00 bis 16:45 Uhr, Mo bis Fr“. */
export function dutyText(duty: DutyHours): string {
  const days = daysText(duty.days)
  return `${duty.from} bis ${duty.to} Uhr${days && `, ${days}`}`
}

export const offDutyText = (vehicle: Vehicle) =>
  vehicle.offDuty && vehicle.duty ? `Dienstfrei, im Dienst ${dutyText(vehicle.duty)}` : ''
