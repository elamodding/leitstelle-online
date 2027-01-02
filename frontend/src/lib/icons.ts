import type { MissionOrg, Org } from './types'

/** Eigene Outline-Icons, 24×24, Strichfarbe = aktuelle Textfarbe. */
const ORG_PATHS: Record<MissionOrg, string> = {
  call: '<path d="M6 3.5h3.5l1.5 4.5-2.2 1.6a12 12 0 0 0 5.6 5.6l1.6-2.2 4.5 1.5V18a2.5 2.5 0 0 1-2.7 2.5A16 16 0 0 1 3.5 6.2 2.5 2.5 0 0 1 6 3.5z"/>',
  fire: '<path d="M12 3c1 3.5 5.5 5.5 5.5 10.5a5.5 5.5 0 0 1-11 0c0-2 1-3.4 2-4.5.3 1.6 1 2.4 1.9 2.8C10 8.6 10.3 5.5 12 3z"/>',
  ems: '<path d="M9.5 4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5z"/>',
  police: '<path d="M12 3l7.5 2.5v6c0 4.5-3 7.7-7.5 9.5-4.5-1.8-7.5-5-7.5-9.5v-6z"/><path d="M12 8.5v6M9 11.5h6"/>',
  thw: '<circle cx="12" cy="12" r="3.5"/><path d="M12 4v3M12 17v3M4 12h3M17 12h3M6.3 6.3l2.2 2.2M15.5 15.5l2.2 2.2M17.7 6.3l-2.2 2.2M8.5 15.5l-2.2 2.2"/>',
  water: '<path d="M3 8c2 0 2 1.6 4.5 1.6S10 8 12 8s2 1.6 4.5 1.6S19 8 21 8M3 13c2 0 2 1.6 4.5 1.6S10 13 12 13s2 1.6 4.5 1.6S19 13 21 13M3 18c2 0 2 1.6 4.5 1.6S10 18 12 18s2 1.6 4.5 1.6S19 18 21 18"/>',
  mountain: '<path d="M2.5 19 9 7l4 7 2.5-4 6 9z"/><path d="M7.3 10.2 9 12l1.7-1.8"/>',
  sea: '<circle cx="12" cy="5" r="2"/><path d="M12 7v13M8.5 10.5h7M4 13c.5 4 3.5 7 8 7s7.5-3 8-7"/>',
  bundeswehr: '<path d="M9.5 3.5h5l-1.3 5.2 5.3-1.4v5l-5.3-1.3 1.3 5.5h-5l1.3-5.5L5.5 12.3v-5l5.3 1.4z"/><path d="M5 20h14"/>',
  'federal-police': '<path d="M12 3l7.5 2.5v6c0 4.5-3 7.7-7.5 9.5-4.5-1.8-7.5-5-7.5-9.5v-6z"/><path d="M8.5 9h7M8.5 12h7M10 15h4"/>',
  customs: '<path d="M4 20V9l8-5 8 5v11M4 20h16"/><path d="M8.5 13.5h7M8.5 16.5h7"/>',
  eod: '<circle cx="10.5" cy="14" r="6"/><path d="M14.5 9.5 17 7M17 7c.3-2 1.5-2.8 3-2.5M8 14a2.5 2.5 0 0 1 2.5-2.5"/>',
  towing: '<path d="M3 16.5V9h4.5L10 13h10.5v3.5"/><circle cx="7" cy="17.5" r="2"/><circle cx="17" cy="17.5" r="2"/><path d="M10 13 17 5.5l2 3.5"/>',
}

