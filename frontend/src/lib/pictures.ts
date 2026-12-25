/**
 * Kleine gezeichnete Szenen für Einführung, Lektionen und Hilfe. Alles entsteht aus eigenen Grundformen,
 * die Texte darin sind nur Beiwerk: Was wichtig ist, steht immer auch neben dem Bild.
 */
const RED = '#e3121b'
const FIRE = '#c92a2a'
const EMS = '#d9480f'
const POLICE = '#1b7a3d'
const THW = '#1864ab'
const GOLD = '#ffc531'
const GREEN = '#2f9e44'
const INK = '#e8e8e8'
const DIM = '#9a9a9a'
const CARD = '#262626'
const EDGE = '#4a4a4a'

type Anchor = 'start' | 'middle' | 'end'

const rect = (x: number, y: number, w: number, h: number, fill: string, r = 3, more = '') =>
  `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" ${more}/>`
const text = (x: number, y: number, label: string, size = 11, fill = INK, anchor: Anchor = 'middle', weight = 600) =>
  `<text x="${x}" y="${y}" font-size="${size}" fill="${fill}" text-anchor="${anchor}" font-weight="${weight}">${label}</text>`
const line = (d: string, color = DIM, width = 3, more = '') =>
  `<path d="${d}" fill="none" stroke="${color}" stroke-width="${width}" stroke-linecap="round" stroke-linejoin="round" ${more}/>`
const dot = (x: number, y: number, r: number, fill: string) => `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill}"/>`
const at = (x: number, y: number, body: string, scale = 1) => `<g transform="translate(${x} ${y}) scale(${scale})">${body}</g>`

/** Wache mit so vielen Toren, 34 + 24 je Tor breit und 52 hoch. */
const house = (x: number, y: number, color: string, gates = 1, extra = 0) => {
  const w = 18 + gates * 26
  let body = `<path d="M-4 18 ${w / 2} 0 ${w + 4} 18z" fill="${color}"/>${rect(0, 18, w, 34, '#d8d8d8', 0)}`
  for (let i = 0; i < gates; i++) {
    const fresh = i >= gates - extra
    body += rect(9 + i * 26, 28, 21, 24, fresh ? GOLD : '#5c5c5c', 1) + line(`M${11 + i * 26} 34h17M${11 + i * 26} 40h17M${11 + i * 26} 46h17`, fresh ? '#b98500' : '#474747', 1.5)
  }
  return at(x, y, body)
}
/** Fahrzeug nach rechts, 62 breit und 32 hoch. */
const truck = (x: number, y: number, color: string, light = true, scale = 1) => at(x, y,
  (light ? `<g class="blink">${dot(49, 2, 7, 'rgb(80 160 255 / 45%)')}${rect(45, 0, 8, 4, '#5aa9ff', 1)}</g>` : '')
  + rect(0, 5, 40, 20, color, 2) + `<path d="M41 5h12l8 10v10H41z" fill="${color}"/><path d="M45 8h7l5 7H45z" fill="#cfe8ff"/>`
  + rect(0, 15, 61, 3, '#fff', 0) + dot(12, 26, 5.5, '#111') + dot(12, 26, 2, '#888') + dot(49, 26, 5.5, '#111') + dot(49, 26, 2, '#888'), scale)
/** Person, 20 breit und 40 hoch. */
const person = (x: number, y: number, color: string) => at(x, y, dot(10, 8, 7, '#f0c8a0') + `<path d="M3 6a7 7 0 0 1 14 0z" fill="${color}"/><path d="M0 40V26a8 8 0 0 1 8-8h4a8 8 0 0 1 8 8v14z" fill="${color}"/>` + rect(0, 29, 20, 3, '#ffe98a', 0))
const coin = (x: number, y: number, r = 10) => dot(x, y, r, '#b98500') + dot(x, y - 1.5, r, GOLD) + text(x, y + r * 0.32, 'C', r * 1.1, '#7a5600')
/** Einsatzort, die Spitze liegt bei x, y. */
const pin = (x: number, y: number, color = RED) => at(x, y, `<path d="M0 0C-4-9-13-13-13-23a13 13 0 0 1 26 0C13-13 4-9 0 0z" fill="${color}" stroke="#fff" stroke-width="1.5"/>${text(0, -17, '!', 17, '#fff')}`)
const button = (x: number, y: number, w: number, label: string, glow = false, fill = RED) =>
  (glow ? `<g class="glow">${rect(x - 5, y - 5, w + 10, 32, 'none', 9, `stroke="${GOLD}" stroke-width="4"`)}</g>` : '') + rect(x, y, w, 22, fill, 4) + text(x + w / 2, y + 15, label, 11, '#fff')
