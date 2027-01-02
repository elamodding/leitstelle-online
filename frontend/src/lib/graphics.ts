import type { Designs, EquipmentLook, Light, PackContent, Picture, Rotor, Tune, VehicleLook } from './types'

/** So viele Takte hat ein Blitzmuster. */
export const STEPS = 16
/** Länge eines Fahrzeugs von oben und Breite der Seitenansicht auf der Karte, jeweils bei Größe 1. */
const TOP_LENGTH = 30
const SIDE_WIDTH = 44
/** Dieselben Maße für Anhänger und Abrollbehälter. */
export const EQUIPMENT_WIDTHS = { TRAILER: { top: 26, side: 34 }, CONTAINER: { top: 16, side: 27 } }
/** So weit lassen sich Anhänger und Behälter verschieben, und so klein und groß wird ein Bild auf der Karte. */
export const MAX_SHIFT = 40
export const MIN_SIZE = 0.2
export const MAX_SIZE = 4
export const PLAIN: Tune = { stretch: 1, turn: 0, bright: 1, contrast: 1, saturation: 1, hue: 0 }

export const imageUrl = (id: string) => `/api/v1/graphics/images/${id}`
export const emptyContent = (): PackContent => ({ vehicles: {}, equipment: {}, icons: {}, banners: {} })

/** Was in einem Pack auf einmal bearbeitet wird. */
export interface PackState { name: string; description: string; content: PackContent }

/**
 * Führt eigene Änderungen mit denen anderer zusammen. Haben beide dasselbe geändert, gilt die eigene.
 * `usable`: Bilder, die der Server noch annimmt. Eine eigene Änderung mit einem anderen Bild fällt weg.
 */
export function mergePacks(base: PackState, mine: PackState, theirs: PackState, usable: (image: string) => boolean = () => true): PackState {
  const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b)
  const part = <T,>(b: Record<string, T>, m: Record<string, T>, t: Record<string, T>, pick: (mine: T, their: T | undefined) => T | undefined) => {
    const result: Record<string, T | undefined> = { ...t }
    for (const key of new Set([...Object.keys(b), ...Object.keys(m)])) {
      if (same(b[key], m[key])) continue
      if (key in m) result[key] = pick(m[key]!, t[key])
      else delete result[key]
    }
    return Object.fromEntries(Object.entries(result).filter(([, value]) => value)) as Record<string, T>
  }
  const views = <T extends VehicleLook>(b: Record<string, T>, m: Record<string, T>, t: Record<string, T>) =>
    // Beide Ansichten und jeder Abstand zählen für sich.
    Object.fromEntries([...new Set([b, m, t].flatMap((p) => Object.keys(p)))].map((key) => {
      const fields = [...new Set([b[key], m[key], t[key]].flatMap((look) => Object.keys(look ?? {})))] as (keyof T)[]
      return [key, Object.fromEntries(fields.map((field) => {
        const [was, my, their] = [b[key]?.[field], m[key]?.[field], t[key]?.[field]]
        if (same(was, my)) return [field, their]
        return [field, field === 'side' || field === 'top' ? view(my as Picture | undefined, their as Picture | undefined) : my ?? their ?? 0]
      })) as unknown as T] as const
    }).filter(([, look]) => look.side || look.top)) as Record<string, T>
  const image = (mine: string, their: string | undefined) => (usable(mine) ? mine : their)
  // Fehlt das Hauptbild, gilt die andere Ansicht. Fehlt nur ein Bild der Animation, fällt nur das weg.
  const view = (mine: Picture | undefined, their: Picture | undefined) => {
    if (!mine || imagesOf(mine).every(usable)) return mine
    if (!usable(mine.image) || !mine.motion) return their
    return { ...mine, motion: { ...mine.motion, frames: mine.motion.frames.filter(usable), rotors: mine.motion.rotors.map((r) => (r.image && !usable(r.image) ? { ...r, image: undefined } : r)) } }
  }
  return {
    name: mine.name === base.name ? theirs.name : mine.name,
    description: mine.description === base.description ? theirs.description : mine.description,
    content: {
      vehicles: views(base.content.vehicles, mine.content.vehicles, theirs.content.vehicles),
      equipment: views(base.content.equipment, mine.content.equipment, theirs.content.equipment),
      icons: part(base.content.icons, mine.content.icons, theirs.content.icons, image),
      banners: part(base.content.banners, mine.content.banners, theirs.content.banners, image),
    },
  }
}

