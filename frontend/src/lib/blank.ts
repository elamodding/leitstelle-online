/** Beim Zuschneiden auf die Zeichenfläche steht die Kante um die Strichbreite über. */
const EDGE = 3
/**
 * Bleibt von einer zugeschnittenen Fläche mit Löchern im Bild nichts übrig? So ist es bei der Verdunkelung rund um Deutschland,
 * sobald nur noch Deutschland zu sehen ist: Rechteck und Loch decken dann beide genau das ganze Bild ab.
 */
export function isBlank(parts: { x: number; y: number }[][], min: { x: number; y: number }, max: { x: number; y: number }): boolean {
  let covers = 0
  for (const part of parts) {
    let area = 0
    for (let i = 0; i < part.length; i++) {
      const a = part[i]!
      const b = part[(i + 1) % part.length]!
      const along = (['x', 'y'] as const).some((axis) => (a[axis] <= min[axis] + EDGE && b[axis] <= min[axis] + EDGE) || (a[axis] >= max[axis] - EDGE && b[axis] >= max[axis] - EDGE))
      // Diese Kante läuft durchs Bild.
      if (!along) return false
      area += a.x * b.y - b.x * a.y
    }
    if (Math.abs(area) / 2 > ((max.x - min.x) * (max.y - min.y)) / 2) covers++
  }
  return covers % 2 === 0
}
