import type { Floating, Layout, Slot, WindowKey, Zone } from './types'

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
/** Wo ein Fenster stehen kann. */
export type Place = Zone | 'floating'

export interface Rect { x: number; y: number; width: number; height: number }
/** Griff zwischen zwei Flächen. `zone` ohne `pair` verändert die Breite oder Höhe des ganzen Bereichs. */
export interface Splitter { id: string; rect: Rect; zone: Zone; pair?: [WindowKey, WindowKey]; vertical: boolean }
export interface Arrangement { map: Rect; windows: Partial<Record<WindowKey, Rect>>; splitters: Splitter[] }

export const GAP = 6
export const HEADER = 44
const MIN_COLUMN = 260
const MIN_ROW = 140
const MIN_MAP = 320
const MIN_SHARE = 0.05
/** So nah am Rand dockt ein gezogenes Fenster an, wenn dort noch keines steht. */
const EDGE = 28
/** Größer schwebt ein Fenster nicht los, das vorher eine ganze Spalte gefüllt hat. */
const LOOSE = 0.55

const slot = (key: WindowKey, size = 1, collapsed = false): Slot => ({ key, size, collapsed })
const free = (key: WindowKey, x: number, y: number, width: number, height: number, collapsed = false): Floating => ({ key, x, y, width, height, collapsed })
const SIZES = { floating: [] as Floating[], menu: 'left' as const, leftWidth: 370, rightWidth: 370, bottomHeight: 260 }

export const PRESETS: { key: string; label: string; text: string; layout: Layout }[] = [
  { key: 'standard', label: 'Standard', text: 'Einsätze links, Wachen und Funk rechts.',
    layout: { left: [slot('missions')], right: [slot('stations', 3), slot('radio', 2), slot('chat', 2, true)], bottom: [], hidden: [], ...SIZES } },
  { key: 'map', label: 'Große Karte', text: 'Nur die Einsätze neben der Karte, der Rest eingeklappt.',
    layout: { left: [], right: [slot('missions', 3), slot('stations', 2, true), slot('radio', 2, true), slot('chat', 2, true)], bottom: [], hidden: [], ...SIZES } },
  { key: 'columns', label: 'Alles offen', text: 'Zwei Fenster links, zwei rechts, die Karte in der Mitte.',
    layout: { left: [slot('missions', 3), slot('chat', 2)], right: [slot('stations', 3), slot('radio', 2)], bottom: [], hidden: [], ...SIZES } },
  { key: 'bottom', label: 'Breite Karte', text: 'Einsätze links, alles andere unter der Karte.',
    layout: { left: [slot('missions')], right: [], bottom: [slot('stations'), slot('radio'), slot('chat')], hidden: [], ...SIZES, leftWidth: 390, bottomHeight: 280 } },
  { key: 'free', label: 'Frei schwebend', text: 'Die Karte füllt alles, die Fenster liegen lose darüber.',
    layout: { left: [], right: [], bottom: [], hidden: [], ...SIZES, floating: [free('missions', 0.045, 0.02, 0.27, 0.62), free('stations', 0.72, 0.08, 0.27, 0.42), free('chat', 0.72, 0.52, 0.27, 0.3, true), free('radio', 0.72, 0.6, 0.27, 0.34)] } },
]
const DEFAULT = PRESETS[0]!.layout
const copies = (slots: Slot[]) => slots.map((s) => ({ ...s }))
const copy = (l: Layout): Layout => ({ ...l, left: copies(l.left), right: copies(l.right), bottom: copies(l.bottom), floating: l.floating.map((f) => ({ ...f })), hidden: [...l.hidden] })
export const defaultLayout = () => copy(DEFAULT)

/** Ergänzt fehlende Fenster an ihrem üblichen Platz und lässt unbekannte weg. */
export function normalize(raw?: Layout | null): Layout {
  if (!raw) return defaultLayout()
  const open = new Set<WindowKey>(WINDOWS.map((w) => w.key))
  const take = (key: WindowKey) => open.delete(key)
  const slots = (list: Slot[]) => list.filter((s) => take(s.key)).map((s) => slot(s.key, s.size, s.collapsed))
  const result: Layout = {
    left: slots(raw.left), right: slots(raw.right), bottom: slots(raw.bottom),
    floating: (raw.floating ?? []).filter((f) => take(f.key)).map((f) => free(f.key, f.x, f.y, f.width, f.height, f.collapsed)),
    hidden: raw.hidden.filter(take), menu: raw.menu === 'right' ? 'right' : 'left',
    leftWidth: raw.leftWidth, rightWidth: raw.rightWidth, bottomHeight: raw.bottomHeight,
  }
  for (const { key: zone } of ZONES) for (const s of DEFAULT[zone]) if (open.has(s.key)) result[zone].push({ ...s })
  return result
}

