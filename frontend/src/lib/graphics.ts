import type { Designs, Light, PackContent, Picture, VehicleLook } from './types'

/** So viele Takte hat ein Blitzmuster. */
export const STEPS = 16
/** Länge eines Fahrzeugs von oben und Breite der Seitenansicht auf der Karte, jeweils bei Größe 1. */
const TOP_LENGTH = 30
const SIDE_WIDTH = 44

export const imageUrl = (id: string) => `/api/v1/graphics/images/${id}`
export const emptyContent = (): PackContent => ({ vehicles: {}, icons: {}, banners: {} })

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
  const image = (mine: string, their: string | undefined) => (usable(mine) ? mine : their)
  const view = (mine: Picture | undefined, their: Picture | undefined) => (!mine || usable(mine.image) ? mine : their)
  return {
    name: mine.name === base.name ? theirs.name : mine.name,
    description: mine.description === base.description ? theirs.description : mine.description,
    content: {
      // Bei Fahrzeugen zählen beide Ansichten für sich.
      vehicles: Object.fromEntries([...new Set([base, mine, theirs].flatMap((p) => Object.keys(p.content.vehicles)))].map((key) => {
        const [b, m, t] = [base.content.vehicles[key], mine.content.vehicles[key], theirs.content.vehicles[key]]
        return [key, { side: same(b?.side, m?.side) ? t?.side : view(m?.side, t?.side), top: same(b?.top, m?.top) ? t?.top : view(m?.top, t?.top) }] as const
      }).filter(([, look]) => look.side || look.top)),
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
export const lightClass = (light: Light) => `light light-${light.shape.toLowerCase()}`

const pictureHtml = (picture: Picture, width: number) =>
  `<div class="pack-picture" style="width:${width.toFixed(1)}px;aspect-ratio:1/${picture.ratio}"><img src="${imageUrl(picture.image)}" alt="" draggable="false">`
  + `${picture.lights.map((l) => `<i class="${lightClass(l)}" style="${lightStyle(l, picture.cycle)}"></i>`).join('')}</div>`

/** Breite auf der Karte. Falsch herum fotografierte Bilder werden nicht größer als ein Fahrzeug lang ist. */
export const mapWidth = (picture: Picture, view: keyof VehicleLook) =>
  (view === 'top' ? TOP_LENGTH * Math.min(1, 1 / picture.ratio) : SIDE_WIDTH * Math.min(1, 1 / picture.ratio)) * picture.size

/** Fahrzeug auf der Karte. Von oben dreht es sich mit, von der Seite steht es aufrecht und wird nur gespiegelt. */
export function packVehicleIcon(look: VehicleLook): string {
  if (look.top) return `<div class="pack">${pictureHtml(look.top, mapWidth(look.top, 'top'))}</div>`
  const side = look.side!
  return `<div class="pack upright" data-right="${side.right ? 1 : 0}">${pictureHtml(side, mapWidth(side, 'side'))}</div>`
}

/** Abstand der Anhängerkupplung von der Mitte des Bildes. */
export const packHitch = (look: VehicleLook) => (look.top ? (mapWidth(look.top, 'top') * look.top.ratio) / 2 - 1.5 : undefined)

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
    icon: (user, building, type = '') => find(user, building, 'icon', (c) => c.icons[type]),
    banner: (user, building, type = '') => find(user, building, 'banner', (c) => c.banners[type]),
  }
}

/** Bild für Listen und Fenster. Hat das Pack keine Seitenansicht, dann das von oben. */
export const pictureOf = (look?: VehicleLook) => look?.side ?? look?.top

/** Eine Handvoll Bilder, damit man ein Pack wiedererkennt. */
export const previewOf = (content: PackContent) =>
  Object.values(content.vehicles).map(pictureOf).filter((p) => !!p).slice(0, 4)

export function summaryOf(content: PackContent): string {
  const count = (n: number, one: string, many: string) => (n ? [`${n} ${n === 1 ? one : many}`] : [])
  return [
    ...count(Object.keys(content.vehicles).length, 'Fahrzeug', 'Fahrzeuge'),
    ...count(Object.keys(content.icons).length, 'Symbol', 'Symbole'),
    ...count(Object.keys(content.banners).length, 'Banner', 'Banner'),
  ].join(', ') || 'noch leer'
}