/** Gebäude mit eigenem Zeichen, alle anderen tragen das ihrer Organisation. */
const BUILDING_PATHS: Record<string, string> = {
  hospital: '<path d="M7 4v16M17 4v16M7 12h10"/>',
  'station-doctor': '<path d="M12 4v16M5 8l14 8M19 8L5 16"/>',
  staging: '<path d="M6 21V4M6 4.5h11l-3 3.5 3 3.5H6M3.5 21h5"/>',
  school: '<path d="M2.5 9.5 12 5l9.5 4.5L12 14z"/><path d="M6.5 11.8V16c1.5 1.6 3.3 2.4 5.5 2.4s4-.8 5.5-2.4v-4.2M21.5 9.5V15"/>',
  control: '<path d="M12 21V9M8.5 21h7M9 12.5a4.2 4.2 0 1 1 6 0M6.2 15a8 8 0 1 1 11.6 0"/>',
  'station-air': '<path d="M12 4v5M4 4h16M9 9h5a5 5 0 0 1 5 5v1H9a3 3 0 0 1-3-3 3 3 0 0 1 3-3zM6 11 2.5 9M8 19h11M11 15v4M16 15v4"/>',
  'station-seg': '<path d="M3.5 19 12 5l8.5 14z"/><path d="M12 19v-5M9.5 16.5h5"/>',
  'station-ftz': '<path d="M3.5 20V10L12 5l8.5 5v10"/><path d="M14.8 11.2a2.6 2.6 0 0 0-3.4 3.2L8 17.8l1.4 1.4 3.4-3.4a2.6 2.6 0 0 0 3.2-3.4l-1.6 1.5-1.2-1.2z"/>',
  'station-balm': '<path d="M3 19h18M6 19v-3.5h12V19"/><path d="M4.5 12V6h9v6M13.5 8h3.5l2.5 2.5V12h-15"/><circle cx="8" cy="12.5" r="1.3"/><circle cx="16.5" cy="12.5" r="1.3"/>',
  'station-care': '<path d="M3.5 11 12 3.5l8.5 7.5"/><path d="M5.5 9.5V20h13V9.5"/><path d="M12 17.5c-5.5-3.3-3.6-7 -1.5-6.5 .8.2 1.3.8 1.5 1.5 .2-.7.7-1.3 1.5-1.5 2.1-.5 4 3.2-1.5 6.5z"/>',
  'station-rail': '<rect x="6.5" y="3.5" width="11" height="12.5" rx="2.5"/><path d="M6.5 10h11M9.5 13h.01M14.5 13h.01M9 16l-3 4.5M15 16l3 4.5M7.5 18.5h9"/>',
  'station-riot': '<path d="M12 3l7.5 2.5v6c0 4.5-3 7.7-7.5 9.5-4.5-1.8-7.5-5-7.5-9.5v-6z"/><path d="M8.5 9.5h7M8.5 13h7"/>',
}

/** Vom Team hochgeladene Symbole heißen `img:<Nummer>`. */
export function uploadedIcon(icon: string | undefined): string | undefined {
  const id = /^img:(\d+)$/.exec(icon ?? '')?.[1]
  return id && `/api/v1/icons/${id}.png`
}

const image = (url: string) => `<img src="${url}" alt="" width="26" height="26">`

export const buildingIcon = (icon: string | undefined, org: Org) => {
  const url = uploadedIcon(icon)
  return url ? image(url) : svg(BUILDING_PATHS[icon ?? ''] ?? ORG_PATHS[org], 18)
}
export const orgIcon = (org: MissionOrg, size = 18) => svg(ORG_PATHS[org], size)

function svg(paths: string, size: number): string {
  return `<svg viewBox="0 0 24 24" width="${size}" height="${size}" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true">${paths}</svg>`
}

/** Fahrzeuge von oben, Front zeigt nach Norden, damit sie sich in Fahrtrichtung drehen lassen. */
const topView = (body: string, details: string, lamps: [number, number, number], rear: number) => {
  const [left, right, y] = lamps
  return `<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true"><g fill="var(--org)" stroke="#fff" stroke-width="1.2" stroke-linejoin="round">${body}</g>${details}`
    + `<g class="lamps"><circle cx="${left}" cy="${y}" r="1.5"/><circle cx="${right}" cy="${y}" r="1.5"/></g>`
    + `<path class="brake-lights" d="M${left - 0.8} ${rear}h1.8M${right - 1} ${rear}h1.8"/></svg>`
}
const GLASS = 'fill="#0d1a24" stroke="none"'
const TRUCK_BODY = '<rect x="7.5" y="1.5" width="9" height="6.5" rx="1.6"/><rect x="7" y="8.6" width="10" height="14" rx="1"/>'
const TRUCK_GLASS = `<path d="M8.8 3h6.4v1.7H8.8z" ${GLASS}/>`
const CAR_BODY = '<rect x="7.6" y="3.5" width="8.8" height="17" rx="3"/>'
const CAR_GLASS = `<path d="M9 8.2h6l.6-1.7H8.4zM9 16.4h6l.5 1.4h-7z" ${GLASS}/>`

