/** Datentypen der API. Gegenstück: die Java-Records im Backend. */
export type Org = 'fire' | 'ems' | 'police' | 'thw'

export interface Profile {
  id: number
  name: string
  role: string
  credits: number
  premiumCurrency: number
  gameSpeed: number
  settings: PlayerSettings
}

export interface PlayerSettings {
  /** Größte Fahrstrecke freier Fahrzeuge im Einsatzfenster. */
  maxDistanceKm: number
  /** Wie oben für Luftfahrzeuge, 0 = unbegrenzt. */
  maxAirDistanceKm: number
}

export interface BuildingType {
  id: number
  key: string
  name: string
  org: Org
  cost: number
  baseSlots: number
  icon: string
  capacity: { beds: number; cells: number; departments: string[] }
  extensions: BuildingExtension[]
}

/** Einmalig kaufbare Erweiterung. */
export interface BuildingExtension {
  key: string
  name: string
  cost: number
  slots: number
  beds: number
  cells: number
  departments: string[]
}

export interface VehicleType {
  id: number
  key: string
  name: string
  shortName: string
  org: Org
  minCrew: number
  maxCrew: number
  capabilities: { roles?: string[]; [key: string]: unknown }
  cost: number
  allowedBuildings: string[]
}

export interface Building {
  id: number
  typeId: number
  name: string
  place: string
  lat: number
  lon: number
  level: number
  slots: number
  /** Schlüssel der gekauften Erweiterungen. In slots, beds, cells und departments sind sie eingerechnet. */
  extensions: string[]
  beds: number
  cells: number
  departments: string[]
  /** Belegte Betten oder Zellen, einschließlich laufender Transporte dorthin. */
  occupied: number
}

/** Polyline aus [lon, lat] mit Millisekunden seit Abfahrt je Punkt. */
export interface Route {
  distance: number
  timeMs: number
  points: [number, number][]
  times: number[]
}

export interface Vehicle {
  id: number
  buildingId: number
  typeId: number
  callsign: string
  crew: number
  status: number
  missionId?: number
  route?: Route
  departAt?: string
  arriveAt?: string
  lat: number
  lon: number
  version: number
}

export interface RequirementStatus {
  category: string
  label: string
  required: number
  present: number
}

/** Eintrag im Einsatzverlauf. Ohne `author` stammt er vom Spiel (Eskalation, Nachforderung). */
export interface MissionReport {
  id: number
  author?: string
  text: string
  createdAt: string
}

export type PersonKind = 'PATIENT' | 'PRISONER'

/** Patient oder Gefangener. Bis READY an der Einsatzstelle, danach auf dem Weg oder untergebracht. */
export interface Person {
  id: number
  kind: PersonKind
  name: string
  department?: string
  needsDoctor: boolean
  needsTransport: boolean
  /** Funktion des Fahrzeugs, das die Person braucht, z. B. RTW. */
  role: string
  state: 'WAITING' | 'TREATING' | 'READY' | 'TRANSPORT' | 'HANDOVER' | 'ADMITTED' | 'DONE'
  treatmentMs: number
  remainingMs: number
  treatedUntil?: string
  vehicleId?: number
  buildingId?: number
}

export interface TransportDestination {
  buildingId: number
  name: string
  suitable: boolean
  free: number
  capacity: number
  /** Fehlt ohne Straßenverbindung. */
  seconds?: number
  meters?: number
}

export interface TransportOptions {
  person: Person
  credits: number
  creditsUnsuitable: number
  destinations: TransportDestination[]
}

export interface Mission {
  id: number
  version: number
  org: Org
  keyword: string
  previousKeyword?: string
  description: string
  address: string
  lat: number
  lon: number
  credits: number
  durationSeconds: number
  workRemainingMs: number
  workEndsAt?: string
  createdAt: string
  vehiclesEnroute: number
  vehiclesOnSite: number
  personnelOnSite: Partial<Record<Org, number>>
  requirements: RequirementStatus[]
  withEnroute: RequirementStatus[]
  /** Je Anforderung (gleiche Reihenfolge) die Fahrzeugtypen, die etwas dazu beitragen. */
  helpfulTypes: number[][]
  /** Patienten und Gefangene, auch bereits abtransportierte. */
  persons: Person[]
  /** Verlauf, neueste zuerst. */
  reports: MissionReport[]
}

export interface RadioMessage {
  id: number
  vehicleId: number
  missionId?: number
  status: number
  text: string
  createdAt: string
  /** Erledigter Sprechwunsch. */
  handled: boolean
}

export interface Snapshot {
  serverTime: string
  me: Profile
  buildingTypes: BuildingType[]
  vehicleTypes: VehicleType[]
  buildings: Building[]
  vehicles: Vehicle[]
  missions: Mission[]
  radio: RadioMessage[]
  limits: { maxBase: number; maxPerBuilding: number }
}

export interface TravelTime {
  vehicleId: number
  seconds: number
  meters: number
}

export interface Transaction {
  id: number
  amount: number
  balanceAfter: number
  reason: string
  createdAt: string
}

export interface Place {
  name: string
  kind: string
  postcode: string
  lat: number
  lon: number
}

export interface PublicConfig {
  version: string
  registrationOpen: boolean
  maintenance: boolean
}

export type LiveEvent =
  | { type: 'mission.created' | 'mission.updated'; at: string; data: Mission }
  | { type: 'mission.finished'; at: string; data: { id: number; success: boolean; credits: number } }
  | { type: 'vehicle.status' | 'vehicle.route'; at: string; data: Vehicle }
  | { type: 'building.updated'; at: string; data: Building }
  | { type: 'radio.message'; at: string; data: RadioMessage }
  | { type: 'credits.changed'; at: string; data: { transactionId: number; credits: number; amount: number; reason: string } }
  | { type: 'me.updated'; at: string; data: Profile }
  | { type: 'maintenance'; at: string; data: { enabled: boolean } }
