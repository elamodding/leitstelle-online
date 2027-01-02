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
const CROSSING = 0.45
/** Höchstens dieser Anteil der Zeit geht durch das Bremsen verloren, so fährt es dazwischen kaum schneller als nach Fahrplan. */
const MAX_LOSS = 0.14

/** Tempo auf der Kreuzung. Liegt die nächste dicht dabei, bremst es sanfter, sonst müsste es dazwischen unglaubwürdig rasen. */
function crossingPace({ junctions, times }: Route, index: number): number {
  const at = (i: number) => (i < 0 ? 0 : i < junctions!.length ? times[junctions![i]!]! : times[times.length - 1]!)
  const span = Math.min(...[at(index) - at(index - 1), at(index + 1) - at(index)].filter((s) => s > 0))
  return Math.max(CROSSING, 1 - (span * MAX_LOSS) / Math.min(BRAKE_MS, span / 2))
}

/**
 * Bremst auf Blaulichtfahrten vor Kreuzungen ab und beschleunigt danach. Zwischen zwei Kreuzungen fährt das Fahrzeug
 * dafür etwas schneller, sodass es an jeder Kreuzung und am Ziel genau dann ist, wann der Server es sagt.
 *
 * @returns gefahrene Zeit nach dem Fahrplan und das Tempo im Verhältnis dazu
 */
export function brakeAtJunctions(route: Route, elapsed: number): { elapsed: number; pace: number } {
  const { junctions, times } = route
  if (route.smooth) return { elapsed, pace: 1 }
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
  const first = before ? crossingPace(route, low - 1) : 1
  const second = after ? crossingPace(route, low) : 1
  const lost = (zone * (1 - first)) / 2
  const cruise = span / (span - lost - (zone * (1 - second)) / 2)
  const t = elapsed - from
  /** Strecke nach `x` Millisekunden Beschleunigung aus der Kreuzung heraus, bei Reisetempo 1. */
  const ramp = (x: number, slow: number) => slow * x + ((1 - slow) * x * x) / (2 * zone)
  const speed = (x: number, slow: number) => slow + ((1 - slow) * x) / zone
  if (before && t < zone) return { elapsed: from + cruise * ramp(t, first), pace: cruise * speed(t, first) }
  if (after && span - t < zone) return { elapsed: to - cruise * ramp(span - t, second), pace: cruise * speed(span - t, second) }
  return { elapsed: from + cruise * (t - lost), pace: cruise }
}

/** Nur der Ort, ohne Tempo und Bremslicht. Für jedes Fahrzeug in jedem Bild. */
export const placeAt = (route: Route, elapsed: number): Pose => poseAt(route, route.smooth ? elapsed : brakeAtJunctions(route, elapsed).elapsed)

export interface Drive extends Pose {
  kmh: number
  braking: boolean
  /** Bremst für eine Kreuzung oder fährt gerade darüber. */
  crossing: boolean
}

/** Wo das Fahrzeug gerade ist und wie schnell es fährt. */
export function driveAt(route: Route, elapsed: number): Drive {
  if (route.smooth) return smoothDrive(route, elapsed)
  const now = brakeAtJunctions(route, elapsed)
  const next = brakeAtJunctions(route, elapsed + 250)
  const pose = poseAt(route, now.elapsed)
  const moving = elapsed >= 0 && elapsed < route.times[route.times.length - 1]!
  return {
    ...pose,
    kmh: moving ? speedAt(route, now.elapsed) * now.pace : 0,
    crossing: moving && now.pace < 0.9,
    braking: moving && next.pace < now.pace - 0.005,
  }
}

/** Die Zeiten kommen schon mit Anfahren und Bremsen vom Server, hier wird nur noch abgelesen. */
function smoothDrive(route: Route, elapsed: number): Drive {
  const end = route.times[route.times.length - 1]!
  const moving = elapsed >= 0 && elapsed < end
  const kmh = moving ? speedAt(route, elapsed) : 0
  return {
    ...poseAt(route, elapsed),
    kmh,
    crossing: moving && !!route.emergency && nearJunction(route, elapsed) && speedAt(route, elapsed - 5000) * 0.85 > kmh,
    braking: moving && speedAt(route, Math.min(end, elapsed + 500)) < kmh - 1.5,
  }
}

function nearJunction({ junctions, times }: Route, elapsed: number): boolean {
  if (!junctions?.length) return false
  let low = 0
  let high = junctions.length
  while (low < high) {
    const middle = (low + high) >> 1
    if (times[junctions[middle]!]! > elapsed) high = middle
    else low = middle + 1
  }
  return [low - 1, low].some((i) => i in junctions && Math.abs(times[junctions[i]!]! - elapsed) < 2500)
}

const metersOf = (a: [number, number], b: [number, number]) => Math.hypot((b[0] - a[0]) * Math.cos((a[1] * Math.PI) / 180), b[1] - a[1]) * 111_195

/** Über so viel Zeit vor und nach jetzt mittelt der Tacho. Kurze Abschnitte mit gerundeten Punkten ließen ihn sonst springen. */
const SMOOTH_MS = 1000

/** Fahrplantempo in km/h: die Strecke, die das Fahrzeug rund um diesen Zeitpunkt wirklich zurücklegt. */
function speedAt(route: Route, elapsed: number): number {
  const { points, times } = route
  const from = Math.max(0, elapsed - SMOOTH_MS)
  const to = Math.min(times[times.length - 1]!, elapsed + SMOOTH_MS)
  if (to <= from) return 0
  const start = poseAt(route, from)
  const end = poseAt(route, to)
  let meters = 0
  let last: [number, number] = [start.lon, start.lat]
  for (let i = start.segment + 1; i <= end.segment; i++) {
    meters += metersOf(last, points[i]!)
    last = points[i]!
  }
  return ((meters + metersOf(last, [end.lon, end.lat])) * 3600) / (to - from)
}
