import { containerOf, type Loading, LOADED } from './container'
import { EQUIPMENT_WIDTHS, extentOf, mapWidth, mirrored, packHitch, packVehicleIcon, pictureHtml } from './graphics'
import { containerIcon, trailerIcon, uploadedIcon, vehicleIcon } from './icons'
import { AXLE, hitchOf, MIDDLE, trailerOf, trailerTransform, type Tow } from './trailer'
import type { EquipmentLook, EquipmentType, Org, Picture, Vehicle, VehicleLook } from './types'

/** Fahrzeug mit allem, was daran hängt oder darauf steht. Karte und Vorschau im Grafikpack zeichnen es gleich. */
export interface RigParts {
  icon?: string
  org: Org
  /** Luftfahrzeug, es hat kein Blaulicht. */
  air?: boolean
  look?: VehicleLook
  trailer?: { key: string; look?: EquipmentLook }
  container?: { key: string; look?: EquipmentLook }
}

/** Fertig gezeichnetes Gespann mit den Maßen, die es zum Bewegen braucht. */
export interface Rig {
  html: string
  /** Das Fahrzeug steht aufrecht und dreht sich nicht mit. */
  upright: boolean
  /** Abstand der Kupplung von der Mitte des Fahrzeugs, nur mit Anhänger. */
  hitch?: number
  /** Von der Kupplung bis zur Mitte und bis zur Achse des Anhängers. */
  middle: number
  axle: number
  /** Anhänger von der Seite. `behind`: fester Platz hinter einem aufrechten Fahrzeug. */
  sideTrailer?: { right: boolean; behind?: { x: number; y: number } }
  /** Der Abrollbehälter ist zu sehen und wird vor der Abfahrt aufgezogen. */
  loads: boolean
  /** Richtung im Bild, in die ein aufrechtes Fahrzeug schaut. */
  right?: boolean
  /** Diese Ansicht fehlt dem eigenen Bild an diesem Fahrzeug, `fit`: Das Zeichen des Fahrzeugs hat keinen Platz dafür. */
  missing?: 'side' | 'top' | 'fit'
}

/** So weit hinter der Mitte des Fahrzeugs sitzt ein Behälter, im Verhältnis zur Länge. */
const BED = 0.13
/** So hoch über dem Boden steht er von der Seite, im Verhältnis zur Höhe des Fahrzeugs. */
const DECK = 0.3

/** Platz eines eigenen Bildes am Gespann, gegenüber der Mitte. */
export interface Placed { picture: Picture; width: number; x: number; y: number; flip?: boolean }

const part = ({ picture, width, x, y, flip }: Placed) =>
  `<div class="rig-part" style="translate:calc(-50% + ${x.toFixed(2)}px) calc(-50% + ${y.toFixed(2)}px)${flip ? ';scale:-1 1' : ''}">${pictureHtml(picture, width)}</div>`

/** Der Abrollbehälter auf dem Fahrzeug: ein eigenes Bild oder `drawn`, der mitgelieferte. */
export function loadOf(parts: RigParts): Placed | 'drawn' | undefined {
  const { container, look } = parts
  if (!container || (!look && uploadedIcon(parts.icon))) return undefined
  const own = container.look
  if (look?.side && !look.top) {
    if (!own?.side) return undefined
    const { width: truck, height } = extentOf(look.side, 'side')
    return {
      picture: own.side, width: mapWidth(own.side, 'side', EQUIPMENT_WIDTHS.CONTAINER), x: (look.side.right ? -1 : 1) * (truck * BED + own.sideShift),
      y: height / 2 - height * DECK - extentOf(own.side, 'side', EQUIPMENT_WIDTHS.CONTAINER).height / 2 - own.lift, flip: own.side.right !== look.side.right,
    }
  }
  if (own?.top) {
    const length = look?.top ? extentOf(look.top, 'top').height : 30
    return { picture: own.top, width: mapWidth(own.top, 'top', EQUIPMENT_WIDTHS.CONTAINER), x: own.aside, y: length * BED + own.shift }
  }
  // Auf ein hochgeladenes Bild passt der gezeichnete Behälter nicht.
  return look ? undefined : 'drawn'
}

/** Das eigene Bild des Anhängers, von der Seite oder von oben. Leer beim mitgelieferten. */
export function trailerPart({ trailer }: RigParts, rig: Rig): Placed | undefined {
  const own = trailer?.look
  if (rig.sideTrailer) return { picture: own!.side!, width: mapWidth(own!.side!, 'side', EQUIPMENT_WIDTHS.TRAILER), x: 0, y: 0 }
  return own?.top && { picture: own.top, width: mapWidth(own.top, 'top', EQUIPMENT_WIDTHS.TRAILER), x: own.aside, y: 0 }
}

