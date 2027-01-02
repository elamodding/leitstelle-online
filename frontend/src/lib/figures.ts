import { extentOf, imageUrl, mapWidth, rotorSvg, STEPS, tallness, withoutBlue } from './graphics'
import { buildingIcon, carIcon, containerSvg, topViewOf, trailerSvg, TRANSFER_CAR, uploadedIcon } from './icons'
import { ORGS } from './orgs'
import { loadOf, type Placed, type Rig, type RigParts, trailerPart } from './rig'
import { type Figure, Incomplete, surface } from './stamps'
import type { Light, Org, Picture, Rotor } from './types'

/**
 * Dieselben Zeichen wie `rig.ts` und `base.css`, aber als fertige Bilder für die Zeichenfläche der Karte. Wer dort Farben, Maße oder
 * Takte ändert, ändert sie auch hier: Unter dem Mauszeiger wird aus dem Bild wieder das echte Zeichen.
 */

/** Was gerade für ein Fahrzeug gilt. */
export const EMERGENCY = 1
export const BRAKING = 2
export const NIGHT = 4
export const FLYING = 8
/** Ohne Animationen leuchtet das Blaulicht ruhig. */
export const STILL = 16
/** Ein Bild von der Seite schaut in die andere Richtung. */
export const MIRRORED = 32

type Context = CanvasRenderingContext2D
/** Ein Bestandteil eines Bildes. `state` sagt in `bits` Stellen, was davon gerade leuchtet. */
interface Part {
  bits: number
  state: (flags: number, time: number) => number
  paint: (c: Context, state: number, pixel: number) => Promise<void> | void
}

/** Ein Bild auf der Karte, das sich als Ganzes bewegt. */
export interface Piece {
  figure: Figure
  state: (flags: number, time: number) => number
  /** Nur bei Rotoren: Platz gegenüber der Mitte, Drehung in Grad und wie schmal er gerade zu sehen ist. */
  rotor?: { x: number; y: number; turn: (flags: number, time: number) => number; width: (flags: number, time: number) => number }
}

/** Nur der Schatten, für alles über dem Rumpf: Ein Rotor wirft ihn auf die Karte und nicht auf den eigenen Hubschrauber. */
const shaded = (piece: Piece): Piece => ({ ...piece, figure: { ...piece.figure, shadow: SHADOW, shade: true } })

export interface DrawnRig {
  pieces: Piece[]
  trailer?: Piece
  /** Halbe Breite und Höhe zum Anklicken. */
  half: { x: number; y: number }
}

const BEACON_MS = 900
const STROBE_MS = 1300
const HELI_TURN_MS = 600
const calm = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** Malt eins nach dem anderen. Fehlt dabei ein Bild vom Server, kommt der Rest trotzdem. */
async function each(steps: (() => Promise<void> | void)[]) {
  let missing: Incomplete | undefined
  for (const step of steps) {
    try {
      await step()
    } catch (e) {
      if (!(e instanceof Incomplete)) throw e
      missing = e
    }
  }
  if (missing) throw missing
}

/** Mehrere Bestandteile übereinander in einem Bild. Die Zustände liegen hintereinander in einer Zahl, vorn die Spiegelung. */
function group(parts: Part[], half: { x: number; y: number }, shadow: number | undefined): Piece {
  const from = parts.map((_, i) => 2 ** (1 + parts.slice(0, i).reduce((sum, p) => sum + p.bits, 0)))
  return {
    state: (flags, time) => parts.reduce((sum, p, i) => sum + p.state(flags, time) * from[i]!, flags & MIRRORED ? 1 : 0),
    figure: {
      width: 2 * half.x, height: 2 * half.y, shadow,
      async paint(c, state, pixel) {
        if (state % 2) c.scale(-1, 1)
        await each(parts.map((p, i) => () => p.paint(c, Math.floor(state / from[i]!) % 2 ** p.bits, pixel)))
      },
    },
  }
}