/** Blitzmuster zum Auswählen. */
export const PRESETS: { name: string; pattern: string }[] = [
  { name: 'Doppelblitz links', pattern: '1101100000000000' },
  { name: 'Doppelblitz rechts', pattern: '0000000011011000' },
  { name: 'Dreifachblitz links', pattern: '1010100000000000' },
  { name: 'Dreifachblitz rechts', pattern: '0000000010101000' },
  { name: 'Wechsel links', pattern: '1111111100000000' },
  { name: 'Wechsel rechts', pattern: '0000000011111111' },
  { name: 'Frontblitzer', pattern: '1000100010001000' },
  { name: 'Drehspiegel', pattern: '1110000011100000' },
  { name: 'Dauerlicht', pattern: '1111111111111111' },
]

/** Um einen halben Durchgang versetzt, damit zwei Leuchten im Wechsel blitzen. */
export const opposite = (pattern: string) => pattern.slice(STEPS / 2) + pattern.slice(0, STEPS / 2)

let sheet: CSSStyleSheet | undefined
const known = new Set<string>()

/** Legt für jedes Muster einmal eine Animation an, danach blinkt es ohne Rechenarbeit im Spiel. */
function animationOf(pattern: string): string {
  const name = `light-${parseInt(pattern, 2).toString(16)}`
  if (!known.has(name)) {
    known.add(name)
    sheet ??= document.head.appendChild(document.createElement('style')).sheet!
    sheet.insertRule(`@keyframes ${name} {${[...pattern].map((on, i) => `${(i * 100) / STEPS}% { opacity: ${on} }`).join('')}}`)
  }
  return name
}

/** Alle Werte sind Zahlen oder vom Server geprüft: Farbe `#rrggbb`, Muster aus 0 und 1. */
export const lightStyle = (light: Light, cycle: number) =>
  `left:${light.x * 100}%;top:${light.y * 100}%;width:${light.size * 100}%;--size:${light.size};color:${light.color};`
  + `animation:${animationOf(light.pattern)} ${cycle}ms steps(1) infinite`
export const lightClass = (light: Light) => `light light-${light.shape.toLowerCase()}${light.when ? ` on-${light.when.toLowerCase()}` : ''}`

/** Ist es in Deutschland gerade dunkel? Dann brennen die Leuchten, die nur nachts an sind. */
const CLOCK = new Intl.DateTimeFormat('de-DE', { hour: 'numeric', hourCycle: 'h23', timeZone: 'Europe/Berlin' })
export function isNight(now: number): boolean {
  const hour = Number(CLOCK.formatToParts(now).find((p) => p.type === 'hour')?.value)
  return hour < 7 || hour >= 19
}

/** Farben und gestreckte Höhe eines nachbearbeiteten Bildes. */
export const tuneStyle = ({ tune }: Picture) =>
  (tune ? `object-fit:fill;filter:brightness(${tune.bright}) contrast(${tune.contrast}) saturate(${tune.saturation}) hue-rotate(${tune.hue}deg);` : '')
/** Höhe im Verhältnis zur Breite, so wie das Bild zu sehen ist. */
export const tallness = (picture: Picture) => picture.ratio * (picture.tune?.stretch ?? 1)

/** Alle Bilder, aus denen eine Ansicht besteht. */
export const imagesOf = (picture: Picture) =>
  [picture.image, ...(picture.motion?.frames ?? []), ...(picture.motion?.rotors ?? []).flatMap((r) => r.image ?? [])]

/** Legt für jede Zahl von Bildern einmal die Animation an, in der eins nach dem anderen zu sehen ist. */
function framesOf(count: number): string {
  const name = `frames-${count}`
  if (!known.has(name)) {
    known.add(name)
    sheet ??= document.head.appendChild(document.createElement('style')).sheet!
    sheet.insertRule(`@keyframes ${name} { 0% { opacity: 1 } ${(100 / count).toFixed(3)}%, 100% { opacity: 0 } }`)
  }
  return name
}
/** Erst im Flug läuft die Bildfolge, am Boden ist nur das erste Bild zu sehen. */
function frameStyle(picture: Picture, index: number): string {
  const { frames, frameMs } = picture.motion!
  const count = frames.length + 1
  return `--frames:${framesOf(count)} ${count * frameMs}ms steps(1) ${(index - count) * frameMs}ms infinite`
}

