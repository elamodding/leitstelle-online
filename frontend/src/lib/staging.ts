import type { StagingArea } from './types'

/** Die Uhr des Geräts darf beim Öffnen etwas nachgehen. */
const TOLERANCE = 5000

export const isOpen = (area: StagingArea, now: number) => Date.parse(area.opensAt) <= now + TOLERANCE

/** Globale Räume, deren Lage noch bevorsteht, die nächste zuerst. */
export function announcedAreas(areas: StagingArea[], now: number) {
  return areas.flatMap((area) => (area.userId === undefined && area.startsAt && Date.parse(area.startsAt) > now
    ? [{ area, key: `${area.id}:${area.startsAt}`, startsAt: area.startsAt, open: isOpen(area, now) }] : []))
    .sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))
}