/* Mitgelieferte Zeichen */

async function decoded(url: string): Promise<HTMLImageElement> {
  const image = new Image()
  image.src = url
  await image.decode()
  return image
}
const photos = new Map<string, Promise<HTMLImageElement>>()
/** Bild vom Server. Fehlt es gerade, bleibt sein Platz leer, und später gibt es einen neuen Versuch. */
function photo(url: string): Promise<HTMLImageElement> {
  let known = photos.get(url)
  if (!known) photos.set(url, (known = decoded(url).catch(() => {
    photos.delete(url)
    throw new Incomplete(url)
  })))
  return known
}

const LAMPS = '.lamps{fill:#2f7fe0;opacity:.55}'
const LIT_LAMPS = '.lamps circle{fill:#7cc4ff;stroke:#1c7dff;stroke-width:1.4}'
const dark = (n: number) => `.lamps circle:nth-child(${n}){fill-opacity:.15;stroke-opacity:.15}`
const TAIL = '.reverse-lights{opacity:0}.brake-lights{stroke:#ff3b30;stroke-width:1.6;opacity:'

/** Gezeichnetes Zeichen als eigenes Bild. Außerhalb der Seite gelten deren Stile nicht, deshalb stehen sie hier mit darin. */
function drawing(svg: string, color: string, css: string, width: number, height: number): Promise<HTMLImageElement> {
  // Manche Zeichen stecken für die Seite noch in einem Kasten, den ein Bild nicht kennt.
  const markup = svg.slice(svg.indexOf('<svg'), svg.lastIndexOf('</svg>') + 6).replaceAll('var(--org)', color).replaceAll('currentColor', color)
    .replace(/ width="[\d.]+" height="[\d.]+"/, '')
    .replace('<svg ', `<svg xmlns="http://www.w3.org/2000/svg" width="${width.toFixed(2)}" height="${height.toFixed(2)}" `)
    .replace('>', `><style>${css}</style>`)
  return decoded(`data:image/svg+xml,${encodeURIComponent(markup)}`)
}
const svgPart = (svg: string, color: string, { width = 26, height = 26, css = () => '', ...lights }: Partial<Omit<Part, 'paint'>> & { width?: number; height?: number; css?: (state: number) => string } = {}): Part => ({
  bits: 0, state: () => 0, ...lights,
  async paint(c, state, pixel) {
    c.drawImage(await drawing(svg, color, css(state), width * pixel, height * pixel), -width / 2, -height / 2, width, height)
  },
})

/** Lichtpunkt wie `radial-gradient(circle, …)` auf einer runden Fläche. */
function glow(c: Context, x: number, y: number, size: number, stops: [number, string][]) {
  const gradient = c.createRadialGradient(x, y, 0, x, y, (size / 2) * Math.SQRT2)
  for (const [at, color] of stops) gradient.addColorStop(at, color)
  c.fillStyle = gradient
  c.beginPath()
  c.arc(x, y, size / 2, 0, 2 * Math.PI)
  c.fill()
}
const BLUE: [number, string][] = [[0, '#d8efff'], [0.12, '#d8efff'], [0.26, 'rgb(47 140 255 / 95%)'], [0.5, 'rgb(28 110 255 / 45%)'], [0.72, 'rgb(28 110 255 / 0%)']]
const RED: [number, string][] = [[0, '#ff5a50'], [0.3, '#ff5a50'], [0.5, 'rgb(255 40 30 / 50%)'], [0.72, 'rgb(255 40 30 / 0%)']]
const GREEN: [number, string][] = [[0, '#4dff88'], [0.3, '#4dff88'], [0.5, 'rgb(30 220 90 / 50%)'], [0.72, 'rgb(30 220 90 / 0%)']]
const WHITE: [number, string][] = [[0, '#fff'], [0.22, '#fff'], [0.45, 'rgb(255 255 255 / 55%)'], [0.7, 'rgb(255 255 255 / 0%)']]