/** Gezeichneter Rotor, von oben als Stern, genau von der Seite als Strich. */
export function rotorSvg(rotor: Rotor): string {
  if (rotor.flat) return '<svg viewBox="0 0 100 100"><path d="M2 49h96v2H2z" fill="currentColor"/><path d="M45 46h10v8H45z" fill="currentColor"/></svg>'
  const blades = Array.from({ length: rotor.blades }, (_, i) => `<path d="M48.4 50 47.2 4q2.8-3 5.6 0L51.6 50z" transform="rotate(${((360 * i) / rotor.blades).toFixed(2)} 50 50)"/>`).join('')
  return `<svg viewBox="0 0 100 100"><g fill="currentColor">${blades}<circle cx="50" cy="50" r="5"/></g></svg>`
}

/** Was sich im Flug bewegt. Alle Werte sind Zahlen oder vom Server geprüft. */
export function motionHtml(picture: Picture): string {
  const motion = picture.motion
  if (!motion) return ''
  return motion.frames.map((id, i) => `<img class="frame" src="${imageUrl(id)}" alt="" draggable="false" style="${tuneStyle(picture)}${frameStyle(picture, i + 1)}">`).join('')
    + motion.rotors.map((r) => `<span class="rotor${r.flat ? ' flat' : ''}" style="left:${r.x * 100}%;top:${r.y * 100}%;width:${r.size * 100}%;color:${r.color};--turn:${r.turnMs}ms">`
      + `${r.flat ? '' : '<i class="disc"></i>'}${r.image ? `<img src="${imageUrl(r.image)}" alt="" draggable="false">` : rotorSvg(r)}</span>`).join('')
}
/** Das erste Bild macht bei einer Bildfolge mit. */
export const baseStyle = (picture: Picture) => tuneStyle(picture) + (picture.motion?.frames.length ? frameStyle(picture, 0) : '')

/** @param inside liegt auf dem Bild und wird mit ihm gespiegelt */
export const pictureHtml = (picture: Picture, width: number, inside = '') =>
  `<div class="pack-picture" style="width:${width.toFixed(1)}px;aspect-ratio:1/${tallness(picture)}">${picture.tune?.turn ? `<div class="turned" style="rotate:${picture.tune.turn}deg">` : ''}<img src="${imageUrl(picture.image)}" alt="" draggable="false" class="base" style="${baseStyle(picture)}">`
  + `${motionHtml(picture)}${picture.lights.map((l) => `<i class="${lightClass(l)}" style="${lightStyle(l, picture.cycle)}"></i>`).join('')}${picture.tune?.turn ? '</div>' : ''}${inside}</div>`

/** Breite auf der Karte. Falsch herum fotografierte Bilder werden nicht größer als ein Fahrzeug lang ist. */
export const mapWidth = (picture: Picture, view: keyof VehicleLook, size = { top: TOP_LENGTH, side: SIDE_WIDTH }) =>
  size[view] * Math.min(1, 1 / picture.ratio) * picture.size

/** Platz, den ein Bild auf der Karte einnimmt, gestreckt und gedreht. */
export function extentOf(picture: Picture, view: keyof VehicleLook, size?: { top: number; side: number }) {
  const width = mapWidth(picture, view, size)
  const height = width * tallness(picture)
  const angle = ((picture.tune?.turn ?? 0) * Math.PI) / 180
  if (!angle) return { width, height }
  const [sin, cos] = [Math.abs(Math.sin(angle)), Math.abs(Math.cos(angle))]
  return { width: width * cos + height * sin, height: width * sin + height * cos }
}

/** Blaulicht an einem Luftfahrzeug, das es dort nicht gibt. Andere Farben und Leuchten mit eigenem Anlass bleiben. */
const isBlue = ({ color, when }: Light) => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(color.slice(i, i + 2), 16)) as [number, number, number]
  return !when && b > r + 60 && b > g + 30
}
export const withoutBlue = (picture: Picture): Picture => ({ ...picture, lights: picture.lights.filter((l) => !isBlue(l)) })
/** Lichter eines Luftfahrzeugs: links Rot, rechts Grün und ein weißer Blitz. Von der Seite ist nur die zugewandte zu sehen. */
function airLights(picture: Picture, view: keyof VehicleLook): string {
  if (picture.lights.length) return ''
  return (view === 'top' ? '<i class="air-light red" style="left:30%"></i><i class="air-light green" style="left:70%"></i>'
    : `<i class="air-light ${picture.right ? 'green' : 'red'}" style="left:50%"></i>`) + `<i class="air-light flash" style="top:${view === 'top' ? 92 : 20}%"></i>`
}

