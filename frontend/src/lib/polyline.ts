/** Liest eine verdichtete Linie: je Punkt die Abstände zum Punkt davor, je fünf Bit ein Zeichen, vier Nachkommastellen. */
export function decodePath(text: string): [number, number][] {
  const points: [number, number][] = []
  const last = [0, 0]
  let at = 0
  while (at < text.length) {
    for (const axis of [0, 1]) {
      let value = 0
      let shift = 0
      let part: number
      do {
        part = text.charCodeAt(at++) - 63
        value |= (part & 31) << shift
        shift += 5
      } while (part >= 32)
      last[axis] += value & 1 ? ~(value >> 1) : value >> 1
    }
    points.push([last[0] / 10_000, last[1] / 10_000])
  }
  return points
}