/** Erste und zweite Lampe im Wechsel. */
const blink = (flags: number, time: number) => (!(flags & EMERGENCY) ? 0 : flags & STILL ? 3 : time % BEACON_MS < BEACON_MS / 2 ? 1 : 2)
const BEACONS: Part = {
  bits: 2, state: blink,
  paint(c, state) {
    if (state === 3 && calm()) c.globalAlpha = 0.6
    if (state & 1) glow(c, -9, -7, 22, BLUE)
    if (state & 2) glow(c, 9, -7, 22, BLUE)
    c.globalAlpha = 1
  },
}
const BODY_LIGHTS = {
  bits: 4,
  state: (flags: number, time: number) => (flags & EMERGENCY ? 1 : 0) + blink(flags, time) * 2 + (flags & BRAKING ? 8 : 0),
  css: (state: number) => `${state & 1 ? LIT_LAMPS + (state & 2 ? '' : dark(1)) + (state & 4 ? '' : dark(2)) : LAMPS}${TAIL}${state & 8 ? 1 : 0}}`,
}
const TRAILER_LIGHTS = { bits: 1, state: (flags: number) => (flags & BRAKING ? 1 : 0), css: (state: number) => `${TAIL}${state}}` }

/** Im Flug links Rot, rechts Grün und hinten ein kurzer weißer Blitz. `size`: Platz der Lichter auf diesem Zeichen. */
const airPart = (lights: { x: number; y: number; stops: [number, string][]; mirrored?: [number, string][] }[], strobe: { x: number; y: number }): Part => ({
  bits: 3,
  state: (flags, time) => (!(flags & FLYING) ? 0 : 1 + (time % STROBE_MS < STROBE_MS * 0.08 || (flags & STILL && !calm()) ? 2 : 0) + (flags & MIRRORED ? 4 : 0)),
  paint(c, state) {
    if (!state) return
    for (const { x, y, stops, mirrored } of lights) glow(c, x, y, 9, state & 4 && mirrored ? mirrored : stops)
    if (state & 2) glow(c, strobe.x, strobe.y, 14, WHITE)
  },
})

/** Halbe Maße um ein mitgeliefertes Zeichen mit seinem Lichtschein. */
const PLAIN_HALF = { x: 24, y: 22 }
const SHADOW = 2
/** So weit ist der Schatten noch zu sehen. */
const SHADOW_ROOM = 7

function plainRig(parts: RigParts): Piece[] {
  const color = ORGS[parts.org].color
  const url = uploadedIcon(parts.icon)
  const load = loadOf(parts)
  const cargo = !load ? [] : [load === 'drawn' ? svgPart(containerSvg(parts.container!.key), color) : picturePart(load)]
  const body: Part = url ? { bits: 0, state: () => 0, async paint(c) {
    c.drawImage(await photo(url), -13, -13, 26, 26)
  } } : svgPart(topViewOf(parts.icon), color, BODY_LIGHTS)
  const half = load && load !== 'drawn' ? roomFor(load, PLAIN_HALF) : PLAIN_HALF
  if (!parts.air) return [group([body, ...cargo, BEACONS], half, SHADOW)]
  const lights = airPart([{ x: -6.5, y: -2.5, stops: RED }, { x: 6.5, y: -2.5, stops: GREEN }], { x: 0, y: 10 })
  if (url || parts.icon !== 'helicopter') return [group([body, ...cargo, lights], half, SHADOW)]
  const turn = spin(HELI_TURN_MS)
  // Der Rotor dreht sich um seine Nabe, sie sitzt etwas vor der Mitte.
  const rotor = group([svgPart(topViewOf(parts.icon).replace('viewBox="0 0 24 24"', 'viewBox="0 -2 24 24"'), color, { css: () => 'circle,path:not(.heli-rotor){display:none}' })], { x: 13 + SHADOW_ROOM, y: 13 + SHADOW_ROOM }, undefined)
  const hub: Piece = { ...rotor, rotor: { x: 0, y: -26 / 12, turn, width: () => 1 } }
  const top = group([...cargo, lights], half, undefined)
  return [shaded(hub), shaded(top), group([svgPart(topViewOf(parts.icon), color, { css: () => '.heli-rotor{display:none}' })], PLAIN_HALF, SHADOW), hub, top]
}

