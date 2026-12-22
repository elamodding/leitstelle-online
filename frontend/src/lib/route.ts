import type { Route } from './types'

export interface Pose {
  lat: number
  lon: number
  /** Fahrtrichtung in Grad, 0 = Norden, im Uhrzeigersinn. */
  bearing: number
  /** Index des Abschnitts, auf dem sich das Fahrzeug befindet. */
  segment: number
}

/** Position auf der Route nach `elapsed` Millisekunden, passend zu den Zeitstempeln der Abschnitte. */
export function poseAt(route: Route, elapsed: number): Pose {
  const { points, times } = route
  const last = points.length - 1
  let low = 1
  let high = last
  while (low < high) {
    const middle = (low + high) >> 1
    if (times[middle]! > elapsed) high = middle
    else low = middle + 1
  }
  const a = points[low - 1]!
  const b = points[low]!
  const span = times[low]! - times[low - 1]!
  const share = span <= 0 ? 1 : Math.min(1, Math.max(0, (elapsed - times[low - 1]!) / span))
  return {
    lon: a[0] + (b[0] - a[0]) * share,
    lat: a[1] + (b[1] - a[1]) * share,
    bearing: bearing(a, b),
    segment: low - 1,
  }
}

function bearing(a: [number, number], b: [number, number]): number {
  const dx = (b[0] - a[0]) * Math.cos((a[1] * Math.PI) / 180)
  const degrees = (Math.atan2(dx, b[1] - a[1]) * 180) / Math.PI
  return (degrees + 360) % 360
}
