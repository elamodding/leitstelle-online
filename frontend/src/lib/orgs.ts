import type { Org, Terrain } from './types'

interface OrgInfo {
  name: string
  /** Kurz für Spalten und Reiter. */
  short: string
  /** Farbe für Leinwände, dort gelten keine CSS-Variablen. Sie steht gleichlautend in `base.css`. */
  color: string
  /** Hilft bundesweit, ohne Entfernungsgrenze. */
  nationwide?: boolean
  mission: [one: string, many: string]
  vehicle: [one: string, many: string]
  /** Bezeichnungen für ehrenamtlich und hauptamtlich besetzte Wachen. */
  staffing?: { volunteer: string; professional: string }
}

/** Alle Organisationen an einer Stelle, in der Reihenfolge der Anzeige. Im Server steht dieselbe Liste in `Organization`. */
export const ORGS: Record<Org, OrgInfo> = {
  fire: { name: 'Feuerwehr', short: 'Feuerwehr', color: '#c92a2a', mission: ['Einsatz der Feuerwehr', 'Einsätze der Feuerwehr'], vehicle: ['Feuerwehrfahrzeug', 'Feuerwehrfahrzeuge'], staffing: { volunteer: 'Freiwillige Feuerwehr', professional: 'Berufsfeuerwehr' } },
  ems: { name: 'Rettungsdienst', short: 'Rettung', color: '#d9480f', mission: ['Einsatz im Rettungsdienst', 'Einsätze im Rettungsdienst'], vehicle: ['Rettungsfahrzeug', 'Rettungsfahrzeuge'], staffing: { volunteer: 'Ehrenamtlicher Rettungsdienst', professional: 'Hauptamtlicher Rettungsdienst' } },
  police: { name: 'Landespolizei', short: 'LaPo', color: '#1b7a3d', mission: ['Einsatz der Landespolizei', 'Einsätze der Landespolizei'], vehicle: ['Fahrzeug der Landespolizei', 'Fahrzeuge der Landespolizei'] },
  thw: { name: 'Katastrophenschutz', short: 'Kat', color: '#1864ab', nationwide: true, mission: ['Einsatz im Katastrophenschutz', 'Einsätze im Katastrophenschutz'], vehicle: ['Fahrzeug des Katastrophenschutzes', 'Fahrzeuge des Katastrophenschutzes'], staffing: { volunteer: 'Ehrenamtlicher Ortsverband', professional: 'Hauptamtlicher Ortsverband' } },
  water: { name: 'Wasserrettung', short: 'Wasser', color: '#0b7285', mission: ['Einsatz der Wasserrettung', 'Einsätze der Wasserrettung'], vehicle: ['Fahrzeug der Wasserrettung', 'Fahrzeuge der Wasserrettung'] },
  mountain: { name: 'Bergrettung', short: 'Berg', color: '#7f5539', mission: ['Einsatz der Bergrettung', 'Einsätze der Bergrettung'], vehicle: ['Fahrzeug der Bergrettung', 'Fahrzeuge der Bergrettung'] },
  sea: { name: 'Seenotrettung', short: 'See', color: '#1b3a6b', mission: ['Einsatz der Seenotrettung', 'Einsätze der Seenotrettung'], vehicle: ['Fahrzeug der Seenotrettung', 'Fahrzeuge der Seenotrettung'] },
  bundeswehr: { name: 'Bundeswehr', short: 'Bw', color: '#5c6239', nationwide: true, mission: ['Einsatz der Bundeswehr', 'Einsätze der Bundeswehr'], vehicle: ['Fahrzeug der Bundeswehr', 'Fahrzeuge der Bundeswehr'], staffing: { volunteer: 'Reservisten', professional: 'Aktive Soldaten' } },
  'federal-police': { name: 'Bundespolizei', short: 'BPOL', color: '#0f5132', mission: ['Einsatz der Bundespolizei', 'Einsätze der Bundespolizei'], vehicle: ['Fahrzeug der Bundespolizei', 'Fahrzeuge der Bundespolizei'] },
  customs: { name: 'Zoll', short: 'Zoll', color: '#7a6a1f', mission: ['Einsatz des Zolls', 'Einsätze des Zolls'], vehicle: ['Fahrzeug des Zolls', 'Fahrzeuge des Zolls'] },
  eod: { name: 'Kampfmittelräumdienst', short: 'KMRD', color: '#8a3b12', nationwide: true, mission: ['Einsatz des Kampfmittelräumdienstes', 'Einsätze des Kampfmittelräumdienstes'], vehicle: ['Fahrzeug des Kampfmittelräumdienstes', 'Fahrzeuge des Kampfmittelräumdienstes'] },
  towing: { name: 'Abschleppdienst', short: 'Abschl.', color: '#a86f00', mission: ['Einsatz des Abschleppdienstes', 'Einsätze des Abschleppdienstes'], vehicle: ['Fahrzeug des Abschleppdienstes', 'Fahrzeuge des Abschleppdienstes'] },
}

export const ORG_KEYS = Object.keys(ORGS) as Org[]
export const ORG_NAMES = Object.fromEntries(ORG_KEYS.map((key) => [key, ORGS[key].name])) as Record<Org, string>

/** Wo ein Gebäude stehen darf, das Gelände braucht. */
export const TERRAIN_HINTS: Record<Terrain, string> = {
  WATER: 'höchstens 10 km von einem See, Fluss oder Kanal entfernt',
  MOUNTAIN: 'höchstens 10 km von Bergen (ab 400 m Höhe) oder Felsen entfernt',
  COAST: 'höchstens 10 km von der Nord- oder Ostseeküste entfernt',
}