/* Eigene Bilder aus einem Grafikpack */

const heightOf = ({ picture, width }: Placed) => width * tallness(picture)
const litWidth = ({ size }: Light, width: number) => Math.max(3, size * width)
const LIGHT_TALL = { ROUND: 1, BAR: 1 / 3.2, FLASH: 1 / 1.8 }
const LIGHT_ROUND = { ROUND: 0.5, BAR: 0.25, FLASH: 0.2 }
/** Rand und Unschärfe des Lichtscheins um eine Leuchte. */
const spreadOf = ({ size }: Light, width: number) => Math.max(2.5, size * width * 0.35)
const blurOf = ({ size }: Light, width: number) => Math.max(6, size * width * 0.9)

/** Halbe Maße, in die ein eigenes Bild samt Lichtschein passt. */
function roomFor(placed: Placed, least = { x: 0, y: 0 }) {
  const { picture, width, x, y } = placed
  const turn = ((picture.tune?.turn ?? 0) * Math.PI) / 180
  const [w, h] = [width, heightOf(placed)]
  const [sin, cos] = [Math.abs(Math.sin(turn)), Math.abs(Math.cos(turn))]
  const shine = Math.max(0, ...picture.lights.map((l) => litWidth(l, width) / 2 + spreadOf(l, width) + blurOf(l, width)))
  const room = Math.max(shine, SHADOW_ROOM)
  return { x: Math.max(least.x, Math.abs(x) + (w * cos + h * sin) / 2 + room), y: Math.max(least.y, Math.abs(y) + (w * sin + h * cos) / 2 + room) }
}

/** Helligkeit, Kontrast, Sättigung und Farbton wie die CSS-Filter. Nicht jeder Browser kann sie auf einer Zeichenfläche. */
export function tuned(data: Uint8ClampedArray, { bright, contrast, saturation, hue }: NonNullable<Picture['tune']>) {
  const angle = (hue * Math.PI) / 180
  const [s, c] = [Math.sin(angle), Math.cos(angle)]
  const fit = (value: number) => Math.min(255, Math.max(0, value))
  for (let i = 0; i < data.length; i += 4) {
    if (!data[i + 3]) continue
    const [r, g, b] = [0, 1, 2].map((k) => fit((fit(data[i + k]! * bright) - 127.5) * contrast + 127.5)) as [number, number, number]
    const grey = 0.213 * r + 0.715 * g + 0.072 * b
    const [R, G, B] = [r, g, b].map((v) => fit(grey + (v - grey) * saturation)) as [number, number, number]
    data[i] = (0.213 + c * 0.787 - s * 0.213) * R + (0.715 - c * 0.715 - s * 0.715) * G + (0.072 - c * 0.072 + s * 0.928) * B
    data[i + 1] = (0.213 - c * 0.213 + s * 0.143) * R + (0.715 + c * 0.285 + s * 0.14) * G + (0.072 - c * 0.072 - s * 0.283) * B
    data[i + 2] = (0.213 - c * 0.213 - s * 0.787) * R + (0.715 - c * 0.715 + s * 0.715) * G + (0.072 + c * 0.928 + s * 0.072) * B
  }
}

function inPlace(c: Context, { picture, x, y, flip }: Placed) {
  c.save()
  c.translate(x, y)
  if (flip) c.scale(-1, 1)
  c.rotate(((picture.tune?.turn ?? 0) * Math.PI) / 180)
}

