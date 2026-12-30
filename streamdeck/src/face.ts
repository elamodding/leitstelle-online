/** Aussehen einer Taste, unabhängig vom Gerät. */
export interface Face {
  /** Kleine Zeile oben. */
  label: string
  icon?: string
  /** Große Zahl oder kurzer Text in der Mitte. */
  big?: string
  /** Bis zu zwei Zeilen Text in der Mitte statt der Zahl. */
  text?: string
  /** Kleine Zeile unten. */
  line?: string
  /** Farbe des Balkens und des Symbols. */
  color?: string
  /** Ganze Taste rot, zum Beispiel beim Notruf. */
  alarm?: boolean
  /** Alarm blinkt. */
  blink?: boolean
  /** Geht gerade nicht. */
  dim?: boolean
}

const RED = '#e3121b'
const ICONS: Record<string, string> = {
  mission: 'M12 3.5 21.5 20h-19zM12 10v4.5M12 17v.01',
  phone: 'M6.5 3.5 10 8 8 10.5c1 2.4 3.1 4.5 5.5 5.5L16 14l4.5 3.5-2 3C10.500 21 3 13.500 3.500 5.500z',
  radio: 'M8 9.5h8V20H8zM10 9.5V3.5M11 13h2M11 16.500h2M17.500 5a4 4 0 0 1 2 3.500',
  next: 'M4 5l7 7-7 7M12.500 5l7 7-7 7',
  left: 'M19 12H5M11 6l-6 6 6 6',
  right: 'M5 12h14M13 6l6 6-6 6',
  alarm: 'M5 18.500h14M7 18.500v-6a5 5 0 0 1 10 0v6M12 3v2M4.500 6l1.500 1.500M19.500 6 18 7.500',
  choose: 'M4 12.500l5 5L20 6.500',
  list: 'M4 6h2M9 6h11M4 12h2M9 12h11M4 18h2M9 18h11',
  coins: 'M12 11c4.400 0 7.500-1.300 7.500-3.300S16.400 4.500 12 4.500 4.500 5.800 4.500 7.700 7.600 11 12 11zM4.500 7.700v4.300c0 2 3.100 3.300 7.500 3.300s7.500-1.300 7.500-3.300V7.700M4.500 12v4.300c0 2 3.100 3.200 7.500 3.200s7.500-1.200 7.500-3.200V12',
  sound: 'M4 9.500v5h3.500L12 18.500v-13L7.500 9.500zM15.500 9a4.500 4.500 0 0 1 0 6M18 6.500a8 8 0 0 1 0 11',
  mute: 'M4 9.500v5h3.500L12 18.500v-13L7.500 9.500zM16 9.500l5 5M21 9.500l-5 5',
  map: 'M3.500 6.500 9 4l6 2.500L20.500 4v13.500L15 20l-6-2.500L3.500 20zM9 4v13.500M15 6.500V20',
  plus: 'M10.500 4a6.500 6.500 0 1 1 0 13 6.500 6.500 0 0 1 0-13zM15.500 15.500 20 20M10.500 7.500v6M7.500 10.500h6',
  minus: 'M10.500 4a6.500 6.500 0 1 1 0 13 6.500 6.500 0 0 1 0-13zM15.500 15.500 20 20M7.500 10.500h6',
  share: 'M12 15V4M8 7.500 12 3.500l4 4M5 12v8h14v-8',
  home: 'M4 20V10l8-6 8 6v10M15 14H9M12 11l-3 3 3 3',
  station: 'M4 20V9.500L12 4l8 5.500V20zM9 20v-6h6v6',
  vehicle: 'M2.500 16.500v-9h11v9M13.500 10h4l4 3.500v3h-2M9.500 16.500h5M4.500 16.500a2.500 2.500 0 1 0 5 0 2.500 2.500 0 0 0-5 0zM14.500 16.500a2.500 2.500 0 1 0 5 0 2.500 2.500 0 0 0-5 0z',
  people: 'M9 11.500a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7zM2.500 20c0-4 2.900-6 6.500-6s6.500 2 6.500 6M16 5a3.500 3.500 0 0 1 0 6.400M18 14.500c2.200.8 3.500 2.700 3.500 5.500',
  mail: 'M3.500 6h17v12.500h-17zM4 6.500l8 6.500 8-6.500',
  target: 'M12 3.500a8.500 8.500 0 1 0 8.500 8.500M12 8a4 4 0 1 0 4 4M12 12l5-5M17 7V3.500L20.500 7z',
  calendar: 'M4 6h16v14H4zM4 10.500h16M8 3.500V8M16 3.500V8',
  chart: 'M4 20h16M7 17v-5M12 17V6M17 17v-8',
  bolt: 'M13 3 5.500 13.500H11L10 21l8-11h-5.500z',
  flag: 'M6 21V4M6 4.500h12l-3 4 3 4H6',
  help: 'M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM9.500 9.500a2.500 2.500 0 1 1 3.500 2.300c-.7.300-1 .8-1 1.700M12 16.500v.01',
  sliders: 'M4 7h9M17 7h3M4 17h3M11 17h9M13 4.500v5M11 14.500v5',
  link: 'M10 14l4-4M8.500 11 6 13.500a3.200 3.200 0 0 0 4.500 4.500L13 15.500M15.500 13 18 10.500A3.200 3.200 0 0 0 13.500 6L11 8.500',
}
export const hasIcon = (name: string) => name in ICONS

