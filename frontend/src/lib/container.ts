import type { EquipmentType, Vehicle } from './types'

/** Abstände in Bildpunkten bei einfacher Größe. So weit vor dem Behälter steht das Fahrzeug, bevor es zurücksetzt. */
const AHEAD = 20
/** So weit hinter seinem Platz auf dem Fahrzeug steht der Behälter am Boden. */
const BEHIND = 15

/** Der Abrollbehälter, den ein Fahrzeug mitnimmt. */
export const containerOf = (vehicle: Vehicle, types: Map<number, EquipmentType>) =>
  vehicle.equipment.map((id) => types.get(id)).find((t) => t?.kind === 'CONTAINER')

/** Ein Augenblick des Aufziehens. */
export interface Loading {
  /** Fahrzeug gegenüber der Abfahrtsstelle, positiv = rückwärts. */
  truck: number
  /** Behälter gegenüber seinem Platz auf dem Fahrzeug, positiv = dahinter. */
  box: number
  /** Ausgefahrener Hakenarm, 0 bis 1. */
  arm: number
  /** 1 = aufgeladen, am Boden wirkt der Behälter etwas kleiner. */
  scale: number
  reversing: boolean
}

export const LOADED: Loading = { truck: 0, box: 0, arm: 0, scale: 1, reversing: false }

const between = (value: number, from: number, to: number) => Math.min(1, Math.max(0, (value - from) / (to - from)))
const ease = (x: number) => x * x * (3 - 2 * x)

/**
 * Ablauf wie am echten Wechsellader: zurücksetzen, Haken ausfahren, einhängen, Behälter aufziehen, ablegen.
 *
 * @param progress 0 = Beginn, 1 = Abfahrt
 */
export function loadingAt(progress: number): Loading {
  if (progress >= 1) return LOADED
  const back = ease(between(progress, 0.05, 0.35))
  const reach = ease(between(progress, 0.38, 0.5))
  const pull = ease(between(progress, 0.55, 0.92))
  const truck = -AHEAD * (1 - back)
  return {
    truck,
    // Bis der Haken greift, steht der Behälter fest am Boden, auch wenn sich das Fahrzeug bewegt.
    box: BEHIND * (1 - pull) - truck,
    arm: reach * (1 - pull),
    // Beim Kippen kommt er dem Betrachter kurz entgegen.
    scale: 0.94 + 0.06 * pull + 0.07 * Math.sin(Math.PI * pull),
    reversing: progress > 0.05 && progress < 0.35,
  }
}
