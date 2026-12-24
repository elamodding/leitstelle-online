import type { DutyDay, DutyHours, Vehicle } from './types'

export const WEEKDAYS = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So']

/** Ein Dienst, der nicht nach seinem Beginn endet, reicht in den nächsten Tag. */
export const overnight = (duty: Pick<DutyDay, 'from' | 'to'>) => !!duty.from && !!duty.to && duty.to <= duty.from

/** Zum Beispiel „Mo bis Fr“, „Mo, Mi“ oder leer für jeden Tag. */
export function daysText(days: number[]): string {
  if (days.length === 7) return ''
  const names = days.map((d) => WEEKDAYS[d - 1])
  const connected = days.length > 2 && days[days.length - 1]! - days[0]! === days.length - 1
  return connected ? `${names[0]} bis ${names[names.length - 1]}` : names.join(', ')
}

/** Fasst Tage mit gleichen Zeiten zusammen, zum Beispiel „06:00 bis 16:45 Uhr, Mo bis Fr; 08:00 bis 13:00 Uhr, Sa“. */
export function dutyText(duty: DutyHours): string {
  const groups = new Map<string, number[]>()
  for (const { day, from, to } of duty.days) {
    const time = from === to ? `24 Stunden ab ${from} Uhr` : `${from} bis ${to} Uhr`
    groups.set(time, [...(groups.get(time) ?? []), day])
  }
  return [...groups].map(([time, days]) => [time, daysText(days)].filter(Boolean).join(', ')).join('; ')
}

export const offDutyText = (vehicle: Vehicle) =>
  vehicle.offDuty && vehicle.duty ? `Dienstfrei, im Dienst ${dutyText(vehicle.duty)}` : ''
