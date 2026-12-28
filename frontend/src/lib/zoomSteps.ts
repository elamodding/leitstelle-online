/** So viele Bildpunkte am Mausrad sind eine ganze Zoomstufe. Ein Raster dreht damit gut eine halbe Stufe weiter. */
const PX_PER_LEVEL = 80
/** Zwei Finger auf dem Trackpad melden sich mit gedrückter Strg-Taste und viel kleineren Werten. */
const PINCH_PX_PER_LEVEL = 70
/** Mehr dreht ein einzelnes Ereignis nicht, manche Mäuse melden sehr große Sprünge. */
const MOST_PER_EVENT = 0.7
/** Nach dieser Zeit sind knapp zwei Drittel des Weges zum Ziel geschafft. */
const EASE_MS = 80
const CLOSE_ENOUGH = 0.004

/** Um wie viele Stufen ein Dreh am Mausrad oder eine Geste auf dem Trackpad zoomt. */
export function wheelSteps(delta: number, pinchPx: number | undefined): number {
  const steps = pinchPx === undefined ? delta / PX_PER_LEVEL : -pinchPx / PINCH_PX_PER_LEVEL
  return Math.min(MOST_PER_EVENT, Math.max(-MOST_PER_EVENT, steps))
}

/** Ein Bild weiter auf dem Weg zum Ziel, am Ende genau darauf. */
export function glide(zoom: number, goal: number, passed: number): number {
  const next = goal + (zoom - goal) * Math.exp(-passed / EASE_MS)
  return Math.abs(goal - next) < CLOSE_ENOUGH ? goal : next
}
