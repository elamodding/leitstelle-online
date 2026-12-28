import type { StagingArea } from './types'

/** Die Uhr des Geräts darf beim Öffnen etwas nachgehen. */
const TOLERANCE = 5000

/** Eigene Räume sind immer offen. */
export const isOpen = (area: StagingArea, now: number) => area.userId !== undefined || Date.parse(area.opensAt) <= now + TOLERANCE

/**
 * Worauf der Hinweis oben im Spiel aufmerksam macht: Räume für bevorstehende globale Lagen, die nächste zuerst, danach die
 * von laufenden. Mit dem Öffnen ändert sich `key`, damit auch wieder davon erfährt, wer die Ankündigung weggeklickt hat.
 */
export function announcedAreas(areas: StagingArea[], now: number) {
  const shared = areas.filter((a) => a.userId === undefined)
  const coming = shared.flatMap((area) => (area.startsAt && Date.parse(area.startsAt) > now
    ? [{ area, startsAt: area.startsAt as string | undefined, open: isOpen(area, now), key: `${area.id}:${area.startsAt}${isOpen(area, now) ? ':offen' : ''}` }] : []))
    .sort((a, b) => Date.parse(a.startsAt!) - Date.parse(b.startsAt!))
  const running = shared.filter((a) => a.missionIds.length && isOpen(a, now) && !coming.some((c) => c.area === a))
    .map((area) => ({ area, startsAt: undefined, open: true, key: `${area.id}:lage${area.missionIds.at(-1)}` }))
  return [...coming, ...running]
}
