import type { Route, Vehicle } from './types'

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
    bearing: direction(points, low),
    segment: low - 1,
  }
}

/** Steht das Fahrzeug, etwa an einer Ampel, behält es die Richtung, in der es gekommen ist. */
function direction(points: Route['points'], end: number): number {
  const still = (i: number) => points[i - 1]![0] === points[i]![0] && points[i - 1]![1] === points[i]![1]
  let i = end
  while (i > 1 && still(i)) i--
  while (i < points.length - 1 && still(i)) i++
  return bearing(points[i - 1]!, points[i]!)
}

function bearing(a: [number, number], b: [number, number]): number {
  const dx = (b[0] - a[0]) * Math.cos((a[1] * Math.PI) / 180)
  const degrees = (Math.atan2(dx, b[1] - a[1]) * 180) / Math.PI
  return (degrees + 360) % 360
}

/** Anfahrt mit Blaulicht. */
export const isEmergency = (vehicle: Vehicle) => vehicle.route?.emergency ?? false

/** So lange vor und nach einer Kreuzung ist das Fahrzeug langsamer, in Millisekunden. */
const BRAKE_MS = 4000
/** Tempo mitten auf der Kreuzung im Verhältnis zum sonstigen Tempo. */
const CROSSING = 0.3

/**
 * Bremst auf Blaulichtfahrten vor Kreuzungen ab und beschleunigt danach. Zwischen zwei Kreuzungen fährt das Fahrzeug
 * dafür etwas schneller, sodass es an jeder Kreuzung und am Ziel genau dann ist, wann der Server es sagt.
 *
 * @returns gefahrene Zeit nach dem Fahrplan und das Tempo im Verhältnis dazu
 */
export function brakeAtJunctions(route: Route, elapsed: number): { elapsed: number; pace: number } {
  const { junctions, times } = route
  const end = times[times.length - 1]!
  if (!route.emergency || !junctions?.length || elapsed <= 0 || elapsed >= end) return { elapsed, pace: 1 }
  let low = 0
  let high = junctions.length
  while (low < high) {
    const middle = (low + high) >> 1
    if (times[junctions[middle]!]! > elapsed) high = middle
    else low = middle + 1
  }
  const from = low ? times[junctions[low - 1]!]! : 0
  const to = low < junctions.length ? times[junctions[low]!]! : end
  const span = to - from
  const zone = Math.min(BRAKE_MS, span / 2)
  if (zone <= 0) return { elapsed, pace: 1 }
  const before = low > 0
  const after = low < junctions.length
  const loss = (zone * (1 - CROSSING)) / 2
  const cruise = span / (span - loss * (Number(before) + Number(after)))
  const t = elapsed - from
  /** Strecke nach `x` Millisekunden Beschleunigung aus der Kreuzung heraus, bei Reisetempo 1. */
  const ramp = (x: number) => CROSSING * x + ((1 - CROSSING) * x * x) / (2 * zone)
  const speed = (x: number) => CROSSING + ((1 - CROSSING) * x) / zone
  if (before && t < zone) return { elapsed: from + cruise * ramp(t), pace: cruise * speed(t) }
  if (after && span - t < zone) return { elapsed: to - cruise * ramp(span - t), pace: cruise * speed(span - t) }
  return { elapsed: from + cruise * (t - (before ? loss : 0)), pace: cruise }
}

export interface Drive extends Pose {
  kmh: number
  braking: boolean
  /** Bremst für eine Kreuzung oder fährt gerade darüber. */
  crossing: boolean
}

/** Wo das Fahrzeug gerade ist und wie schnell es fährt. */
export function driveAt(route: Route, elapsed: number): Drive {
  const now = brakeAtJunctions(route, elapsed)
  const next = brakeAtJunctions(route, elapsed + 250)
  const pose = poseAt(route, now.elapsed)
  const moving = elapsed >= 0 && elapsed < route.times[route.times.length - 1]!
  return {
    ...pose,
    kmh: moving ? segmentSpeed(route, pose.segment) * now.pace : 0,
    crossing: moving && now.pace < 0.9,
    braking: moving && next.pace < now.pace - 0.005,
  }
}

/** Fahrplantempo auf einem Abschnitt in km/h. */
function segmentSpeed({ points, times }: Route, i: number): number {
  const millis = times[i + 1]! - times[i]!
  if (millis <= 0) return 0
  const [a, b] = [points[i]!, points[i + 1]!]
  const dx = (b[0] - a[0]) * Math.cos((a[1] * Math.PI) / 180)
  return (Math.hypot(dx, b[1] - a[1]) * 111_195 * 3600) / millis
}
