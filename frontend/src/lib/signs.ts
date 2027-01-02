import type { Camera } from './camera'
import { worldX, worldY } from './camera'
import { type Figure, fits } from './stamps'
import type { StandIn } from './standIns'
import type { Surface } from './surface'

/** Ein ruhendes Zeichen auf der Karte: Wache, Krankenhaus oder Schule. */
export interface Sign<T extends StandIn = StandIn> {
  marker: T
  lat: number
  lon: number
  figure: Figure
  /** Halbe Breite zum Anklicken. */
  half: number
  /** Liegt über Zeichen mit kleinerem Wert, sonst liegt weiter unten weiter vorn. */
  rank: number
  /** Baut sich gerade sichtbar auf und steht solange nur als echtes Zeichen da. */
  alone?: boolean
}
interface Placed<T extends StandIn> extends Sign<T> { x: number; y: number }

/** So weit ragt die Fläche über das Bild, im Verhältnis zu dessen Größe. Erst dahinter muss sie ergänzt werden. */
const MARGIN = 0.3
/** Beim Zoomen entsteht sie ohnehin mit jedem Bild neu. */
const HASTY_MARGIN = 0.05
/** Platz für Schatten und Umriss. */
const ROOM = 12

/** Alle ruhenden Zeichen auf einer Fläche. Beim Verschieben wandert sie als Ganzes mit, gezeichnet wird nur, wenn sich etwas ändert. */
export function signField<T extends StandIn>(surface: Surface) {
  let signs: Placed<T>[] = []
  let dirty = true
  let drawn: { zoom: number; left: number; top: number; right: number; bottom: number; ratio: number } | undefined
  /** Es fehlten noch Bilder oder nur ein Ersatz war da. */
  let partial = false

  return {
    set(all: Sign<T>[]) {
      signs = all.map((s) => ({ ...s, x: worldX(s.lon), y: worldY(s.lat) })).sort((a, b) => a.rank - b.rank || a.y - b.y)
      dirty = true
    },
    touch: () => void (dirty = true),
    figures: () => new Set(signs.map((s) => s.figure)),
    /** Ein neues Bild liegt bereit. */
    arrived: () => void (dirty ||= partial),

    /** @param left linker Rand des Kartenausschnitts in der Kartenebene, ebenso `top` */
    draw(camera: Camera, left: number, top: number, width: number, height: number, ratio: number, now: number, moving: boolean) {
      const same = drawn && !dirty && !surface.blank && drawn.ratio === ratio && drawn.zoom === camera.zoom
      const [west, north] = [camera.x + left, camera.y + top]
      if (same && west >= drawn!.left && north >= drawn!.top && west + width <= drawn!.right && north + height <= drawn!.bottom) return
      if (surface.busy) return
      const margin = moving ? HASTY_MARGIN : MARGIN
      const [aside, above] = [Math.round(width * margin), Math.round(height * margin)]
      const shot = surface.begin(camera, left - aside, top - above, width + 2 * aside, height + 2 * above, ratio)
      const scale = 2 ** camera.zoom
      partial = false
      for (const { x, y, half, figure, alone } of signs) {
        const [wx, wy] = [x * scale, y * scale]
        const [across, down] = [aside + half + ROOM, above + half + ROOM]
        if (alone || wx < west - across || wy < north - down || wx > west + width + across || wy > north + height + down) continue
        const made = surface.add(figure, 0, (wx - shot.left) * shot.ratio, (wy - shot.top) * shot.ratio, 0, shot.ratio, now)
        if (!made || !fits(made, shot.ratio)) partial = true
      }
      surface.finish()
      dirty = false
      drawn = { zoom: camera.zoom, left: west - aside, top: north - above, right: west + width + aside, bottom: north + height + above, ratio }
    },

    clear() {
      if (!drawn) return
      drawn = undefined
      surface.clear()
    },

    /** Das oberste Zeichen an dieser Stelle der Kartenebene. */
    at(camera: Camera, px: number, py: number, reach: number): T | undefined {
      const scale = 2 ** camera.zoom
      let best: T | undefined
      let least = Infinity
      for (const { x, y, half, marker, alone } of signs) {
        const [dx, dy] = [Math.abs(x * scale - camera.x - px), Math.abs(y * scale - camera.y - py)]
        if (alone || dx > half + reach || dy > half + reach) continue
        // Mit dem Finger zählt das nächste, mit der Maus das oberste.
        const distance = reach ? Math.hypot(dx, dy) : 0
        if (distance <= least) [best, least] = [marker, distance]
      }
      return best
    },

    *inside(camera: Camera, left: number, top: number, width: number, height: number): Generator<T> {
      const scale = 2 ** camera.zoom
      for (const { x, y, marker } of signs) {
        const [px, py] = [x * scale - camera.x - left, y * scale - camera.y - top]
        if (px >= 0 && py >= 0 && px <= width && py <= height) yield marker
      }
    },
  }
}