export function rigOf(parts: RigParts): Rig {
  const { look, icon, org, trailer } = parts
  const placed = loadOf(parts)
  const load = !placed ? '' : placed === 'drawn' ? containerIcon(parts.container!.key) : `<div class="container-load">${part(placed)}</div>`
  const side = look && !look.top ? look.side : undefined
  const upright = !!side || (!look && !!uploadedIcon(icon))
  const rig: Rig = {
    html: look ? packVehicleIcon(look, load, parts.air) : vehicleIcon(icon, org, load),
    upright, middle: MIDDLE, axle: AXLE, loads: !!load, right: side?.right,
  }
  const drawn = (trailer ?? parts.container)?.look
  if (drawn && !trailer && !look && uploadedIcon(icon)) rig.missing = 'fit'
  else if (drawn && upright && !drawn.side) rig.missing = 'side'
  else if (drawn && !upright && !drawn.top && !(trailer && drawn.side)) rig.missing = 'top'
  if (!trailer) return rig
  rig.hitch = (look && packHitch(look)) ?? hitchOf(icon)
  const own = trailer.look
  const flat = own?.side && (upright || !own.top) ? own.side : undefined
  if (flat) {
    rig.sideTrailer = { right: flat.right }
    const place = extentOf(flat, 'side', EQUIPMENT_WIDTHS.TRAILER)
    rig.middle = place.width / 2 + own!.sideShift
    if (upright) {
      const truck = side ? extentOf(side, 'side') : { width: 26, height: 26 }
      rig.sideTrailer.behind = { x: truck.width / 2 + place.width / 2 + own!.sideShift, y: (truck.height - place.height) / 2 - own!.lift }
    }
  } else if (own?.top) {
    rig.middle = extentOf(own.top, 'top', EQUIPMENT_WIDTHS.TRAILER).height / 2 + own.shift
  }
  const picture = trailerPart(parts, rig)
  rig.html += picture ? `<div class="trailer">${part(picture)}</div>` : trailerIcon(trailer.key, org)
  rig.axle = Math.max(4, rig.middle + AXLE - MIDDLE)
  return rig
}

/** Was ein Fahrzeug gerade zieht und trägt, mit dem Aussehen aus dem Pack. */
export function partsOf(vehicle: Vehicle, types: Map<number, EquipmentType>, look: (key: string) => EquipmentLook | undefined): Pick<RigParts, 'trailer' | 'container'> {
  const named = (type?: EquipmentType) => type && { key: type.key, look: look(type.key) }
  return { trailer: named(trailerOf(vehicle, types)), container: named(containerOf(vehicle, types)) }
}

/** Näher als 18 gibt es keine eigenen Kacheln, die Karte vergrößert dann die letzte Stufe. */
export const TILE_ZOOM = 18
export const MAX_ZOOM = 20
/** Beim Mitfahren so nah heran, dass Fahrzeug und Straße zusammenpassen. */
export const RIDE_ZOOM = 18

/**
 * Aus der Nähe sind Fahrzeuge größer zu sehen, aber nicht viel größer als die Straße unter ihnen. Ein Zeichen von 60 m Länge
 * bräuchte bei 100 km/h über zwei Sekunden für die eigene Länge und schiene zu kriechen.
 * @param large Zeichen wie früher, leichter zu treffen, dafür wirkt jede Fahrt langsamer
 */
export function vehicleScaleAt(zoom: number, large = false): number {
  if (large) return Math.min(2.2, Math.max(1, 1 + (zoom - 14) * 0.3))
  return zoom <= RIDE_ZOOM ? Math.min(1.25, Math.max(1, 1 + (zoom - 14) * 0.125)) : Math.min(3.4, 1.25 * 1.65 ** (zoom - RIDE_ZOOM))
}

export interface RigPose { heading: number; loading?: Loading; tow?: Tow }

/** Bringt ein gezeichnetes Gespann in seine Lage. @param element Rahmen um `html` */
export function poseRig(element: HTMLElement, rig: Rig, { heading, loading = LOADED, tow }: RigPose) {
  const body = element.firstElementChild as HTMLElement | null
  if (!body) return
  // 1 = fährt auf dem Bildschirm nach rechts. Fast genau nach Norden oder Süden bleibt es, wie es war.
  const before = element.dataset.facing
  const facing = mirrored(heading, true, before === '-1') ? -1 : 1
  if (before !== String(facing)) element.dataset.facing = String(facing)
  if (!rig.upright) body.style.transform = `rotate(${heading}deg)${loading.truck ? ` translateY(${loading.truck.toFixed(2)}px)` : ''}`
  else if (rig.right !== undefined) {
    body.firstElementChild?.classList.toggle('mirrored', (facing === 1) !== rig.right)
    body.style.transform = loading.truck ? `translateX(${(-facing * loading.truck).toFixed(2)}px)` : ''
  }
  // Aufgeladen ändert sich nichts mehr. Leaflet baut das Zeichen beim Ein- und Ausblenden neu, dann fehlt die Marke.
  if (rig.loads && (loading !== LOADED || !element.dataset.loaded)) {
    element.dataset.loaded = loading === LOADED ? '1' : ''
    element.classList.toggle('reversing', loading.reversing)
    const box = element.querySelector<HTMLElement>('.container-load')
    const back = rig.right === undefined ? `0, ${loading.box.toFixed(2)}px` : `${(loading.box * (rig.right ? -1 : 1)).toFixed(2)}px, 0`
    if (box) box.style.transform = `translate(${back}) scale(${loading.scale.toFixed(3)})`
    const arm = element.querySelector<SVGElement>('.hook-arm')
    if (arm) arm.style.transform = `translateY(${(loading.arm * 9).toFixed(2)}px)`
  }
  if (rig.hitch === undefined || !tow) return
  const trailer = element.querySelector<HTMLElement>('.trailer')
  if (!trailer) return
  const flat = rig.sideTrailer
  if (!flat) {
    trailer.style.transform = trailerTransform(tow, heading, rig.hitch, rig.middle)
    return
  }
  const flip = (facing === 1) !== flat.right ? ' scaleX(-1)' : ''
  trailer.style.transform = flat.behind ? `translate(${(-facing * flat.behind.x).toFixed(2)}px, ${flat.behind.y.toFixed(2)}px)${flip}`
    : trailerTransform(tow, heading, rig.hitch, rig.middle, false) + flip
}
