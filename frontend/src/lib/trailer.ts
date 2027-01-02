import type { EquipmentType, Vehicle } from './types'

/** Maße der Symbole in Bildpunkten bei einfacher Größe. */
const HITCH_TRUCK = 11.5
const HITCH_CAR = 9.5
/** Vom Kupplungspunkt bis zur Achse und bis zur Mitte des Anhängersymbols. */
export const AXLE = 16
export const MIDDLE = 13
/** Stärker knickt ein Gespann nicht ein. */
const MAX_ANGLE = 75

/** Zustand eines Anhängers zwischen zwei Bildern, die Kupplung in Kartenpunkten der Zoomstufe. */
export interface Tow {
  heading: number
  x: number
  y: number
  zoom: number
}

const radians = (degrees: number) => (degrees * Math.PI) / 180
/** Kürzester Weg von einer Richtung zur anderen, −180 bis 180. */
const turn = (from: number, to: number) => ((((to - from + 180) % 360) + 360) % 360) - 180

/** Der Anhänger, den ein Fahrzeug gerade zieht. */
export const trailerOf = (vehicle: Vehicle, types: Map<number, EquipmentType>) =>
  vehicle.equipment.map((id) => types.get(id)).find((t) => t?.kind === 'TRAILER')

/** Abstand der Kupplung von der Mitte des Zugfahrzeugs. */
export const hitchOf = (icon: string | undefined) => (icon === 'car' ? HITCH_CAR : HITCH_TRUCK)

/**
 * Zieht einen Anhänger ein Bild weiter. Seine Achse rollt der Kupplung nach, deshalb schert er in Kurven später ein als
 * das Zugfahrzeug und läuft auf gerader Strecke wieder in die Spur.
 *
 * @param center  Mitte des Zugfahrzeugs in Kartenpunkten, y nach unten
 * @param heading Richtung des Zugfahrzeugs in Grad
 * @param scale   Größe der Symbole
 * @param axle    Abstand der Achse von der Kupplung
 */
export function pull(tow: Tow | undefined, center: { x: number; y: number }, heading: number, zoom: number, hitch: number, scale: number, axle = AXLE): Tow {
  const x = center.x - Math.sin(radians(heading)) * hitch * scale
  const y = center.y + Math.cos(radians(heading)) * hitch * scale
  // Nach dem Zoomen passen die alten Kartenpunkte nicht mehr, die Richtung schon.
  if (!tow || tow.zoom !== zoom) return { heading: tow?.heading ?? heading, x, y, zoom }
  const axleX = tow.x - Math.sin(radians(tow.heading)) * axle * scale
  const axleY = tow.y + Math.cos(radians(tow.heading)) * axle * scale
  const dx = x - axleX
  const dy = y - axleY
  const rolled = dx || dy ? (Math.atan2(dx, -dy) * 180) / Math.PI : tow.heading
  const angle = Math.min(MAX_ANGLE, Math.max(-MAX_ANGLE, turn(heading, rolled)))
  return { heading: heading + angle, x, y, zoom }
}

/** Mitte des Anhängers gegenüber der Mitte des Zugfahrzeugs, bei einfacher Größe. @param middle ihr Abstand von der Kupplung */
export const trailerAt = (tow: Tow, heading: number, hitch: number, middle = MIDDLE) => ({
  x: -Math.sin(radians(heading)) * hitch - Math.sin(radians(tow.heading)) * middle,
  y: Math.cos(radians(heading)) * hitch + Math.cos(radians(tow.heading)) * middle,
})

/** Dieselbe Lage fürs Stylesheet. @param turns dreht sich mit, ein Bild von der Seite bleibt aufrecht */
export function trailerTransform(tow: Tow, heading: number, hitch: number, middle = MIDDLE, turns = true): string {
  const { x, y } = trailerAt(tow, heading, hitch, middle)
  return `translate(${x.toFixed(2)}px, ${y.toFixed(2)}px)${turns ? ` rotate(${tow.heading.toFixed(1)}deg)` : ''}`
}