export const VEHICLE_SVG = topView(TRUCK_BODY, `${TRUCK_GLASS}<path d="M9 12h6M9 15.5h6M9 19h6" stroke="#fff" stroke-opacity=".6" stroke-width="1"/>`, [9.2, 14.8, 6.3], 22)
/** Flüchtender Wagen von oben. */
export const FLIGHT_SVG = topView(CAR_BODY, CAR_GLASS, [10, 14, 11], 19.8)
const LADDER_SVG = topView(TRUCK_BODY, `${TRUCK_GLASS}<path d="M10 4v17M14 4v17M10 8h4M10 11h4M10 14h4M10 17h4M10 20h4" stroke="#eee" stroke-width="1.1"/>`, [8.9, 15.1, 6.3], 22)
const AMBULANCE_SVG = topView('<rect x="7.3" y="2" width="9.4" height="20" rx="1.8"/>', `<path d="M8.7 4.6h6.6v1.8H8.7z" ${GLASS}/><path d="M12 11.5v6M9 14.5h6" stroke="#fff" stroke-width="2"/>`, [9.2, 14.8, 8.4], 21.3)
const CAR_SVG = topView(CAR_BODY, CAR_GLASS, [10, 14, 11], 19.8)

/** Hubschrauber von oben, ebenfalls mit der Front nach Norden. */
export const HELICOPTER_SVG =
  '<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true"><circle cx="12" cy="10" r="9.5" fill="#fff" fill-opacity=".55" stroke="#111" stroke-width=".6"/><path d="M12 3.5c2.6 0 4 2.4 4 5.5 0 3-1.2 5-2.7 5.6L13 21h2.2v2H8.8v-2H11l-.3-6.4C9.2 14 8 12 8 9c0-3.1 1.4-5.5 4-5.5z" fill="var(--org)" stroke="#fff" stroke-width=".9" stroke-linejoin="round"/><path class="heli-rotor" d="M5.5 3.5l13 13M18.5 3.5l-13 13" stroke="#111" stroke-width="1.3" stroke-linecap="round"/></svg>'

/** Wechsellader ohne Behälter: Führerhaus, Rahmen mit Rollen und der Hakenarm, der sich ausfahren lässt. */
const SWAP_SVG = topView('<rect x="7.5" y="1.5" width="9" height="6.5" rx="1.6"/>',
  `${TRUCK_GLASS}<path d="M9.4 8.4v13.8M14.6 8.4v13.8" stroke="#39424b" stroke-width="1.8"/><path d="M9.4 12.4h5.2M9.4 16.6h5.2M9.4 21h5.2" stroke="#7b858f" stroke-width="1.1"/>`
  + '<path d="M7.6 13.6v2.8M7.6 18v2.8M16.4 13.6v2.8M16.4 18v2.8" stroke="#111" stroke-width="1.5" stroke-linecap="round"/><path class="reverse-lights" d="M9 22.4h1.4M13.6 22.4H15"/>',
  [9.2, 14.8, 6.3], 22).replace('</svg>', '<path class="hook-arm" d="M12 9v5.4M10.8 14.4h2.4" stroke="#f5c400" stroke-width="1.5" stroke-linecap="round" fill="none"/></svg>')

/** Abrollbehälter von oben, genau auf dem Rahmen des Wechselladers. Oben sitzt der Bügel für den Haken. */
const CONTAINER_FRAME = '<path d="M10.6 8.7V7.9h2.8v.8" fill="none" stroke="#f5c400" stroke-width="1"/>'
const CONTAINER_LOADS = {
  box: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".7" fill="var(--org)" stroke="#fff" stroke-width="1.1"/><path d="M7.6 11.4h8.8M7.6 14.2h8.8M7.6 17h8.8M7.6 19.8h8.8" stroke="#fff" stroke-opacity=".45" stroke-width=".8"/>',
  tank: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".7" fill="#39424b" stroke="#fff" stroke-width=".9"/><rect x="8" y="9.7" width="8" height="11.9" rx="3.6" fill="var(--org)" stroke="#fff" stroke-width=".9"/><circle cx="12" cy="13" r="1.2" fill="#fff" fill-opacity=".85"/><circle cx="12" cy="18" r="1.2" fill="#fff" fill-opacity=".85"/>',
  boat: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".7" fill="#39424b" stroke="#fff" stroke-width=".9"/><path d="M12 9.4c2.4 2.2 3.4 4.4 3.4 7v5.2H8.6v-5.2c0-2.6 1-4.8 3.4-7z" fill="#f2f2f2" stroke="var(--org)" stroke-width="1"/><path d="M10.4 15h3.2v4h-3.2z" fill="#5b636b"/>',
  flat: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".5" fill="#8a6b46" stroke="#fff" stroke-width="1"/><path d="M9.4 9v13.3M12 9v13.3M14.6 9v13.3" stroke="#5f4a30" stroke-width=".7"/><rect x="8.2" y="10.4" width="3.4" height="4.2" fill="#c9ced3" stroke="#39424b" stroke-width=".5"/><rect x="12.4" y="15.6" width="3.4" height="4.6" fill="#c9ced3" stroke="#39424b" stroke-width=".5"/>',
  hose: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".5" fill="#5b636b" stroke="#fff" stroke-width="1.1"/><rect x="8.4" y="9.8" width="7.2" height="3.4" rx=".6" fill="var(--org)"/><path d="M8.6 15h6.8M8.6 16.8h6.8M8.6 18.6h6.8M8.6 20.4h6.8" stroke="#e9dcc0" stroke-width="1.1"/>',
  power: '<rect x="6.9" y="8.7" width="10.2" height="13.9" rx=".7" fill="var(--org)" stroke="#fff" stroke-width="1.1"/><path d="M8.6 10.6h6.8M8.6 12h6.8M8.6 13.4h6.8" stroke="#111" stroke-opacity=".65" stroke-width=".8"/><path d="m12.8 14.8-3 3.4h2.2l-.8 3 3-3.6h-2.2z" fill="#f5c400"/>',
}