const escape = (text: string) => text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`).replace(/[\u0000-\u001f]/g, ' ')

/** Ungefähre Breite je Zeichen in einer schmalen fetten Schrift, reicht zum Verkleinern. */
const WIDE = 0.58
const fit = (text: string, size: number, width: number) => Math.min(size, Math.floor(width / (Math.max(1, text.length) * WIDE)))

/** Kürzt auf eine Breite, die bei dieser Schriftgröße hineinpasst. */
export function shorten(text: string, size: number, width: number): string {
  const most = Math.floor(width / (size * WIDE))
  return text.length <= most ? text : `${text.slice(0, Math.max(1, most - 1)).trimEnd()}…`
}

/** Teilt Text auf höchstens zwei möglichst gleich lange Zeilen auf. */
export function split(text: string): string[] {
  const words = text.trim().split(/\s+/)
  if (words.length < 2 || text.length <= 7) return [text.trim()]
  let best: string[] = [text.trim()]
  let longest = text.length
  for (let i = 1; i < words.length; i++) {
    const lines = [words.slice(0, i).join(' '), words.slice(i).join(' ')]
    const length = Math.max(...lines.map((l) => l.length))
    if (length < longest) [best, longest] = [lines, length]
  }
  return best
}

/** 1.234.567 wird zu „1,23 Mio.“, damit jede Zahl auf die Taste passt. */
export function compact(value: number): string {
  if (Math.abs(value) < 100_000) return value.toLocaleString('de-DE')
  const [part, unit] = Math.abs(value) < 1_000_000 ? [value / 1000, 'Tsd.'] : Math.abs(value) < 1_000_000_000 ? [value / 1_000_000, 'Mio.'] : [value / 1_000_000_000, 'Mrd.']
  // Abrunden, sonst stünde dort mehr, als da ist.
  const digits = Math.abs(part) < 10 ? 2 : Math.abs(part) < 100 ? 1 : 0
  return `${(Math.trunc(part * 10 ** digits) / 10 ** digits).toLocaleString('de-DE')} ${unit}`
}

/** Zeichnet eine Taste mit 144 mal 144 Punkten. {@code lit}: heller Moment beim Blinken. */
export function draw(face: Face, lit = true): string {
  const alarm = !!face.alarm && (lit || !face.blink)
  const ink = alarm ? '#fff' : face.dim ? '#8b9096' : '#fff'
  const accent = alarm ? '#fff' : face.dim ? '#5b6066' : face.color ?? RED
  const font = 'font-family="Barlow Condensed, Arial Narrow, Helvetica Neue, Arial, sans-serif" font-weight="700" text-anchor="middle"'
  const text = (value: string, y: number, size: number, fill: string, width = 130) => {
    const sized = Math.max(15, fit(value, size, width))
    return `<text x="72" y="${y}" font-size="${sized}" fill="${fill}" ${font}>${escape(shorten(value, sized, width))}</text>`
  }
  const parts = [
    `<rect width="144" height="144" fill="${alarm ? RED : '#16181b'}"/>`,
    alarm ? '' : `<rect width="144" height="7" fill="${accent}"/>`,
    text(face.label, 32, 21, alarm ? '#fff' : '#b9bec4'),
  ]
  const icon = face.icon ? ICONS[face.icon] : undefined
  const mark = (size: number, x: number, y: number) =>
    icon ? `<g transform="translate(${x} ${y}) scale(${size / 24})" fill="none" stroke="${accent}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="${icon}"/></g>` : ''
  if (face.big !== undefined) {
    if (icon && face.big.length <= 3) parts.push(mark(48, 14, 46), `<text x="98" y="92" font-size="${fit(face.big, 58, 66)}" fill="${ink}" ${font}>${escape(face.big)}</text>`)
    else parts.push(text(face.big, 90, 46, ink))
  } else if (face.text !== undefined) {
    const lines = split(face.text)
    if (lines.length === 1) parts.push(text(lines[0]!, 86, 40, ink))
    else {
      const size = Math.max(17, Math.min(...lines.map((l) => fit(l, 30, 130))))
      lines.forEach((l, i) => parts.push(text(l, 70 + i * (size + 4), size, ink)))
    }
  } else parts.push(mark(66, 39, 42))
  if (face.line) parts.push(text(face.line, 129, 21, alarm ? '#fff' : face.dim ? '#8b9096' : '#fff'))
  return `<svg xmlns="http://www.w3.org/2000/svg" width="144" height="144" viewBox="0 0 144 144">${parts.join('')}</svg>`
}
export const image = (svg: string) => `data:image/svg+xml,${encodeURIComponent(svg)}`

/** Nur das Symbol, für den Bildschirm über den Drehreglern und für die Liste in der App. */
export const symbol = (name: string, size: number, color: string) =>
  `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 24 24"><path d="${ICONS[name]}" fill="none" stroke="${color}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/></svg>`