async function paintPhoto(c: Context, placed: Placed, id: string, pixel: number) {
  const image = await photo(imageUrl(id))
  const { picture: { tune }, width } = placed
  const height = heightOf(placed)
  inPlace(c, placed)
  c.imageSmoothingQuality = 'high'
  if (tune) {
    const canvas = surface(Math.max(1, Math.round(width * pixel)), Math.max(1, Math.round(height * pixel)))
    const t = canvas.getContext('2d', { willReadFrequently: true })!
    t.imageSmoothingQuality = 'high'
    t.drawImage(image, 0, 0, canvas.width, canvas.height)
    const pixels = t.getImageData(0, 0, canvas.width, canvas.height)
    tuned(pixels.data, tune)
    t.putImageData(pixels, 0, 0)
    c.drawImage(canvas, -width / 2, -height / 2, width, height)
  } else {
    const fit = Math.min(width / image.naturalWidth, height / image.naturalHeight)
    c.drawImage(image, (-image.naturalWidth * fit) / 2, (-image.naturalHeight * fit) / 2, image.naturalWidth * fit, image.naturalHeight * fit)
  }
  c.restore()
}

/** Ältere Browser kennen keine runden Ecken, dort bleiben sie eckig. */
function rounded(c: Context, x: number, y: number, width: number, height: number, corner: { x: number; y: number }) {
  if ('roundRect' in c) c.roundRect(x, y, width, height, [corner])
  else (c as Context).rect(x, y, width, height)
}

function paintLight(c: Context, light: Light, width: number, height: number, pixel: number) {
  const w = litWidth(light, width)
  const h = w * LIGHT_TALL[light.shape]
  const spread = spreadOf(light, width)
  const round = LIGHT_ROUND[light.shape]
  c.save()
  c.translate((light.x - 0.5) * width, (light.y - 0.5) * height)
  // Nur der Schatten einer Fläche weit außerhalb des Bildes.
  const far = 10_000
  Object.assign(c, { shadowColor: light.color, shadowBlur: blurOf(light, width) * pixel, fillStyle: '#000' })
  const angle = c.getTransform()
  // Versatz von Schatten zählt in echten Bildpunkten, ohne die Drehung.
  c.shadowOffsetX = -far * angle.a
  c.shadowOffsetY = -far * angle.b
  c.beginPath()
  rounded(c, far - w / 2 - spread, -h / 2 - spread, w + 2 * spread, h + 2 * spread, { x: w * round + spread, y: h * round + spread })
  c.fill()
  c.shadowColor = 'transparent'
  c.scale(1, h / w)
  const shine = c.createRadialGradient(0, 0, 0, 0, 0, (w / 2) * Math.SQRT2)
  shine.addColorStop(0.1, '#fff')
  shine.addColorStop(0.7, light.color)
  c.fillStyle = shine
  c.beginPath()
  rounded(c, -w / 2, -w / 2, w, w, { x: w * round, y: w * round })
  c.fill()
  c.restore()
}

const isOn = ({ when }: Light, flags: number) =>
  (when === 'ALWAYS' ? true : when === 'BRAKE' ? flags & BRAKING : when === 'NIGHT' ? flags & NIGHT : flags & EMERGENCY)

/** Höchstens so viele Mischungen gibt es: bei jedem Schritt und in Ruhe je eine für Blaulicht, Bremse und Nacht, dazu alles dunkel. */
const MIX_BITS = Math.ceil(Math.log2(8 * (STEPS + 1) + 1))
/** Nummeriert, welche Leuchten zusammen an sind. Als Nummer passt das auch bei sehr vielen Leuchten in den Zustand. 0: alles dunkel. */
function mixer(lights: Light[]) {
  const mixes = ['0'.repeat(lights.length)]
  const known: number[] = []
  return {
    at(flags: number, step: number): number {
      const key = (flags & STILL ? STEPS : step) * 8 + (flags & (EMERGENCY | BRAKING | NIGHT))
      if (known[key] !== undefined) return known[key]
      const mix = lights.map((light) => (isOn(light, flags) && (flags & STILL || light.pattern[step] === '1') ? '1' : '0')).join('')
      if (!mixes.includes(mix)) mixes.push(mix)
      return (known[key] = mixes.indexOf(mix))
    },
    lit: (mix: number) => lights.filter((_, i) => mixes[mix]?.[i] === '1'),
  }
}

