import type { StagingArea } from './types'

/** Die Uhr des Geräts darf beim Öffnen etwas nachgehen. */
const TOLERANCE = 5000

/** Eigene Räume sind immer offen. */
export const isOpen = (area: StagingArea, now: number) => area.userId !== undefined || Date.parse(area.opensAt) <= now + TOLERANCE

/** Globale Räume, deren Lage noch bevorsteht, die nächste zuerst. */
export function announcedAreas(areas: StagingArea[], now: number) {
  return areas.flatMap((area) => (area.userId === undefined && area.startsAt && Date.parse(area.startsAt) > now
    ? [{ area, key: `${area.id}:${area.startsAt}`, startsAt: area.startsAt }] : []))
    .sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))
}
