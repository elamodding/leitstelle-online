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
/** Wählbares Arbeitstempo am Einsatzort. */
export const WORK_TEMPOS = [0.5, 0.75, 1, 1.5, 2, 3, 5]
export const WAITING_LIMITS = [0, 3, 5, 10, 20]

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