/** Für geführte Hinweise: Alle erklärten Fenster sind offen, damit der Pfeil sein Ziel findet. */
export function revealed(layout: Layout): Layout {
  const all = normalize({ ...layout, hidden: [] })
  slotsOf(all).forEach((s) => (s.collapsed &&= s.key === 'chat'))
  return all
}

/** Alle sichtbaren Fenster, gleich an welcher Stelle. */
export const slotsOf = (layout: Layout): (Slot | Floating)[] => [...layout.left, ...layout.right, ...layout.bottom, ...layout.floating]

/** Einfache Ansicht: Nur diese Fenster sind zu sehen, die Anordnung selbst ändert sich nicht. */
export function only(layout: Layout, keys: WindowKey[]): Layout {
  const keep = (s: { key: WindowKey }) => keys.includes(s.key)
  return { ...layout, left: layout.left.filter(keep), right: layout.right.filter(keep), bottom: layout.bottom.filter(keep), floating: layout.floating.filter(keep) }
}

export function zoneOf(layout: Layout, key: WindowKey): Place | undefined {
  if (layout.floating.some((f) => f.key === key)) return 'floating'
  return ZONES.find((z) => layout[z.key].some((s) => s.key === key))?.key
}

/** Nimmt ein Fenster heraus und merkt sich, wie groß es war und ob es zugeklappt ist. */
function take(layout: Layout, key: WindowKey): Slot {
  const old = slotsOf(layout).find((s) => s.key === key)
  for (const z of ZONES) layout[z.key] = layout[z.key].filter((s) => s.key !== key)
  layout.floating = layout.floating.filter((f) => f.key !== key)
  layout.hidden = layout.hidden.filter((k) => k !== key)
  return slot(key, old && 'size' in old ? old.size : 1, old?.collapsed)
}

/** Stellt ein Fenster an eine andere Stelle, ohne Bereich wird es ausgeblendet. `index` zählt ohne das Fenster selbst. */
export function move(layout: Layout, key: WindowKey, zone?: Zone, index = Infinity): Layout {
  const next = copy(layout)
  const old = take(next, key)
  if (zone) next[zone].splice(Math.min(index, next[zone].length), 0, old)
  else next.hidden.push(key)
  return next
}

/** Legt ein Fenster frei an diese Stelle, es liegt dann über allen anderen. Die Maße sind Pixel. */
export function float(layout: Layout, key: WindowKey, rect: Rect, width: number, height: number): Layout {
  const next = copy(layout)
  const old = layout.floating.find((f) => f.key === key)
  const { collapsed } = take(next, key)
  const share = (value: number, whole: number) => Number((value / whole).toFixed(4))
  // Zugeklappt ist nur die Titelzeile da, die Höhe zum Aufklappen bleibt gemerkt.
  const tall = collapsed ? old?.height ?? 0.4 : share(rect.height, height)
  next.floating.push(free(key, share(rect.x, width), share(rect.y, height), share(rect.width, width), tall, collapsed))
  return next
}
/** Holt ein freies Fenster nach vorn. */
export function raise(layout: Layout, key: WindowKey): Layout {
  const found = layout.floating.find((f) => f.key === key)
  return found && layout.floating.at(-1) !== found ? { ...layout, floating: [...layout.floating.filter((f) => f !== found), found] } : layout
}
/** Größe, mit der ein Fenster beim Ziehen über der Karte liegt. */
export function looseSize(rect: Rect, floating: boolean, height: number): Rect {
  return floating ? rect : { ...rect, height: rect.height <= HEADER ? HEADER : Math.min(rect.height, Math.max(MIN_ROW, height * LOOSE)) }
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
    if (next > 0) out.splitters.push({ id: `${zone}-${s.key}`, zone, pair: [s.key, slots[next]!.key], vertical: false, rect: { x: area.x, y: y - GAP, width: area.width, height: GAP } })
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
    if (i < slots.length - 1) out.splitters.push({ id: `bottom-${s.key}`, zone: 'bottom', pair: [s.key, slots[i + 1]!.key], vertical: true, rect: { x: x - GAP, y: area.y, width: GAP, height: area.height } })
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
  for (const f of layout.floating) {
    const w = Math.round(clamp(f.width * width, MIN_COLUMN, width))
    const h = f.collapsed ? HEADER : Math.round(clamp(f.height * height, MIN_ROW, height))
    out.windows[f.key] = { x: Math.round(clamp(f.x * width, 0, width - w)), y: Math.round(clamp(f.y * height, 0, height - h)), width: w, height: h }
  }
  return out
}