/** Panzer auf dem Tieflader, olivgrün mit Ketten. */
const ARMOUR = '<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">'
  + '<path d="M7 9.4h1.8v12.4H7zM15.2 9.4H17v12.4h-1.8z" fill="#23261c" stroke="#fff" stroke-width=".7"/><rect x="8.6" y="9" width="6.8" height="13" rx=".8" fill="#5c6839" stroke="#fff" stroke-width=".9"/>'
  + '<rect x="10" y="13" width="4" height="4.6" rx=".8" fill="#465029"/><path d="M12 13V8.4" stroke="#465029" stroke-width="1.4"/></svg>'

/** @param key Schlüssel des Behälters, danach richtet sich das Aussehen */
export const containerIcon = (key: string) => `<div class="container-load">${containerSvg(key)}</div>`
export function containerSvg(key: string): string {
  if (key.startsWith('pz-')) return ARMOUR
  const load = /tank|loesch|wasser|waldbrand/.test(key) ? 'tank' : /mzb/.test(key) ? 'boat' : /nea/.test(key) ? 'power' : /wfs/.test(key) ? 'hose'
    : /^ab-(l|schiene|telestapler|schlauch)$/.test(key) ? 'flat' : 'box'
  return `<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">${CONTAINER_LOADS[load]}${CONTAINER_FRAME}</svg>`
}

const TOP_VIEWS: Record<string, string> = {
  helicopter: HELICOPTER_SVG, ladder: LADDER_SVG, ambulance: AMBULANCE_SVG, car: CAR_SVG, swap: SWAP_SVG,
}

export const topViewOf = (icon: string | undefined) => TOP_VIEWS[icon ?? ''] ?? VEHICLE_SVG

const CAR_COLORS = ['#e8e8e8', '#9aa3ad', '#3f6ea8', '#a83a3a', '#3b3f45', '#c9b26a']

/** Privatwagen einer Einsatzkraft auf dem Weg zur Wache, ohne Blaulicht und kleiner als die Einsatzfahrzeuge. */
export function carIcon(seed: number): string {
  const paint = CAR_COLORS[seed % CAR_COLORS.length]
  return `<div><svg viewBox="0 0 12 20" width="9.6" height="16" aria-hidden="true"><rect x="1.2" y=".7" width="9.6" height="18.6" rx="3.4" fill="${paint}" stroke="#fff" stroke-width="1.2"/>`
    + `<path d="M2.8 7.4q3.2-2.2 6.4 0l-.7 2q-2.5-1.1-5 0zM3.2 15.4q2.8 1.2 5.6 0l-.6-1.6q-2.2.7-4.4 0z" ${GLASS}/></svg></div>`
}

/** Krankenwagen einer Klinik von oben, weiß mit rotem Streifen. */
export const TRANSFER_CAR = '<div><svg viewBox="0 0 12 20" width="13" height="22" aria-hidden="true"><rect x="1.2" y=".7" width="9.6" height="18.6" rx="2" fill="#f4f4f2" stroke="#1b1b1b" stroke-width=".8"/>'
  + `<path d="M2.4 5.4q3.6-2 7.2 0l-.6 2q-3-1-6 0z" ${GLASS}/><path d="M1.6 9.4h8.8v1.8H1.6z" fill="#e3121b"/><path d="M5.3 12.6h1.4v1.7h1.7v1.4H6.7v1.7H5.3v-1.7H3.6v-1.4h1.7z" fill="#e3121b"/></svg></div>`

