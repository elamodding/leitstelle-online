import type { Layout, Slot, WindowKey, Zone } from './types'

/** Anordnung der Fenster rund um die Karte. Hier wird nur gerechnet, gespeichert wird in `layout.ts`. */
export const WINDOWS: { key: WindowKey; label: string }[] = [
  { key: 'missions', label: 'Einsätze' },
  { key: 'stations', label: 'Wachen' },
  { key: 'radio', label: 'Funk' },
  { key: 'chat', label: 'Chat' },
]
export const ZONES: { key: Zone; label: string }[] = [
  { key: 'left', label: 'Links' },
  { key: 'right', label: 'Rechts' },
  { key: 'bottom', label: 'Unten' },
]

export interface Rect { x: number; y: number; width: number; height: number }
/** Griff zwischen zwei Flächen. `zone` ohne `pair` verändert die Breite oder Höhe des ganzen Bereichs. */
export interface Splitter { id: string; rect: Rect; zone: Zone; pair?: [number, number]; vertical: boolean }
export interface Arrangement { map: Rect; windows: Partial<Record<WindowKey, Rect>>; splitters: Splitter[] }

export const GAP = 10
export const HEADER = 44
const MIN_COLUMN = 260
const MIN_ROW = 140
const MIN_MAP = 320
const MIN_SHARE = 0.05

const slot = (key: WindowKey, size = 1, collapsed = false): Slot => ({ key, size, collapsed })

export const PRESETS: { key: string; label: string; text: string; layout: Layout }[] = [
  { key: 'standard', label: 'Standard', text: 'Einsätze links, Wachen und Funk rechts.',
    layout: { left: [slot('missions')], right: [slot('stations', 3), slot('radio', 2), slot('chat', 2, true)], bottom: [], hidden: [], leftWidth: 370, rightWidth: 370, bottomHeight: 260 } },
  { key: 'map', label: 'Große Karte', text: 'Nur die Einsätze neben der Karte, der Rest eingeklappt.',
    layout: { left: [], right: [slot('missions', 3), slot('stations', 2, true), slot('radio', 2, true), slot('chat', 2, true)], bottom: [], hidden: [], leftWidth: 370, rightWidth: 370, bottomHeight: 260 } },
  { key: 'columns', label: 'Alles offen', text: 'Zwei Fenster links, zwei rechts, die Karte in der Mitte.',
    layout: { left: [slot('missions', 3), slot('chat', 2)], right: [slot('stations', 3), slot('radio', 2)], bottom: [], hidden: [], leftWidth: 370, rightWidth: 370, bottomHeight: 260 } },
  { key: 'bottom', label: 'Breite Karte', text: 'Einsätze links, alles andere unter der Karte.',
    layout: { left: [slot('missions')], right: [], bottom: [slot('stations'), slot('radio'), slot('chat')], hidden: [], leftWidth: 390, rightWidth: 370, bottomHeight: 280 } },
]
const DEFAULT = PRESETS[0]!.layout
const copies = (slots: Slot[]) => slots.map((s) => ({ ...s }))
const copy = (l: Layout): Layout => ({ ...l, left: copies(l.left), right: copies(l.right), bottom: copies(l.bottom), hidden: [...l.hidden] })
export const defaultLayout = () => copy(DEFAULT)

/** Ergänzt fehlende Fenster an ihrem üblichen Platz und lässt unbekannte weg. */
export function normalize(raw?: Layout | null): Layout {
  if (!raw) return defaultLayout()
  const open = new Set<WindowKey>(WINDOWS.map((w) => w.key))
  const take = (key: WindowKey) => open.delete(key)
  const slots = (list: Slot[]) => list.filter((s) => take(s.key)).map((s) => slot(s.key, s.size, s.collapsed))
  const result: Layout = {
    left: slots(raw.left), right: slots(raw.right), bottom: slots(raw.bottom), hidden: raw.hidden.filter(take),
    leftWidth: raw.leftWidth, rightWidth: raw.rightWidth, bottomHeight: raw.bottomHeight,
  }
  for (const { key: zone } of ZONES) for (const s of DEFAULT[zone]) if (open.has(s.key)) result[zone].push({ ...s })
  return result
}

