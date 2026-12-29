/** Wählbare Häufigkeiten neuer Einsätze. Der Server lässt nur diese zu, dazu 0 für die Pause. */
export const SPEEDS = [
  { value: 0.25, label: 'Sehr ruhig' },
  { value: 0.5, label: 'Ruhig' },
  { value: 0.75, label: 'Gemütlich' },
  { value: 1, label: 'Normal' },
  { value: 1.5, label: 'Zügig' },
  { value: 2, label: 'Schnell' },
  { value: 3, label: 'Sehr schnell' },
  { value: 5, label: 'Stressig' },
  { value: 10, label: 'Ausnahmezustand' },
]
const OPEN_LIMITS = [1, 2, 3, 5, 8, 10, 15, 20, 25, 30, 40, 50, 75, 100, 150, 200, 300, 500]
/** Wählbare eigene Höchstzahlen, soweit die Wachen überhaupt mehr zulassen. Die schon gewählte bleibt immer dabei. */
export const openLimits = (stations: number, chosen: number) =>
  [...new Set([...OPEN_LIMITS.filter((n) => n < stations), ...(chosen ? [chosen] : [])])].sort((a, b) => a - b)
/** Was gerade gilt: die eigene Grenze, höchstens aber die der Wachen. */
export const openLimit = (stations: number, chosen: number) => (chosen ? Math.min(chosen, stations) : stations)

/** Stufen bis zur Grenze des Servers. Eine schon gewählte bleibt sichtbar, auch wenn die Grenze inzwischen niedriger liegt. */
export const allowed = (values: number[], max: number, chosen: number) => values.filter((v) => v <= max || v === chosen)

export const factorText = (value: number) => `${value.toLocaleString('de-DE')}x`
export const speedText = (speed: number) => (speed ? factorText(speed) : 'Pause')

/** Häufigkeit nach einer Pause: die vorher gewählte, soweit es sie noch gibt. */
export function resumeSpeed(stored: string | null, max: number): number {
  const speed = Number(stored)
  return speed <= max && SPEEDS.some((s) => s.value === speed) ? speed : 1
}

/** Mittlerer Abstand neuer Einsätze, grob gerundet, z. B. „2,5 Minuten“. */
export function gapText(seconds: number): string {
  if (seconds < 90) return `${seconds < 20 ? Math.max(1, Math.round(seconds)) : Math.round(seconds / 5) * 5} Sekunden`
  return `${(Math.round(seconds / 30) / 2).toLocaleString('de-DE')} Minuten`
}