/** Anhänger von oben, die Deichsel zeigt nach Norden zum Zugfahrzeug. */
const TRAILER_FRAME = '<path d="M12 0v3M12 1.5 8.6 7M12 1.5 15.4 7" fill="none" stroke="#c9ced3" stroke-width="1.2" stroke-linecap="round"/><path d="M6.6 13.4v4.4M17.4 13.4v4.4" stroke="#111" stroke-width="1.8" stroke-linecap="round"/>'
const TRAILER_LOADS = {
  box: '<rect x="7.4" y="6.4" width="9.2" height="14.6" rx="1" fill="var(--org)" stroke="#fff" stroke-width="1.2"/><path d="M12 8.4v10.8M9.4 11h5.2M9.4 16.4h5.2" stroke="#fff" stroke-opacity=".6"/>',
  boat: '<rect x="8" y="6.4" width="8" height="14.6" fill="#5b636b"/><path d="M12 4.6c3 2.6 4 5.6 4 9V21H8v-7.4c0-3.4 1-6.4 4-9z" fill="#f2f2f2" stroke="var(--org)" stroke-width="1.3" stroke-linejoin="round"/><path d="M10 12h4v5.6h-4z" fill="#5b636b"/>',
  hover: '<rect x="6.8" y="5.6" width="10.4" height="15.4" rx="4.6" fill="#1f2428" stroke="#fff" stroke-width=".9"/><path d="M12 6.8c2.4 1.6 3.4 3.6 3.4 6v4.6H8.6v-4.6c0-2.4 1-4.4 3.4-6z" fill="#f2f2f2" stroke="var(--org)" stroke-width="1.1" stroke-linejoin="round"/><path d="M9.8 11.4q2.2-1.4 4.4 0l-.4 1.8h-3.6z" fill="#0d1a24"/><circle cx="12" cy="17.6" r="2.5" fill="#5b636b" stroke="#111" stroke-width=".5"/><path d="M12 15.3v4.6M9.7 17.6h4.6" stroke="#fff" stroke-width=".7"/>',
  light: '<rect x="8" y="8" width="8" height="12.6" rx=".8" fill="var(--org)" stroke="#fff" stroke-width="1.1"/><path d="M12 10v8" stroke="#c9ced3" stroke-width="1.6"/><path d="M8.8 9.6h2.4v2.4H8.8zM12.8 9.6h2.4v2.4h-2.4z" fill="#ffe680" stroke="#111" stroke-width=".4"/>',
  flatbed: '<rect x="7.4" y="6.4" width="9.2" height="14.6" rx=".6" fill="#5b636b" stroke="#fff" stroke-width="1.1"/><path d="M9 8h6v2.4H9z" fill="#d9a400"/><rect x="9.2" y="10.6" width="5.6" height="8.6" rx="1" fill="#f5c400" stroke="#111" stroke-width=".5"/><path d="M10.2 13.4h3.6v2.4h-3.6z" fill="#0d1a24"/>',
}

export const trailerIcon = (key: string, org: Org) => `<div class="trailer org-${org}">${trailerSvg(key)}</div>`
/** @param key Schlüssel des Anhängers, danach richtet sich die Ladung */
export function trailerSvg(key: string): string {
  const load = /luftkissen/.test(key) ? 'hover' : /mzb|mzab|mrb|rtb|schlb|srb|boot/.test(key) ? 'boat' : /brmg|bagger|radlader/.test(key) ? 'flatbed' : /lima|strom/.test(key) ? 'light' : 'box'
  return `<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true">${TRAILER_FRAME}${TRAILER_LOADS[load]}`
    + '<path class="brake-lights" d="M8.2 21.4h2M13.8 21.4h2"/></svg>'
}

/** Lichtschein links und rechts auf Blaulichtfahrten. Hubschrauber zeigen im Flug dort Rot und Grün, dazu hinten einen weißen Blitz. */
const BEACONS = '<i class="beacon"></i><i class="beacon"></i><i class="strobe"></i>'

/**
 * Hochgeladene Symbole drehen sich nicht mit, sie zeigen das Fahrzeug meist von der Seite.
 *
 * @param load Abrollbehälter, der sich mit dem Fahrzeug dreht
 */
export function vehicleIcon(icon: string | undefined, org: Org, load = ''): string {
  const url = uploadedIcon(icon)
  return url ? `<div class="org-${org} upright">${image(url)}${BEACONS}</div>`
    : `<div class="org-${org}">${topViewOf(icon)}${load}${BEACONS}</div>`
}