/** Ein eigenes Bild mit seinen Leuchten. `photo` und `lights`: nur eines von beiden, wenn sich dazwischen ein Rotor dreht. */
function picturePart(placed: Placed, { photo: withPhoto = true, lights: withLights = true } = {}): Part {
  const { picture, width } = placed
  const { lights, cycle, motion } = picture
  const images = withPhoto ? [picture.image, ...(motion?.frames ?? [])] : []
  const frames = Math.max(1, images.length)
  const mixed = mixer(withLights ? lights : [])
  return {
    bits: Math.ceil(Math.log2(frames)) + (withLights && lights.length ? MIX_BITS : 0),
    state(flags, time) {
      const frame = frames > 1 && flags & FLYING && !(flags & STILL) ? Math.floor(time / motion!.frameMs) % frames : 0
      const step = Math.floor(((time % cycle) / cycle) * STEPS)
      return frame + frames * mixed.at(flags, step)
    },
    paint: (c, state, pixel) => each([
      () => (images.length ? paintPhoto(c, placed, images[state % frames]!, pixel) : undefined),
      () => {
        const lit = mixed.lit(Math.floor(state / frames))
        if (!lit.length) return
        inPlace(c, placed)
        if (calm()) c.globalAlpha = 0.75
        for (const light of lit) paintLight(c, light, width, heightOf(placed), pixel)
        c.restore()
      },
    ]),
  }
}

const spin = (ms: number) => (flags: number, time: number) => (flags & FLYING && !(flags & STILL) ? ((time % ms) / ms) * 360 : 0)
/** Genau von der Seite werden die Blätter kürzer und länger, je Umdrehung zweimal. */
function sideways(ms: number) {
  return (flags: number, time: number) => {
    if (!(flags & FLYING) || flags & STILL) return 1
    const half = ((time % ms) / ms) * 2 % 1
    const x = half < 0.5 ? half * 2 : 2 - half * 2
    return 1 - 0.88 * x * x * (3 - 2 * x)
  }
}

function rotorPiece(placed: Placed, rotor: Rotor): Piece {
  const { picture, width } = placed
  const size = rotor.size * width
  const angle = ((picture.tune?.turn ?? 0) * Math.PI) / 180
  const [x, y] = [(rotor.x - 0.5) * width, (rotor.y - 0.5) * heightOf(placed)]
  const blades: Part = rotor.image ? { bits: 0, state: () => 0, async paint(c) {
    const image = await photo(imageUrl(rotor.image!))
    const fit = Math.min(size / image.naturalWidth, size / image.naturalHeight)
    c.imageSmoothingQuality = 'high'
    c.drawImage(image, (-image.naturalWidth * fit) / 2, (-image.naturalHeight * fit) / 2, image.naturalWidth * fit, image.naturalHeight * fit)
  } } : svgPart(rotorSvg(rotor), rotor.color, { width: size, height: size })
  const disc: Part = {
    bits: 1, state: (flags) => (flags & FLYING && !rotor.flat ? 1 : 0),
    paint(c, state) {
      if (!state) return
      c.globalAlpha = 0.14
      c.fillStyle = rotor.color
      c.beginPath()
      c.arc(0, 0, size / 2, 0, 2 * Math.PI)
      c.fill()
      c.globalAlpha = 1
    },
  }
  const turned = picture.tune?.turn ?? 0
  const turn = rotor.flat ? () => turned : (flags: number, time: number) => turned + spin(rotor.turnMs)(flags, time)
  return {
    ...group([disc, blades], { x: size / 2 + SHADOW_ROOM, y: size / 2 + SHADOW_ROOM }, undefined),
    rotor: { x: x * Math.cos(angle) - y * Math.sin(angle), y: x * Math.sin(angle) + y * Math.cos(angle), turn, width: rotor.flat ? sideways(rotor.turnMs) : () => 1 },
  }
}