/**
 * Fahrzeug auf der Karte. Von oben dreht es sich mit, von der Seite steht es aufrecht und wird nur gespiegelt.
 *
 * @param load Abrollbehälter darauf
 * @param air  Luftfahrzeug, es hat kein Blaulicht
 */
export function packVehicleIcon(look: VehicleLook, load = '', air = false): string {
  const view = look.top ? 'top' : 'side'
  const picture = air ? withoutBlue(look[view]!) : look[view]!
  if (air) load += airLights(picture, view)
  if (look.top) return `<div class="pack">${pictureHtml(picture, mapWidth(picture, 'top'), load)}</div>`
  const side = picture
  return `<div class="pack upright">${pictureHtml(side, mapWidth(side, 'side'), load)}</div>`
}

/** Abstand der Anhängerkupplung von der Mitte des Bildes. */
export const packHitch = (look: VehicleLook) => (look.top ? extentOf(look.top, 'top').height / 2 - 1.5 : undefined)

/**
 * Soll ein Bild von der Seite gespiegelt sein? Fast genau nach Norden oder Süden bleibt es, wie es war, sonst klappte es in
 * jeder leichten Kurve um.
 */
export function mirrored(heading: number, right: boolean, before: boolean): boolean {
  const east = Math.sin((heading * Math.PI) / 180)
  return Math.abs(east) < 0.15 ? before : east > 0 !== right
}

export interface Looks {
  vehicle: (userId: number, buildingId: number, type?: string) => VehicleLook | undefined
  equipment: (userId: number, buildingId: number, type?: string) => EquipmentLook | undefined
  icon: (userId: number, buildingId: number, type?: string) => string | undefined
  banner: (userId: number, buildingId: number, type?: string) => string | undefined
}

/**
 * Wer sieht wie aus? Zuerst gilt, was an der Wache eingestellt ist, dann deren Pack, dann das Pack des Kontos.
 *
 * @param foreign auch die Gestaltung der anderen Verbundsmitglieder zeigen
 */
export function looksOf(designs: Designs, me: number | undefined, foreign: boolean): Looks {
  const packs = new Map(designs.packs.map((p) => [p.id, p.content]))
  const players = new Map(designs.players.filter((p) => foreign || p.userId === me).map((p) =>
    [p.userId, { pack: packs.get(p.packId ?? 0), stations: new Map(p.stations.map((s) => [s.buildingId, s])) }]))
  const find = <T>(userId: number, buildingId: number, own: 'icon' | 'banner' | undefined, pick: (content: PackContent) => T | undefined) => {
    const player = players.get(userId)
    const station = player?.stations.get(buildingId)
    const special = own && station?.[own]
    if (special) return special as T
    for (const content of [packs.get(station?.packId ?? 0), player?.pack]) {
      const found = content && pick(content)
      if (found) return found
    }
    return undefined
  }
  return {
    vehicle: (user, building, type = '') => find(user, building, undefined, (c) => c.vehicles[type]),
    equipment: (user, building, type = '') => find(user, building, undefined, (c) => c.equipment[type]),
    icon: (user, building, type = '') => find(user, building, 'icon', (c) => c.icons[type]),
    banner: (user, building, type = '') => find(user, building, 'banner', (c) => c.banners[type]),
  }
}

/** Bild für Listen und Fenster. Hat das Pack keine Seitenansicht, dann das von oben. */
export const pictureOf = (look?: VehicleLook) => look?.side ?? look?.top

/** Eine Handvoll Bilder, damit man ein Pack wiedererkennt. */
export const previewOf = (content: PackContent) =>
  [...Object.values(content.vehicles), ...Object.values(content.equipment)].map(pictureOf).filter((p) => !!p).slice(0, 4)

export function summaryOf(content: PackContent): string {
  const count = (n: number, one: string, many: string) => (n ? [`${n} ${n === 1 ? one : many}`] : [])
  return [
    ...count(Object.keys(content.vehicles).length, 'Fahrzeug', 'Fahrzeuge'),
    ...count(Object.keys(content.equipment).length, 'Anhänger oder Behälter', 'Anhänger und Behälter'),
    ...count(Object.keys(content.icons).length, 'Symbol', 'Symbole'),
    ...count(Object.keys(content.banners).length, 'Banner', 'Banner'),
  ].join(', ') || 'noch leer'
}
