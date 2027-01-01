import type { Route } from './types'

/** Genaue Strecke eines Fahrzeugs, gültig für diese Version. */
export interface Way {
  id: number
  version: number
  route: Route
}
interface Driving {
  id: number
  version: number
  route?: Route
}

/** So viele Strecken gibt der Server mit einer Anfrage heraus. */
const BATCH = 25
/** Pause zwischen zwei Anfragen. So bleibt fürs Spiel genug vom erlaubten Takt übrig. */
const PAUSE_MS = 500
const RETRY_MS = 5000
/** So lange nach dem letzten Blick darauf bleibt eine Strecke im Speicher. */
const KEEP_MS = 60_000
/** Mehr Stützpunkte hält die Karte nicht zugleich, sonst wird es auf Handys eng. */
const MOST_POINTS = 400_000
/** Näher an der Straße ist eine Strecke nie, siehe `FINE_METERS` im Server. */
const FINE_METERS = 4
/** So viele Bildpunkte neben der Straße fallen auf. */
const VISIBLE_PX = 2

/** Meter, ab denen eine vereinfachte Strecke bei diesem Zoom sichtbar neben der Straße liegt. */
export const visibleDeviation = (zoom: number, lat = 51) =>
  Math.max(FINE_METERS, (VISIBLE_PX * 40_075_016 * Math.cos((lat * Math.PI) / 180)) / (256 * 2 ** zoom))

/**
 * Sind sehr viele Fahrzeuge unterwegs, schickt der Server nur grobe Strecken, die Kurven abschneiden. Aus der Nähe holt sich die
 * Karte für alles im Bild die genauen nach.
 *
 * @param changed eine genaue Strecke ist da
 */
export function exactRoutes(load: (ids: number[]) => Promise<Way[]>, changed: () => void) {
  interface Known { version: number; route?: Route; seen: number }
  const known = new Map<number, Known>()
  const wanted = new Map<number, number>()
  let points = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  function forget(id: number) {
    points -= known.get(id)?.route?.points.length ?? 0
    known.delete(id)
  }

  async function fetchWanted() {
    const now = performance.now()
    for (const [id, { seen }] of known) if (now - seen > KEEP_MS) forget(id)
    const batch = [...wanted].slice(0, BATCH)
    let pause = PAUSE_MS
    if (points < MOST_POINTS && batch.length) {
      try {
        const ways = new Map((await load(batch.map(([id]) => id))).map((w) => [w.id, w]))
        if (closed) return
        for (const [id, version] of batch) {
          const way = ways.get(id)
          if (wanted.get(id) === version) wanted.delete(id)
          forget(id)
          // Ohne Antwort ist das Fahrzeug gerade angekommen oder nicht mehr zu sehen. Erst eine neue Version lohnt eine neue Frage.
          known.set(id, { version: way?.version ?? version, route: way?.route, seen: performance.now() })
          points += way?.route.points.length ?? 0
        }
        changed()
      } catch {
        pause = RETRY_MS
      }
    } else wanted.clear()
    if (!closed) timer = setTimeout(() => {
      timer = undefined
      if (wanted.size) void fetchWanted()
    }, pause)
  }

  return {
    /** Die beste bekannte Strecke. Reicht die grobe bei diesem Zoom nicht, kommt die genaue nach. */
    of<T extends Driving>(vehicle: T, limit: number): T['route'] {
      const { route } = vehicle
      if (!route?.deviation) return route
      const exact = known.get(vehicle.id)
      if (exact?.version === vehicle.version) {
        exact.seen = performance.now()
        return exact.route ?? route
      }
      if (route.deviation > limit && !(exact && exact.version > vehicle.version)) {
        wanted.set(vehicle.id, vehicle.version)
        timer ??= setTimeout(() => void fetchWanted(), 50)
      }
      return route
    },
    close() {
      closed = true
      clearTimeout(timer)
    },
  }
}
