import type { Route } from './types'

/** Genaue Strecke eines Fahrzeugs, gültig für diese Version. */
export interface Way {
  id: number
  version: number
  route: Route
  /** So viele Millisekunden fährt es noch auf dem genauen Stück, leer bis zum Ziel. */
  exactMs?: number
}
interface Driving {
  id: number
  version: number
  route?: Route
}
/** @param meters so weit darf die Strecke neben der Straße liegen */
export type LoadWays = (ids: number[], meters: number, whole: boolean) => Promise<Way[]>

/** So viele Strecken gibt der Server mit einer Anfrage heraus. */
const BATCH = 50
const WHOLE_BATCH = 5
/** Pause zwischen zwei Anfragen. */
const PAUSE_MS = 400
const RETRY_MS = 5000
/** So lange vor dem Ende des genauen Stücks kommt das nächste. */
const RENEW_MS = 60_000
/** So lange nach dem letzten Blick darauf bleibt eine Strecke im Speicher. */
const KEEP_MS = 60_000
/** Mehr Stützpunkte hält die Karte nicht zugleich, sonst wird es auf Handys eng. */
const MOST_POINTS = 400_000
/** Was so lange nicht im Bild war, macht Platz für das, was es gerade ist. */
const SPARE_MS = 2000
/** Näher an der Straße ist eine Strecke nie, siehe `FINE_METERS` im Server. */
const FINE_METERS = 4
/** So viele Bildpunkte neben der Straße fallen auf. */
const VISIBLE_PX = 2
/** So viel genauer als nötig, damit nicht jede Zoomstufe alles neu lädt. */
const SPARE_DETAIL = 4
/** Mehr Stützpunkte aus Live-Meldungen behält ein neuer Spielstand nicht. */
const KEPT_POINTS = 200_000

/** Meter, ab denen eine vereinfachte Strecke bei diesem Zoom sichtbar neben der Straße liegt. */
export const visibleDeviation = (zoom: number, lat = 51) =>
  Math.max(FINE_METERS, (VISIBLE_PX * 40_075_016 * Math.cos((lat * Math.PI) / 180)) / (256 * 2 ** zoom))

/**
 * Ein neuer Spielstand hat bei sehr vielen Fahrzeugen grobe Strecken. Kam die genaue schon mit einer Live-Meldung, bleibt sie, sonst
 * spränge das Fahrzeug von der Straße.
 */
export function keepFiner<T extends Driving>(old: Map<number, T>, items: T[]): T[] {
  let room = KEPT_POINTS
  return items.map((item) => {
    const before = old.get(item.id)
    if (!item.route?.deviation || !before?.route || before.version !== item.version) return item
    if ((before.route.deviation ?? 0) >= item.route.deviation || (room -= before.route.points.length) < 0) return item
    return { ...item, route: before.route }
  })
}

/**
 * Sind sehr viele Fahrzeuge unterwegs, schickt der Server nur grobe Strecken, die Kurven abschneiden. Die Karte holt sich für alles im
 * Bild das Stück genau, auf dem es gerade fährt, und rechtzeitig das nächste.
 *
 * @param changed genaue Strecken sind da
 */
export function exactRoutes(load: LoadWays, changed: () => void) {
  interface Known { version: number; route?: Route; meters: number; until: number; whole: boolean; seen: number }
  interface Wish { version: number; limit: number; whole: boolean }
  const known = new Map<number, Known>()
  /** Was seit der letzten Anfrage im Bild war und noch nicht genau genug ist. */
  const wanted = new Map<number, Wish>()
  let points = 0
  /** Gesetzt, solange eine Anfrage ansteht oder läuft. Es gibt immer nur eine zugleich. */
  let timer: ReturnType<typeof setTimeout> | undefined
  let closed = false

  function forget(id: number) {
    points -= known.get(id)?.route?.points.length ?? 0
    known.delete(id)
  }

  /** Vergisst, was lange nicht im Bild war, und bei vollem Speicher auch, was es gerade nicht mehr ist. */
  function tidy(now: number) {
    for (const [id, { seen }] of known) if (now - seen > KEEP_MS) forget(id)
    if (points < MOST_POINTS) return
    for (const [id, { seen }] of [...known].sort((a, b) => a[1].seen - b[1].seen)) {
      if (points < MOST_POINTS / 2 || now - seen < SPARE_MS) return
      forget(id)
    }
  }

  async function fetchWanted() {
    tidy(performance.now())
    // Die Linie des ausgewählten Fahrzeugs zuerst. Was danach noch im Bild ist, meldet sich mit dem nächsten Bild wieder.
    const whole = [...wanted].filter(([, wish]) => wish.whole).slice(0, WHOLE_BATCH)
    const batch = whole.length ? whole : [...wanted].slice(0, BATCH)
    wanted.clear()
    let pause = PAUSE_MS
    if (points < MOST_POINTS) {
      const meters = Math.max(FINE_METERS, Math.floor(Math.min(...batch.map(([, { limit }]) => limit)) / SPARE_DETAIL))
      try {
        const ways = new Map((await load(batch.map(([id]) => id), meters, !!whole.length)).map((w) => [w.id, w]))
        if (closed) return
        const now = performance.now()
        for (const [id, { version }] of batch) {
          const way = ways.get(id)
          forget(id)
          // Ohne Antwort ist das Fahrzeug gerade angekommen oder nicht mehr zu sehen. Erst eine neue Version lohnt eine neue Frage.
          known.set(id, {
            version: way?.version ?? version, route: way?.route, meters, whole: !!whole.length, seen: now,
            until: way?.exactMs === undefined ? Infinity : now + way.exactMs,
          })
          points += way?.route.points.length ?? 0
        }
        // Während der Anfrage haben sich dieselben noch einmal gemeldet.
        wanted.clear()
        changed()
      } catch {
        pause = RETRY_MS
      }
    }
    if (!closed) timer = setTimeout(() => {
      if (wanted.size) void fetchWanted()
      else timer = undefined
    }, pause)
  }

  return {
    /**
     * Die beste bekannte Strecke. Reicht sie bei diesem Zoom nicht, kommt eine genauere nach.
     *
     * @param limit so weit darf sie neben der Straße liegen, `Infinity` außerhalb des Bildes
     * @param whole bis zum Ziel genau statt nur dort, wo das Fahrzeug gerade fährt
     */
    of<T extends Driving>(vehicle: T, limit: number, whole = false): T['route'] {
      const { route } = vehicle
      if (!route?.deviation) return route
      const last = known.get(vehicle.id)
      const exact = last?.version === vehicle.version ? last : undefined
      if (limit === Infinity) return exact?.route ?? route
      const now = performance.now()
      if (exact) exact.seen = now
      const enough = exact && (!exact.route || (exact.meters <= limit && exact.until - now > RENEW_MS && (exact.whole || !whole)))
      if (route.deviation > limit && !enough && !(last && last.version > vehicle.version)) {
        wanted.set(vehicle.id, { version: vehicle.version, limit, whole: whole || !!exact?.whole || !!wanted.get(vehicle.id)?.whole })
        timer ??= setTimeout(() => void fetchWanted(), 50)
      }
      return exact?.route ?? route
    },
    close() {
      closed = true
      clearTimeout(timer)
    },
  }
}
