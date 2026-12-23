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
}

/** Gebäude mit eigenem Zeichen, alle anderen tragen das ihrer Organisation. */
const BUILDING_PATHS: Record<string, string> = {
  hospital: '<path d="M7 4v16M17 4v16M7 12h10"/>',
  'station-doctor': '<path d="M12 4v16M5 8l14 8M19 8L5 16"/>',
  school: '<path d="M2.5 9.5 12 5l9.5 4.5L12 14z"/><path d="M6.5 11.8V16c1.5 1.6 3.3 2.4 5.5 2.4s4-.8 5.5-2.4v-4.2M21.5 9.5V15"/>',
  'station-air': '<path d="M12 4v5M4 4h16M9 9h5a5 5 0 0 1 5 5v1H9a3 3 0 0 1-3-3 3 3 0 0 1 3-3zM6 11 2.5 9M8 19h11M11 15v4M16 15v4"/>',
  'station-seg': '<path d="M3.5 19 12 5l8.5 14z"/><path d="M12 19v-5M9.5 16.5h5"/>',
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

/** Fahrzeug von oben, Front zeigt nach Norden, damit es sich in Fahrtrichtung drehen lässt. */
export const VEHICLE_SVG =
  '<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true"><path d="M8 5.5 12 1.5l4 4V21a1.5 1.5 0 0 1-1.5 1.5h-5A1.5 1.5 0 0 1 8 21z" fill="var(--org)" stroke="#fff" stroke-width="1.5" stroke-linejoin="round"/><path d="M9.8 8.5h4.4" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/></svg>'

/** Hubschrauber von oben, ebenfalls mit der Front nach Norden. */
export const HELICOPTER_SVG =
  '<svg viewBox="0 0 24 24" width="26" height="26" aria-hidden="true"><circle cx="12" cy="10" r="9.5" fill="#fff" fill-opacity=".55" stroke="#111" stroke-width=".6"/><path d="M12 3.5c2.6 0 4 2.4 4 5.5 0 3-1.2 5-2.7 5.6L13 21h2.2v2H8.8v-2H11l-.3-6.4C9.2 14 8 12 8 9c0-3.1 1.4-5.5 4-5.5z" fill="var(--org)" stroke="#fff" stroke-width=".9" stroke-linejoin="round"/><path d="M5.5 3.5l13 13M18.5 3.5l-13 13" stroke="#111" stroke-width="1.3" stroke-linecap="round"/></svg>'

/** Hochgeladene Symbole drehen sich nicht mit, sie zeigen das Fahrzeug meist von der Seite. */
export function vehicleIcon(icon: string | undefined, org: Org): string {
  const url = uploadedIcon(icon)
  return url ? `<div class="org-${org} upright">${image(url)}</div>` : `<div class="org-${org}">${icon === 'helicopter' ? HELICOPTER_SVG : VEHICLE_SVG}</div>`
}