const arrow = (x1: number, y1: number, x2: number, y2: number, color = DIM) => {
  const a = Math.atan2(y2 - y1, x2 - x1)
  const wing = (turn: number) => `${(x2 - 9 * Math.cos(a + turn)).toFixed(1)} ${(y2 - 9 * Math.sin(a + turn)).toFixed(1)}`
  return line(`M${x1} ${y1}L${x2} ${y2}M${wing(0.6)}L${x2} ${y2}L${wing(-0.6)}`, color)
}
/** Der dicke Pfeil, den auch die Einführung benutzt, er zeigt nach unten auf x, y. */
const pointer = (x: number, y: number) => `<g class="bob"><path d="M${x} ${y}l-13-15h8v-16h10v16h8z" fill="${GOLD}" stroke="#000" stroke-width="1.5" stroke-linejoin="round"/></g>`
const card = (x: number, y: number, w: number, h: number, body = '') => rect(x, y, w, h, CARD, 5, `stroke="${EDGE}"`) + body
const status = (x: number, y: number, n: number, color: string, ink = '#fff') => rect(x, y, 22, 20, color, 4, 'stroke="#fff" stroke-opacity=".35"') + text(x + 11, y + 15, String(n), 13, ink)
const roads = line('M0 116C60 96 110 128 170 100S280 70 330 84M96 0C104 40 84 80 112 118S130 150 128 160M236 0C228 40 250 60 246 92S270 140 266 160', '#4d4d4d', 7)
const map = rect(0, 0, 320, 150, '#1f2a22', 0) + rect(214, 100, 80, 40, '#23402a', 12) + `<path d="M0 0h70C74 26 40 44 0 40z" fill="#1d3a52"/>` + roads
const bubble = (x: number, y: number, w: number, h: number, body: string) => rect(x, y, w, h, '#fff', 8) + body

