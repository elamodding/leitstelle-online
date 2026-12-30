/** Antworten des Spiels, siehe `docs/api.md`, Abschnitt „Stream Deck“. */
export interface View {
  mission?: number
  keyword?: string
  selected: number
  missing: number
  open: number
  lacking: number
  muted: boolean
  volume: number
}
export interface VehicleState {
  id: number
  callsign: string
  type: string
  org: string
  status: number
}
export interface GameState {
  player: string
  credits: number
  browser: boolean
  view?: View | null
  calls: number
  crewCall: boolean
  requests: number
  mail: number
  /** Organisation → Status → Zahl der Fahrzeuge */
  fms: Record<string, Record<string, number>>
  vehicles: VehicleState[]
}
export interface Options {
  presets: { id: number; name: string; color?: string; folder?: string; hotkey?: number }[]
  vehicles: { id: number; callsign: string; type: string; org: string; station: string }[]
}

/** Was der Spieler je Taste eingestellt hat. */
export type KeySettings = {
  mode?: string
  preset?: string
  presetName?: string
  presetColor?: string
  vehicle?: string
  vehicleName?: string
  org?: string
  status?: string
  window?: string
}

export type Link =
  | { kind: 'new' }
  /** Der Schlüssel gilt nicht mehr, etwa nach einem neuen Passwort. */
  | { kind: 'ended' }
  | { kind: 'waiting' }
  | { kind: 'offline'; text: string }
  | { kind: 'ready'; state: GameState }

/** Fenster des Spiels, die eine Taste öffnen kann. Der Schlüssel steht auch in `frontend/src/deck.ts`. */
export const WINDOWS: Record<string, { label: string; icon: string }> = {
  possible: { label: 'Mögliche Einsätze', icon: 'target' },
  plans: { label: 'Aufträge', icon: 'calendar' },
  patrols: { label: 'Streifen und Übungen', icon: 'flag' },
  aao: { label: 'AAO', icon: 'list' },
  staffing: { label: 'Wachen', icon: 'station' },
  centers: { label: 'Leitstellen', icon: 'radio' },
  clinics: { label: 'Kliniken', icon: 'station' },
  bank: { label: 'Bank', icon: 'coins' },
  statistics: { label: 'Statistik', icon: 'chart' },
  quests: { label: 'Missionen', icon: 'target' },
  rewards: { label: 'Boni', icon: 'calendar' },
  boosters: { label: 'Booster', icon: 'bolt' },
  alliance: { label: 'Verbund', icon: 'people' },
  inbox: { label: 'Postfach', icon: 'mail' },
  friends: { label: 'Freunde', icon: 'people' },
  online: { label: 'Wer ist online?', icon: 'people' },
  help: { label: 'Hilfe und Neues', icon: 'help' },
  settings: { label: 'Einstellungen', icon: 'sliders' },
}
export const ORGS: Record<string, string> = {
  fire: 'Feuerwehr',
  ems: 'Rettungsdienst',
  police: 'Landespolizei',
  thw: 'Katastrophenschutz',
  water: 'Wasserrettung',
  mountain: 'Bergrettung',
  sea: 'Seenotrettung',
  bundeswehr: 'Bundeswehr',
  'federal-police': 'Bundespolizei',
  customs: 'Zoll',
  eod: 'Kampfmittelräumdienst',
  towing: 'Abschleppdienst',
}
/** Auswahl für „Fahrzeuge zählen“: welche Status zusammengehören. */
export const FLEET: Record<string, { label: string; status: number[]; color: string }> = {
  free: { label: 'frei', status: [1, 2], color: '#2f9e44' },
  enroute: { label: 'auf Anfahrt', status: [3], color: '#f2c80f' },
  scene: { label: 'am Einsatz', status: [4], color: '#f08c00' },
  request: { label: 'mit Sprechwunsch', status: [5], color: '#e3121b' },
  out: { label: 'außer Dienst', status: [6], color: '#8b9096' },
}
export const FMS: Record<number, string> = { 1: '#2f9e44', 2: '#2f9e44', 3: '#f2c80f', 4: '#f08c00', 5: '#e3121b', 6: '#8b9096', 7: '#1c7ed6', 8: '#1c7ed6' }