function packRig(parts: RigParts): Piece[] {
  const look = parts.look!
  const view = look.top ? 'top' : 'side'
  const picture = parts.air ? withoutBlue(look[view]!) : look[view]!
  const placed: Placed = { picture, width: mapWidth(picture, view), x: 0, y: 0 }
  const load = loadOf(parts)
  const cargo = load && load !== 'drawn' ? [picturePart(load)] : []
  const room = roomFor(placed, load && load !== 'drawn' ? roomFor(load) : undefined)
  const height = heightOf(placed)
  // Von der Seite ist nur das zugewandte Licht zu sehen.
  const lights = !parts.air || picture.lights.length ? [] : [view === 'top'
    ? airPart([{ x: -0.2 * placed.width, y: 0, stops: RED }, { x: 0.2 * placed.width, y: 0, stops: GREEN }], { x: 0, y: 0.42 * height })
    : airPart([{ x: 0, y: 0, stops: picture.right ? GREEN : RED, mirrored: picture.right ? RED : GREEN }], { x: 0, y: -0.3 * height })]
  const half = lights.length ? { x: Math.max(room.x, placed.width / 2 + 7), y: Math.max(room.y, height / 2 + 7) } : room
  if (!picture.motion?.rotors.length) return [group([picturePart(placed), ...cargo, ...lights], half, SHADOW)]
  const above = [...(picture.lights.length ? [picturePart(placed, { photo: false })] : []), ...cargo, ...lights]
  const top = [...picture.motion.rotors.map((r) => rotorPiece(placed, r)), ...(above.length ? [group(above, half, undefined)] : [])]
  return [...top.map(shaded), group([picturePart(placed, { lights: false })], half, SHADOW), ...top]
}

/** Ein ganzes Gespann für die Zeichenfläche. */
export function drawnRig(parts: RigParts, rig: Rig): DrawnRig {
  const { look, trailer } = parts
  const size = look && extentOf((look.top ?? look.side)!, look.top ? 'top' : 'side')
  const result: DrawnRig = { pieces: look ? packRig(parts) : plainRig(parts), half: size ? { x: size.width / 2, y: size.height / 2 } : { x: 13, y: 13 } }
  if (!trailer) return result
  const own = trailerPart(parts, rig)
  result.trailer = own ? group([picturePart(own)], roomFor(own), SHADOW)
    : group([svgPart(trailerSvg(trailer.key), ORGS[parts.org].color, TRAILER_LIGHTS)], { x: 13 + SHADOW_ROOM, y: 13 + SHADOW_ROOM }, SHADOW)
  return result
}

/** Privatwagen einer Einsatzkraft oder Krankenwagen einer Klinik. */
const plainCar = (svg: string, width: number, height: number): Piece => group([svgPart(svg, '', { width, height })], { x: width / 2 + 4, y: height / 2 + 4 }, 1)
export const privateCar = (seed: number) => plainCar(carIcon(seed), 9.6, 16)
export const transferCar = () => plainCar(TRANSFER_CAR, 13, 22)