/** Die Karte steht in einem anderen Fenster: Alle übrigen Fenster teilen sich die Fläche, nebeneinander oder zu zweit übereinander. */
export function spread(keys: WindowKey[], width: number, height: number): Arrangement {
  const out: Arrangement = { map: { x: 0, y: 0, width: 0, height: 0 }, windows: {}, splitters: [] }
  const columns = keys.length < 3 || width >= 1800 ? keys.length : 2
  const rows = Math.ceil(keys.length / columns)
  const w = (width - GAP * (columns - 1)) / columns
  const h = (height - GAP * (rows - 1)) / rows
  keys.forEach((key, i) => {
    const column = i % columns
    // Bleibt am Ende ein Platz frei, füllt das letzte Fenster die ganze Reihe.
    const wide = i === keys.length - 1 && column === 0 && columns > 1
    out.windows[key] = { x: Math.round(column * (w + GAP)), y: Math.round(Math.floor(i / columns) * (h + GAP)), width: Math.round(wide ? width : w), height: Math.round(h) }
  })
  return out
}

/**
 * Verschiebt einen Griff um `delta` Pixel nach rechts oder unten.
 * `seen` ist die Anordnung, wie sie gerade zu sehen ist, falls die einfache Ansicht Fenster weglässt.
 */
export function resize(layout: Layout, splitter: Pick<Splitter, 'zone' | 'pair'>, delta: number, width: number, height: number, seen = layout): Layout {
  const next = copy(layout)
  const { zone, pair } = splitter
  if (!pair) {
    const now = columns(seen, width)
    const room = width - MIN_MAP - (now.left ? GAP : 0) - (now.right ? GAP : 0)
    if (zone === 'left') next.leftWidth = Math.round(clamp(now.left + delta, MIN_COLUMN, room - now.right))
    else if (zone === 'right') next.rightWidth = Math.round(clamp(now.right - delta, MIN_COLUMN, room - now.left))
    else next.bottomHeight = Math.round(clamp(rowHeight(seen, height) - delta, MIN_ROW, height * 0.65))
    return next
  }
  const rects = arrange(seen, width, height).windows
  const side = zone === 'bottom' ? 'width' : 'height'
  const [a, b] = pair.map((key) => next[zone].find((s) => s.key === key)!) as [Slot, Slot]
  const [first, second] = [rects[a.key]![side], rects[b.key]![side]]
  const least = zone === 'bottom' ? 180 : 90
  const both = first + second
  const share = clamp(first + delta, Math.min(least, both / 2), both - Math.min(least, both / 2)) / both
  const sum = a.size + b.size
  a.size = Math.max(MIN_SHARE, Number((sum * share).toFixed(3)))
  b.size = Math.max(MIN_SHARE, Number((sum * (1 - share)).toFixed(3)))
  return next
}

/** Zieht ein freies Fenster an einer Seite oder Ecke größer oder kleiner. `edges` nennt die Seiten: n, e, s, w. */
export function stretch(layout: Layout, key: WindowKey, edges: string, dx: number, dy: number, width: number, height: number): Layout {
  const r = arrange(layout, width, height).windows[key]!
  const next = { ...r }
  if (edges.includes('e')) next.width = clamp(r.width + dx, MIN_COLUMN, width - r.x)
  if (edges.includes('s')) next.height = clamp(r.height + dy, MIN_ROW, height - r.y)
  if (edges.includes('w')) next.width = clamp(r.width - dx, MIN_COLUMN, r.x + r.width)
  if (edges.includes('n')) next.height = clamp(r.height - dy, MIN_ROW, r.y + r.height)
  if (edges.includes('w')) next.x = r.x + r.width - next.width
  if (edges.includes('n')) next.y = r.y + r.height - next.height
  return float(layout, key, next, width, height)
}

/** Wo ein gezogenes Fenster andockt: über einer vorhandenen Spalte oder Reihe und dicht am Rand. Sonst bleibt es frei liegen. */
export function dropTarget(layout: Layout, key: WindowKey, x: number, y: number, width: number, height: number): { zone: Zone; index: number } | undefined {
  const { map, windows } = arrange(layout, width, height)
  const zone: Zone | undefined = x < (layout.left.length ? map.x : EDGE) ? 'left'
    : x > (layout.right.length ? map.x + map.width : width - EDGE) ? 'right'
      : y > (layout.bottom.length ? map.height : height - EDGE) ? 'bottom' : undefined
  if (!zone) return undefined
  const others = layout[zone].filter((s) => s.key !== key)
  const index = others.filter((s) => {
    const r = windows[s.key]!
    return zone === 'bottom' ? x > r.x + r.width / 2 : y > r.y + r.height / 2
  }).length
  return { zone, index }
}