const SCENES = {
  loop: () => house(14, 26, FIRE) + text(36, 98, 'Wache') + arrow(70, 58, 92, 58) + truck(100, 42, FIRE) + text(131, 98, 'Fahrzeug') + arrow(170, 58, 192, 58)
    + pin(214, 80) + text(214, 98, 'Einsatz') + arrow(236, 58, 258, 58) + coin(276, 66) + coin(288, 58) + coin(280, 50) + text(282, 98, 'Credits')
    + line('M282 108c0 26-20 28-60 28H90c-34 0-54-4-54-24', GOLD) + line('M29 119l7-9 7 9', GOLD) + text(160, 128, 'davon baust du weiter aus', 11, GOLD),
  station: () => map + `<circle cx="150" cy="82" r="64" fill="rgb(255 197 49 / 13%)" stroke="${GOLD}" stroke-width="2" stroke-dasharray="6 5"/>` + house(126, 46, FIRE)
    + pin(100, 72) + pin(196, 60) + pin(180, 132) + text(278, 20, 'Umkreis', 11, GOLD),
  vehicle: () => house(12, 48, FIRE, 2) + line('M0 101h320', '#4d4d4d', 4) + truck(98, 62, FIRE, true, 1.25) + person(196, 58, THW) + person(222, 58, THW) + person(248, 58, THW)
    + text(240, 118, 'Besatzung') + text(136, 118, 'Fahrzeug') + text(46, 118, 'Stellplatz'),
  mission: () => map + pin(206, 62) + card(10, 24, 150, 84, rect(10, 24, 150, 22, RED, 5) + text(20, 39, 'Brennt Mülleimer', 11, '#fff', 'start') + text(20, 64, 'Es fehlt:', 11, DIM, 'start')
    + text(20, 80, '1 Löschfahrzeug', 11, GOLD, 'start') + button(98, 82, 54, 'Alarm')) + truck(228, 104, FIRE),
  alarm: () => card(14, 14, 196, 62, [0, 1].map((i) => rect(24, 25 + i * 24, 14, 14, i ? '#111' : GREEN, 3, `stroke="${DIM}"`) + status(46, 22 + i * 24, 2, GREEN)
    + text(78, 37 + i * 24, i ? 'Florian 1/33' : 'Florian 1/44', 12, INK, 'start')).join('') + line('M27 32l3 4 6-8', '#fff', 2.5)) + button(90, 112, 90, 'Alarmieren', true) + pointer(135, 104)
    + arrow(200, 123, 232, 110) + truck(238, 88, FIRE),
  credits: () => card(14, 20, 130, 56, text(26, 42, 'Einsatz fertig', 11, DIM, 'start') + text(26, 64, '+ 450 Credits', 15, '#69db7c', 'start')) + arrow(152, 48, 178, 48) + [0, 1, 2, 3].map((i) => coin(204, 84 - i * 12, 14)).join('')
    + arrow(230, 48, 252, 32) + house(258, 4, FIRE) + arrow(230, 62, 252, 82) + truck(256, 78, EMS, false) + text(160, 128, 'Sparen, ausbauen, größere Einsätze schaffen', 11, GOLD),
  guide: () => card(18, 18, 284, 118) + rect(18, 18, 284, 20, '#333', 5) + button(196, 100, 84, 'Drück mich', true) + pointer(238, 92)
    + bubble(38, 50, 138, 50, text(48, 68, 'Hier geht es weiter', 12, '#111', 'start') + rect(48, 76, 96, 4, '#bbb', 2) + rect(48, 85, 70, 4, '#bbb', 2)),
  expand: () => house(24, 42, FIRE, 1) + text(46, 112, 'Stufe 1') + arrow(88, 72, 128, 72, GOLD) + house(146, 42, FIRE, 3, 2) + text(194, 112, 'Stufe 3') + text(284, 60, '+ Platz', 13, GOLD) + text(284, 78, '+ Personal', 13, GOLD),
  shop: () => card(14, 12, 136, 122, truck(44, 28, FIRE, false, 1.2) + text(26, 88, 'LF 20', 13, '#fff', 'start') + rect(26, 98, 112, 5, '#444', 2) + rect(26, 98, 84, 5, '#3b9fe0', 2) + rect(26, 110, 112, 5, '#444', 2) + rect(26, 110, 60, 5, GOLD, 2))
    + text(170, 40, 'Besatzung', 12, INK, 'start') + person(172, 50, THW) + person(196, 50, THW) + person(220, 50, THW) + button(170, 108, 120, 'LF 20 kaufen', true) + pointer(230, 100),
  staff: () => `<path d="M22 62l54-26v60L22 74z" fill="${RED}"/>` + rect(12, 60, 14, 17, '#d8d8d8', 3) + line('M34 78l6 24', '#d8d8d8', 6) + line('M90 48l14-8M94 66h16M90 84l14 8', GOLD)
    + [0, 1, 2, 3].map((i) => person(130 + i * 30, 48, i < 2 ? THW : '#b98500')).join('') + text(280, 74, '+ 2', 24, GOLD) + text(186, 116, 'Neue Leute für deine Wache'),
  training: () => rect(16, 16, 128, 78, '#20462f', 4, 'stroke="#a9865a" stroke-width="5"') + text(80, 46, 'Lehrgang', 14, '#fff') + text(80, 68, 'Atemschutz', 14, '#fff') + person(170, 52, THW) + person(198, 52, THW)
    + arrow(228, 72, 250, 72, GOLD) + person(262, 52, FIRE) + dot(286, 56, 10, GOLD) + line('M281 56l4 4 6-8', '#5a3f00', 3) + text(160, 122, 'Fachkräfte bringen Spezialfahrzeuge auf die Straße'),
  status: () => ([[1, GREEN, 'frei'], [2, GREEN, 'auf der Wache'], [3, '#f2c80f', 'auf Anfahrt'], [4, '#f08c00', 'am Einsatzort'], [5, '#e03131', 'will sprechen'], [6, '#000', 'nicht bereit']] as [number, string, string][])
    .map(([n, color, name], i) => status(20 + Math.floor(i / 3) * 150, 18 + (i % 3) * 40, n, color, n === 3 ? '#111' : '#fff') + text(52 + Math.floor(i / 3) * 150, 33 + (i % 3) * 40, name, 13, INK, 'start')).join(''),
  aao: () => [1, 2, 3].map((n, i) => rect(20 + i * 52, 28, 42, 40, i ? '#333' : GOLD, 7, 'stroke="#777" stroke-width="2"') + text(41 + i * 52, 56, String(n), 22, i ? INK : '#111')).join('') + arrow(41, 78, 41, 96, GOLD)
    + truck(14, 100, FIRE, false) + truck(82, 100, FIRE, false) + truck(150, 100, EMS, false) + text(188, 40, 'Eine Taste,', 13, INK, 'start') + text(188, 58, 'alle Fahrzeuge', 13, INK, 'start') + text(188, 76, 'ausgewählt', 13, INK, 'start'),
  alliance: () => house(18, 12, FIRE) + house(18, 82, EMS) + house(256, 82, POLICE) + house(256, 12, THW) + line('M72 48l58 26M72 112l58-26M250 48l-58 26M250 112l-58-26', GOLD, 3, 'stroke-dasharray="2 8"') + pin(161, 104) + text(161, 126, 'gemeinsam'),
  grow: () => map + house(26, 60, FIRE) + house(134, 24, EMS) + house(208, 50, POLICE) + house(140, 94, THW) + [[48, 92], [156, 56], [230, 82], [162, 126]].map(([x, y]) => `<circle cx="${x}" cy="${y}" r="46" fill="none" stroke="${GOLD}" stroke-opacity=".6" stroke-width="2" stroke-dasharray="6 5"/>`).join(''),
  calls: () => dot(52, 74, 36, '#6741d9') + `<path d="M36 60c0 20 12 32 32 32l5-9-10-7-6 4c-5-3-8-7-10-12l5-5-5-11z" fill="#fff"/>` + bubble(108, 22, 190, 34, text(118, 43, 'Notruf 112, wo genau ist es?', 11, '#111', 'start'))
    + rect(128, 66, 178, 34, '#d5e8ff', 8) + text(138, 87, 'Es brennt in der Küche!', 11, '#111', 'start') + button(108, 112, 120, 'Stichwort vergeben'),
  map: () => map + house(20, 72, FIRE) + pin(250, 62) + line('M60 112C110 126 160 100 200 88S240 80 248 66', GOLD, 4, 'stroke-dasharray="1 9"') + truck(118, 80, FIRE),
  persons: () => truck(14, 72, EMS, true, 1.3) + arrow(108, 92, 146, 92) + rect(162, 34, 126, 78, '#d8d8d8', 2) + rect(206, 42, 36, 30, '#fff', 3) + `<path d="M220 46h8v8h8v7h-8v8h-8v-8h-8v-7h8z" fill="${RED}"/>`
    + [172, 252].map((x) => rect(x, 48, 24, 12, '#6b8fa8', 1) + rect(x, 72, 24, 12, '#6b8fa8', 1)).join('') + rect(214, 88, 20, 24, '#5c5c5c', 1) + text(225, 130, 'Krankenhaus'),
  equipment: () => truck(150, 58, FIRE, false, 1.7) + rect(48, 70, 78, 30, '#8a8a8a', 3) + line('M126 94h26', DIM, 4) + dot(86, 104, 9, '#111') + dot(86, 104, 3, '#888') + text(86, 128, 'Anhänger') + text(204, 128, 'Zugfahrzeug') + line('M0 116h320', '#4d4d4d', 3),
  statistics: () => line('M34 14v104h260', DIM) + [40, 62, 54, 78, 90].map((h, i) => rect(54 + i * 46, 117 - h, 28, h, i === 4 ? GOLD : '#4b8fd0', 2)).join('') + text(164, 138, 'Letzte Tage', 11, DIM),
  discordJoin: () => card(20, 14, 280, 122) + rect(20, 14, 56, 122, '#1b1b1f', 5) + dot(48, 40, 15, '#5865f2') + text(48, 45, 'LL', 13, '#fff') + dot(48, 76, 15, '#333') + dot(48, 112, 15, '#333')
    + text(188, 50, 'Du wurdest eingeladen', 13) + text(188, 72, 'Leitstelle-Live', 16, '#fff') + button(118, 94, 140, 'Einladung annehmen', true, '#248046'),
  discordCode: () => card(20, 14, 280, 122) + text(160, 44, 'Dein Code', 12, DIM) + rect(66, 54, 188, 42, '#111', 6, `stroke="${GOLD}" stroke-width="2"`) + text(160, 84, 'A B C D 2 3 4 5', 22, '#fff') + text(160, 120, '10 Minuten gültig', 11, DIM),
  discordCommand: () => card(20, 14, 280, 122) + text(34, 38, '# konto-verknüpfen', 13, INK, 'start') + rect(34, 48, 252, 32, '#111', 6) + text(46, 69, '/verknuepfen', 13, '#8ea1ff', 'start') + text(136, 69, 'ABCD2345', 13, '#fff', 'start') + text(34, 104, 'Bot: Verknüpft mit dem Spielkonto', 11, '#69db7c', 'start') + text(34, 121, 'Deine Rollen kommen gleich.', 11, '#69db7c', 'start'),
}

export type PictureName = keyof typeof SCENES

const drawn = new Map<PictureName, string>()
/** Inhalt des SVG im Feld 320 × 150. */
export function picture(name: PictureName): string {
  let body = drawn.get(name)
  if (!body) drawn.set(name, (body = SCENES[name]()))
  return body
}
export const PICTURE_NAMES = Object.keys(SCENES) as PictureName[]
