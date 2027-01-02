import { BRAKING, type DrawnRig, EMERGENCY, FLYING, MIRRORED, NIGHT, type Piece, STILL } from './figures'
import { mirrored } from './graphics'
import type { Rig } from './rig'
import type { Surface } from './surface'
import { trailerAt, type Tow } from './trailer'

export interface Ride { heading: number; tow?: Tow; /** 1 = schaut auf dem Bildschirm nach rechts. */ facing: 1 | -1; emergency: boolean; braking: boolean; flying: boolean }
/** Was für alle Zeichen dieses Bildes gilt. */
export interface Light { night: boolean; still: boolean; time: number }

export const flagsOf = ({ emergency, braking, flying }: Pick<Ride, 'emergency' | 'braking' | 'flying'>, { night, still }: Light) =>
  (emergency ? EMERGENCY : 0) | (braking ? BRAKING : 0) | (flying ? FLYING : 0) | (night ? NIGHT : 0) | (still ? STILL : 0)

/** Fast genau nach Norden oder Süden schaut es weiter in die Richtung von eben. */
export const facingOf = (heading: number, before: 1 | -1 | undefined): 1 | -1 => (mirrored(heading, true, before === -1) ? -1 : 1)

/**
 * Setzt ein Gespann auf die Fläche, genauso wie `poseRig` das echte Zeichen stellt.
 *
 * @param x     Mitte des Fahrzeugs in echten Bildpunkten der Fläche, ebenso `y`
 * @param pixel echte Bildpunkte je Maß des Zeichens
 * @returns ob es schon zu sehen ist
 */
export function drawRig(on: Surface, drawn: DrawnRig, rig: Rig, ride: Ride, light: Light, x: number, y: number, pixel: number, now: number, alpha = 1): boolean {
  const { heading, tow, facing } = ride
  const flags = flagsOf(ride, light)
  if (drawn.trailer && rig.hitch !== undefined && tow) {
    const flat = rig.sideTrailer
    const at = flat?.behind ? { x: -facing * flat.behind.x, y: flat.behind.y } : trailerAt(tow, heading, rig.hitch, rig.middle)
    place(drawn.trailer, flat && (facing === 1) !== flat.right ? flags | MIRRORED : flags, x + at.x * pixel, y + at.y * pixel, flat ? 0 : tow.heading)
  }
  const flip = rig.upright && rig.right !== undefined && (facing === 1) !== rig.right
  const turn = rig.upright ? 0 : heading
  const sin = Math.sin((turn * Math.PI) / 180)
  const cos = Math.cos((turn * Math.PI) / 180)
  let there = false
  for (const piece of drawn.pieces) {
    const { rotor } = piece
    if (!rotor) {
      there = place(piece, flip ? flags | MIRRORED : flags, x, y, turn) || there
      continue
    }
    const dx = (flip ? -rotor.x : rotor.x) * pixel
    const dy = rotor.y * pixel
    const spun = rotor.turn(flags, light.time)
    place(piece, flags, x + dx * cos - dy * sin, y + dx * sin + dy * cos, turn + (flip ? -spun : spun), (flip ? -1 : 1) * rotor.width(flags, light.time))
  }
  return there

  function place(piece: Piece, state: number, px: number, py: number, degrees: number, width = 1) {
    return !!on.add(piece.figure, piece.state(state, light.time), px, py, degrees, pixel, now, alpha, width)
  }
}