/** Für geführte Hinweise: Alle erklärten Fenster sind offen, damit der Pfeil sein Ziel findet. */
export function revealed(layout: Layout): Layout {
  const all = normalize({ ...layout, hidden: [] })
  for (const { key } of ZONES) all[key].forEach((s) => (s.collapsed &&= s.key === 'chat'))
  return all
}

export function zoneOf(layout: Layout, key: WindowKey): Zone | undefined {
  return ZONES.find((z) => layout[z.key].some((s) => s.key === key))?.key
}

/** Stellt ein Fenster an eine andere Stelle, ohne Bereich wird es ausgeblendet. `index` zählt ohne das Fenster selbst. */
export function move(layout: Layout, key: WindowKey, zone?: Zone, index = Infinity): Layout {
  const next = copy(layout)
  const old = ZONES.flatMap((z) => next[z.key]).find((s) => s.key === key) ?? slot(key)
  for (const z of ZONES) next[z.key] = next[z.key].filter((s) => s.key !== key)
  next.hidden = next.hidden.filter((k) => k !== key)
  if (zone) next[zone].splice(Math.min(index, next[zone].length), 0, old)
  else next.hidden.push(key)
  return next
}

const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(value, Math.max(min, max)))

function columns(layout: Layout, width: number): { left: number; right: number } {
  let left = layout.left.length ? Math.max(MIN_COLUMN, layout.leftWidth) : 0
  let right = layout.right.length ? Math.max(MIN_COLUMN, layout.rightWidth) : 0
  const room = width - MIN_MAP - (left ? GAP : 0) - (right ? GAP : 0)
  if (left + right > room) {
    const factor = Math.max(0, room) / (left + right)
    left = Math.floor(left * factor)
    right = Math.floor(right * factor)
  }
  return { left, right }
}

function rowHeight(layout: Layout, height: number): number {
  if (!layout.bottom.length) return 0
  return layout.bottom.every((s) => s.collapsed) ? HEADER : clamp(layout.bottomHeight, MIN_ROW, height * 0.65)
}

/** Verteilt eine Spalte: Eingeklappte brauchen nur ihre Titelzeile, den Rest teilen sich die offenen. */
function stack(slots: Slot[], area: Rect, zone: Zone, out: Arrangement) {
  const open = slots.filter((s) => !s.collapsed)
  const room = area.height - (slots.length - 1) * GAP - (slots.length - open.length) * HEADER
  const total = open.reduce((sum, s) => sum + s.size, 0)
  let y = area.y
  slots.forEach((s, i) => {
    const height = s.collapsed ? HEADER : Math.max(HEADER, (room * s.size) / total)
    out.windows[s.key] = { x: area.x, y, width: area.width, height }
    y += height + GAP
    const next = s.collapsed ? -1 : slots.findIndex((o, j) => j > i && !o.collapsed)
    if (next > 0) out.splitters.push({ id: `${zone}-${s.key}`, zone, pair: [i, next], vertical: false, rect: { x: area.x, y: y - GAP, width: area.width, height: GAP } })
  })
}

/** Unten stehen die Fenster nebeneinander, eingeklappte bleiben gleich breit und liegen am unteren Rand. */
function row(slots: Slot[], area: Rect, out: Arrangement) {
  const room = area.width - (slots.length - 1) * GAP
  const total = slots.reduce((sum, s) => sum + s.size, 0)
  let x = area.x
  slots.forEach((s, i) => {
    const width = (room * s.size) / total
    const height = s.collapsed ? HEADER : area.height
    out.windows[s.key] = { x, y: area.y + area.height - height, width, height }
    x += width + GAP
    if (i < slots.length - 1) out.splitters.push({ id: `bottom-${s.key}`, zone: 'bottom', pair: [i, i + 1], vertical: true, rect: { x: x - GAP, y: area.y, width: GAP, height: area.height } })
  })
}

