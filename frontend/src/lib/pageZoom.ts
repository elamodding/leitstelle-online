/** Darunter ist die Schrift kaum noch lesbar. */
const SMALL = 0.6

/**
 * Wie stark der Browser die Seite verkleinert, 0,33 = auf ein Drittel. Das Fenster ist dann viel schmaler als der Platz, den die Seite zu haben glaubt.
 * Firefox zählt beides gleich, dort bleibt es bei 1.
 */
export function pageZoom(outer: number, inner: number): number {
  return outer > 0 && inner > 0 ? Math.min(1, outer / inner) : 1
}

/** @param accepted so klein wollte es der Spieler schon einmal haben, dann stört der Hinweis nur */
export function tooSmall(zoom: number, accepted: number): boolean {
  return zoom < SMALL && !(accepted > 0 && zoom > accepted - 0.05)
}
