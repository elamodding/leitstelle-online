/** Datentypen der Admin-API. Gegenstück: die Java-Records im Paket `admin`. */
import type {
  Building, BuildingType, Member, Mission, Org, Rank, Route, Training, Transaction, Vehicle, VehicleRole, VehicleType,
} from '@/lib/types'

export type Role = 'PLAYER' | 'SUPPORT' | 'CONTENT_EDITOR' | 'MODERATOR' | 'ADMIN' | 'OWNER'

export type Permission =
  | 'DASHBOARD' | 'LIVE_VIEW' | 'LIVE_CONTROL' | 'PLAYERS_VIEW' | 'PLAYERS_EDIT' | 'PLAYERS_MONEY' | 'PLAYERS_ACCOUNT'
  | 'PLAYERS_LOGIN' | 'PLAYERS_DELETE' | 'BULK' | 'ALLIANCES' | 'CONTENT' | 'AUDIT'

export interface AdminSession {
  id: number
  name: string
  role: Role
  /** Eine Authenticator-App ist eingerichtet. */
  enrolled: boolean
  /** Der zweite Faktor ist für diese Sitzung bestätigt. */
  verified: boolean
  permissions: Permission[]
}

export interface TemplateRef {
  key: string
  keyword: string
  org: Org
  major: boolean
  credits: number
}

/** Kataloge für Auswahlfelder. */
export interface Choices {
  buildingTypes: BuildingType[]
  vehicleTypes: VehicleType[]
  roles: VehicleRole[]
  trainings: Training[]
  templates: TemplateRef[]
}

export interface Named {
  id: number
  name: string
}

export interface LiveMission {
  id: number
  version: number
  userId: number
  owner: string
  allianceId?: number
  allianceTag?: string
  major: boolean
  special?: 'ADMIN' | 'EVENT' | 'TEST'
  org: Org
  keyword: string
  address: string
  lat: number
  lon: number
  credits: number
  working: boolean
  enroute: number
  onSite: number
  createdAt: string
}

export interface LiveVehicle {
  id: number
  version: number
  userId: number
  owner: string
  allianceId?: number
  callsign: string
  typeId: number
  status: number
  missionId?: number
  route?: Route
  departAt?: string
  arriveAt?: string
  lat: number
  lon: number
}

export interface Situation {
  serverTime: string
  missions: LiveMission[]
  vehicles: LiveVehicle[]
}

export type AdminEvent =
  | { type: 'mission'; at: string; data: LiveMission }
  | { type: 'mission.removed'; at: string; data: { id: number } }
  | { type: 'vehicle'; at: string; data: LiveVehicle }
  | { type: 'catalog.changed' | 'maintenance'; at: string; data: unknown }

export type Requirement =
  | { type: 'vehicle'; role: string; count: number }
  | { type: 'personnel'; org: Org; count: number }
  | { type: 'capability'; key: string; label: string; amount: number }
  | { type: 'training'; key: string; count: number }

export interface MissionDetail {
  mission: Mission
  requirements: Requirement[]
  escalatesTo?: string
  vehicles: Vehicle[]
}

export interface Position {
  lat: number
  lon: number
}

/** Einsatz im Format der Vorlagen, Felder siehe seed/schema/mission-templates.schema.json. */
export interface PersonGroup {
  min: number
  max: number
  probability: number
  role?: string
  departments?: string[]
  doctorProbability?: number
  transportProbability?: number
  treatmentSeconds: number
}

export interface MissionContent {
  key?: string
  keyword: string
  org: Org
  description: string
  requirements: Requirement[]
  durationSeconds: number
  credits: number
  unlock?: { buildings?: Record<string, number>; vehicles?: number }
  locationTypes?: ('ADDRESS' | 'ROAD')[]
  weight?: number
  season?: string
  major?: boolean
  escalations?: { template: string; probability: number; afterSeconds: number }[]
  reinforcements?: { probability: number; text: string; requirements: Requirement[]; credits: number }[]
  patients?: PersonGroup
  prisoners?: PersonGroup
}

export interface DeployRequest {
  audience: 'PLAYER' | 'ALLIANCE' | 'REGION' | 'ALL'
  audienceId?: number
  region?: Position[]
  place: 'POINT' | 'AREA' | 'STATION'
  point?: Position
  area?: Position[]
  template?: string
  custom?: MissionContent
  count: number
  bonus: number
  special: 'ADMIN' | 'EVENT'
  notice?: string
  activeOnly: boolean
  at?: string
}

