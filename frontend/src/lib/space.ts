/** Rechnungen für die 3D-Karte, ohne Browser. */

const EARTH = 6_371_008.8
const radians = (degrees: number) => (degrees * Math.PI) / 180

/** Kreis mit einem Radius in Metern als geschlossener Zug aus [Länge, Breite]. */
export function circlePoints(lat: number, lon: number, radius: number, corners = 64): [number, number][] {
  const north = (radius / EARTH) * (180 / Math.PI)
  const east = north / Math.cos(radians(lat))
  const points = Array.from({ length: corners }, (_, i): [number, number] => {
    const angle = (i / corners) * 2 * Math.PI
    return [lon + Math.sin(angle) * east, lat + Math.cos(angle) * north]
  })
  return [...points, points[0]!]
}

/** Mitte des Bildes, Blickrichtung und wie viele Meter Boden davor noch zu sehen sind. */
export interface Eye { lat: number; lon: number; bearing: number; behind: number }

/** Liegt der Ort vor der Kamera? Dahinter käme beim Umrechnen eine Stelle mitten im Bild heraus. */
export function isAhead(eye: Eye, lat: number, lon: number): boolean {
  const north = radians(lat - eye.lat) * EARTH
  const east = radians(lon - eye.lon) * EARTH * Math.cos(radians(eye.lat))
  return north * Math.cos(radians(eye.bearing)) + east * Math.sin(radians(eye.bearing)) > -eye.behind * 1.15
}

/** Himmelsrichtung, wie sie auf der gedrehten Karte aussieht, 0 bis 360. */
export const relative = (heading: number, bearing: number) => (((heading - bearing) % 360) + 360) % 360