/** Rechnet die Anordnung in Rechtecke um. Die Karte bekommt, was übrig bleibt. */
export function arrange(layout: Layout, width: number, height: number): Arrangement {
  const { left, right } = columns(layout, width)
  const bottom = rowHeight(layout, height)
  const map: Rect = { x: left ? left + GAP : 0, y: 0, width: 0, height: height - (bottom ? bottom + GAP : 0) }
  map.width = width - map.x - (right ? right + GAP : 0)
  const out: Arrangement = { map, windows: {}, splitters: [] }
  if (left) {
    stack(layout.left, { x: 0, y: 0, width: left, height }, 'left', out)
    out.splitters.push({ id: 'left', zone: 'left', vertical: true, rect: { x: left, y: 0, width: GAP, height } })
  }
  if (right) {
    stack(layout.right, { x: width - right, y: 0, width: right, height }, 'right', out)
    out.splitters.push({ id: 'right', zone: 'right', vertical: true, rect: { x: width - right - GAP, y: 0, width: GAP, height } })
  }
  if (bottom) {
    row(layout.bottom, { x: map.x, y: height - bottom, width: map.width, height: bottom }, out)
    if (bottom > HEADER) out.splitters.push({ id: 'bottom', zone: 'bottom', vertical: false, rect: { x: map.x, y: map.height, width: map.width, height: GAP } })
  }
  return out
}

/** Verschiebt einen Griff um `delta` Pixel nach rechts oder unten. */
export function resize(layout: Layout, splitter: Pick<Splitter, 'zone' | 'pair'>, delta: number, width: number, height: number): Layout {
  const next = copy(layout)
  const { zone, pair } = splitter
  if (!pair) {
    const now = columns(layout, width)
    const free = width - MIN_MAP - (now.left ? GAP : 0) - (now.right ? GAP : 0)
    if (zone === 'left') next.leftWidth = Math.round(clamp(now.left + delta, MIN_COLUMN, free - now.right))
    else if (zone === 'right') next.rightWidth = Math.round(clamp(now.right - delta, MIN_COLUMN, free - now.left))
    else next.bottomHeight = Math.round(clamp(rowHeight(layout, height) - delta, MIN_ROW, height * 0.65))
    return next
  }
  const rects = arrange(layout, width, height).windows
  const side = zone === 'bottom' ? 'width' : 'height'
  const [a, b] = pair.map((i) => next[zone][i]!) as [Slot, Slot]
  const [first, second] = [rects[a.key]![side], rects[b.key]![side]]
  const least = zone === 'bottom' ? 180 : 90
  const both = first + second
  const share = clamp(first + delta, Math.min(least, both / 2), both - Math.min(least, both / 2)) / both
  const sum = a.size + b.size
  a.size = Math.max(MIN_SHARE, Number((sum * share).toFixed(3)))
  b.size = Math.max(MIN_SHARE, Number((sum * (1 - share)).toFixed(3)))
  return next
}

/** Wohin ein gezogenes Fenster fällt. Über der Mitte der Karte nirgendwohin. */
export function dropTarget(layout: Layout, key: WindowKey, x: number, y: number, width: number, height: number): { zone: Zone; index: number } | undefined {
  const { map, windows } = arrange(layout, width, height)
  const inX = (x - map.x) / map.width
  const inY = (y - map.y) / map.height
  const zone: Zone | undefined = inX >= 0 && inX <= 1 && inY > 1 ? 'bottom' : inX < 0.22 ? 'left' : inX > 0.78 ? 'right' : inY > 0.7 ? 'bottom' : undefined
  if (!zone) return undefined
  const others = layout[zone].filter((s) => s.key !== key)
  const index = others.filter((s) => {
    const r = windows[s.key]!
    return zone === 'bottom' ? x > r.x + r.width / 2 : y > r.y + r.height / 2
  }).length
  return { zone, index }
}