export interface Deployment {
  id: number
  title: string
  /** Name des Spielers oder Verbunds, fehlt bei Region und allen Spielern. */
  target?: string
  createdBy?: string
  runAt: string
  state: 'PLANNED' | 'STARTED' | 'CANCELLED' | 'FAILED'
  error?: string
  request: DeployRequest
  items: number
  done: number
  failed: number
}

export interface PlayerRow {
  id: number
  name: string
  email: string
  role: Role
  credits: number
  alliance?: string
  buildings: number
  vehicles: number
  createdAt: string
  lastSeen?: string
  bannedUntil?: string
}

export interface Account {
  id: number
  name: string
  email: string
  role: Role
  credits: number
  premiumCurrency: number
  premiumUntil?: string
  createdAt: string
  lastSeen?: string
  bannedUntil?: string
  banReason?: string
  mutedUntil?: string
  notes: string
  secondFactor: boolean
}

/** Vom Team gesetzte Einschränkungen und Notizen eines Kontos. */
export type Restrictions = Pick<Account, 'bannedUntil' | 'banReason' | 'mutedUntil' | 'premiumUntil' | 'notes'>

export interface PlayerDetail {
  account: Account
  alliance?: { id: number; name: string; tag: string; rank: Rank }
  buildings: Building[]
  vehicles: Vehicle[]
  personnel: Member[]
  missions: Mission[]
  transactions: Transaction[]
  logins: { kind: 'REGISTER' | 'LOGIN' | 'FAILED' | 'ADMIN'; ip: string; userAgent: string; createdAt: string }[]
  related: { id: number; name: string; bannedUntil?: string; ips: string[] }[]
}

export interface AllianceRow {
  id: number
  name: string
  tag: string
  leader?: string
  members: number
  activeMembers: number
  treasury: number
  taxPercent: number
  openMissions: number
  createdAt: string
}

export interface AllianceDetail {
  id: number
  name: string
  tag: string
  description: string
  rules: string
  notice: string
  treasury: number
  taxPercent: number
  createdAt: string
  members: { id: number; name: string; rank: Rank; joinedAt: string; lastSeen?: string }[]
  buildings: Building[]
  transactions: { id: number; amount: number; reason: string; member?: string; createdAt: string }[]
}

export interface DashboardData {
  tiles: {
    online: number
    players: number
    registeredToday: number
    registeredWeek: number
    openMissions: number
    alarmsPerMinute: number
    alliances: number
    openReports: number
    creditsTotal: number
  }
  samples: { at: string; online: number; openMissions: number; creditsTotal: number }[]
  missionsPerHour: { at: string; missions: number }[]
  heat: [number, number][]
  system: {
    version: string
    startedAt: string
    cpu: number
    memoryUsed: number
    memoryTotal: number
    heapUsed: number
    heapMax: number
    dbActive: number
    dbMax: number
    webSockets: number
    jobsOverdue: number
    routingMs?: number
    requests: number
    errors: number
  }
}

export interface AuditEntry {
  id: number
  adminId?: number
  adminName: string
  action: string
  targetType: string
  targetId?: string
  targetName?: string
  reason?: string
  before?: unknown
  after?: unknown
  ip?: string
  createdAt: string
}

export interface Team {
  permissions: { key: Permission; label: string }[]
  roles: Partial<Record<Role, Permission[]>>
  members: { id: number; name: string; role: Role; secondFactor: boolean; lastSeen?: string }[]
}

export interface BulkRequest {
  action: 'CREDITS' | 'TRAINING' | 'MESSAGE'
  allianceId?: number
  amount?: number
  training?: string
  title?: string
  text: string
}

export interface BulkOverview {
  id: number
  createdBy?: string
  request: BulkRequest
  done: number
  skipped: number
  total: number
  createdAt: string
  finishedAt?: string
}

export type ContentKind = 'mission-templates' | 'vehicle-types' | 'building-types' | 'trainings'

/** Eintrag im Format der Seed-Dateien, Aufbau siehe seed/schema. */
export type ContentData = { key: string } & Record<string, unknown>

export interface ContentItem {
  key: string
  active: boolean
  /** So oft kommt der Inhalt im Spiel gerade vor. */
  used: number
  data: ContentData
}

export interface ContentVersion {
  id: number
  adminName: string
  createdAt: string
  active: boolean
  data: ContentData
}