/** Ein Fahrzeug im Gedränge. Blaulicht ist ein blauer Rand. */
export const dotPiece = (color: string, own: boolean): Piece => ({
  state: (flags, time) => (blink(flags, time) & 1 ? 1 : 0),
  figure: {
    width: 14, height: 14,
    paint(c, lit) {
      c.beginPath()
      c.arc(0, 0, own ? 4.5 : 3.5, 0, 2 * Math.PI)
      c.fillStyle = color
      c.fill()
      c.lineWidth = lit ? 2.5 : 1.2
      c.strokeStyle = lit ? '#2f8fff' : '#fff'
      c.stroke()
    },
  },
})

/* Wachen, Krankenhäuser und Schulen */

export interface PinLook {
  org: Org
  /** Zeichen des Gebäudetyps. */
  symbol?: string
  /** Eigenes Symbol aus einem Grafikpack, es ersetzt das ganze Zeichen. */
  custom?: string
  /** Im Bau. */
  site?: boolean
  /** Gehört einem anderen Mitglied. */
  member?: boolean
  /** Schule des Teams. */
  global?: boolean
}

/** Gestrichelte Linie ringsum, der Browser passt die Lücken so an, dass es aufgeht. */
function dashed(c: Context, around: number) {
  const count = Math.max(1, Math.round(around / 10))
  c.setLineDash([6, around / count - 6])
}

/** Dasselbe Zeichen wie `.marker-building` im Stylesheet. `plain`: ohne Schatten, wie in der sparsamen Grafik. */
export function pinFigure({ org, symbol, custom, site, member, global }: PinLook, plain: () => boolean): Figure {
  if (custom) {
    const size = member ? 28 : 36
    return {
      width: size + 2 * SHADOW_ROOM, height: size + 2 * SHADOW_ROOM, shadow: SHADOW, opacity: site ? 0.75 : undefined,
      async paint(c) {
        if (site) {
          c.lineWidth = 2
          c.strokeStyle = '#e0a526'
          dashed(c, 4 * (size + 4))
          c.strokeRect(-size / 2 - 2, -size / 2 - 2, size + 4, size + 4)
          c.setLineDash([])
        }
        const image = await photo(imageUrl(custom))
        const fit = Math.min(size / image.naturalWidth, size / image.naturalHeight)
        c.imageSmoothingQuality = 'high'
        c.drawImage(image, (-image.naturalWidth * fit) / 2, (-image.naturalHeight * fit) / 2, image.naturalWidth * fit, image.naturalHeight * fit)
      },
    }
  }
  const size = member ? 22 : 30
  const color = ORGS[org].color
  return {
    width: size + 14, height: size + 14, opacity: site ? 0.75 : member ? 0.8 : undefined,
    async paint(c, _, pixel) {
      const box = (room: number, corner: number) => {
        c.beginPath()
        rounded(c, -size / 2 - room, -size / 2 - room, size + 2 * room, size + 2 * room, { x: corner, y: corner })
      }
      c.fillStyle = color
      c.save()
      if (!plain()) Object.assign(c, { shadowColor: 'rgb(0 0 0 / 60%)', shadowBlur: 4 * pixel, shadowOffsetY: pixel })
      box(0, 5)
      c.fill()
      c.restore()
      c.lineWidth = 2
      c.strokeStyle = '#fff'
      box(-1, 4)
      if (member) dashed(c, 4 * (size - 2) - 8 * 4 + 2 * Math.PI * 4)
      c.stroke()
      c.setLineDash([])
      if (site || global) {
        const room = site ? 2 : 3
        c.strokeStyle = site ? '#e0a526' : '#fff'
        box(room, 5 + room)
        if (site) dashed(c, 4 * (size + 2 * room) - 8 * (5 + room) + 2 * Math.PI * (5 + room))
        c.stroke()
        c.setLineDash([])
      }
      const url = uploadedIcon(symbol)
      const image = url ? await photo(url) : await drawing(buildingIcon(symbol, org), '#fff', '', 18 * pixel, 18 * pixel)
      const wide = url ? 26 : 18
      c.drawImage(image, -wide / 2, -wide / 2, wide, wide)
    },
  }
}
