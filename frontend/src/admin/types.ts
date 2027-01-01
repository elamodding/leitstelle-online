import type { ApplicationAnswer, ApplicationPost, ApplicationQuestion, ApplicationState, PopupQuestion, TicketCategory, TicketPriority, TicketState } from '@/lib/types'
import type { DonationPage } from '@/donation/types'
import type { PageKey } from './pages'
/** Datentypen der Admin-API. Gegenstück: die Java-Records im Paket `admin`. */
import type { OwnMissionEntry, Medal, Booster, Quest, QuestBonus, QuestPeriod, CreatorPlan, Gift, SpecialReward,
  Article, Building, BuildingType, GameEvent, Member, Mission, Org, PlayerRank, AllianceImageKind, AllianceLook, Rank, Route, Speaker, Training, Transaction, Vehicle, VehicleRole, EquipmentType, VehicleType,
  GalleryEntry, SoundGalleryEntry, ImageKind, LoginProvider,
  GlobalPlan, HolidayKey,
  StagingArea, StagingGuest, WeatherKind,
} from '@/lib/types'
import type { CALLSIGN_GROUPS } from './content-labels'

/** Von unten nach oben wie in Role.java. */
export type Role =
  | 'PLAYER' | 'DESIGNER' | 'CONTENT_EDITOR' | 'CONTENT_LEAD' | 'EVENT_MANAGER' | 'COMMUNITY_MANAGER'
  | 'TRIAL_SUPPORT' | 'SUPPORT' | 'SENIOR_SUPPORT' | 'HEAD_SUPPORT' | 'TRIAL_MODERATOR' | 'MODERATOR' | 'SENIOR_MODERATOR' | 'HEAD_MODERATOR' | 'DEVELOPER' | 'ADMIN'
  | 'HEAD_ADMIN' | 'DEPUTY_OWNER' | 'OWNER'

export interface StaffRole {
  role: Role
  name: string
  color: string
  /** Bereich des Teams. */
  area: string
}

/** Rangliste zum Bearbeiten, neue Ränge haben noch keine Nummer. */
export type RankDraft = Omit<PlayerRank, 'id'> & { id?: number }

export interface RankOverview {
  ranks: PlayerRank[]
  /** Zahl der Spieler je Rang. */
  players: Record<string, number>
}

/** Wie `Permission` auf dem Server. Das erste Recht eines Bereichs erlaubt nur das Ansehen. */
export type Permission =
  | 'DASHBOARD' | 'STATISTICS' | 'AUDIT' | 'LIVE_VIEW' | 'LIVE_CREATE' | 'LIVE_CONTROL'
  | 'LIVE_FINISH' | 'LIVE_VEHICLES' | 'LIVE_STAGING' | 'PLAYERS_VIEW' | 'PLAYERS_MESSAGE' | 'PLAYERS_ACCOUNT'
  | 'PLAYERS_EDIT' | 'PLAYERS_MONEY' | 'PLAYERS_RANK' | 'PLAYERS_LOGIN' | 'PLAYERS_DELETE' | 'BULK'
  | 'ALLIANCES' | 'ALLIANCES_EDIT' | 'ALLIANCES_MEMBERS' | 'ALLIANCES_MONEY' | 'ALLIANCES_DELETE' | 'MODERATION'
  | 'MODERATION_REPORTS' | 'MODERATION_REVIEW' | 'MODERATION_WORDS' | 'TICKETS' | 'TICKETS_ANSWER' | 'TICKETS_TEMPLATES'
  | 'APPLICATIONS' | 'APPLICATIONS_DECIDE' | 'APPLICATIONS_FORM' | 'COMMUNICATION' | 'COMMUNICATION_ANNOUNCE' | 'COMMUNICATION_MESSAGES'
  | 'COMMUNICATION_NEWS' | 'COMMUNICATION_NEWSLETTER' | 'COMMUNICATION_FORUM' | 'COMMUNICATION_WIKI' | 'CONTENT' | 'CONTENT_EDIT'
  | 'CONTENT_TEXTS' | 'CONTENT_VIDEOS' | 'CONTENT_SCHOOLS' | 'EVENTS' | 'EVENTS_EDIT' | 'ECONOMY'
  | 'ECONOMY_EDIT' | 'RANKS_EDIT' | 'BOOSTERS' | 'BOOSTERS_GIVE' | 'BOOSTERS_EDIT' | 'CREATORS'
  | 'CREATORS_EDIT' | 'SECURITY' | 'SECURITY_BLOCK' | 'SYSTEM' | 'SYSTEM_SETTINGS' | 'SYSTEM_MAINTENANCE'
  | 'SYSTEM_JOBS' | 'SYSTEM_BACKUP'

export interface AdminSession {
  id: number
  name: string
  role: Role
  /** Eine Authenticator-App ist eingerichtet. */
  enrolled: boolean
  /** Der zweite Faktor ist für diese Sitzung bestätigt. */
  verified: boolean
  permissions: Permission[]
  /** Teamränge mit ihren Namen, von unten nach oben. */
  staffRanks: StaffRole[]
  /** Ränge der Spieler, vom niedrigsten zum höchsten. */
  ranks: PlayerRank[]
  /** So viele Tage lässt sich ein Gerät merken, 0 = gar nicht. */
  deviceDays: number
}

export interface AdminDevice { id: number; userAgent: string; ip: string; createdAt: string; lastUsedAt: string; expiresAt: string; current: boolean }

export interface TemplateRef {
  key: string
  keyword: string
  org: Org
  major: boolean
  credits: number
  /** Hat ein Meldebild für den Notruf. */
  call: boolean
}

/** Kataloge für Auswahlfelder. */
export interface Choices {
  buildingTypes: BuildingType[]
  vehicleTypes: VehicleType[]
  equipmentTypes: EquipmentType[]
  roles: VehicleRole[]
  trainings: Training[]
  templates: TemplateRef[]
  /** Umfang einer globalen Großschadenslage, der zu den gerade aktiven Spielern passt. */
  globalScale: number
  /** So viele Stunden vor Beginn öffnet der globale Bereitstellungsraum, 0 = erst mit dem Beginn. */
  globalStagingHours: number
  /** So viel Prozent mehr Ladefläche bringt jede Stufe im Feuerwehrtechnischen Zentrum. */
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
  global: boolean
  special?: 'ADMIN' | 'EVENT' | 'TEST' | 'ALLIANCE_EVENT' | 'HIDDEN'
  org: Org
  keyword: string
  address: string
  lat: number
  lon: number
  credits: number
  working: boolean
  /** Arbeit fertig, es warten noch Personen. */
  done: boolean
  enroute: number
  onSite: number
  createdAt: string
}

export interface LiveVehicle {
  /** Bringt Leute zu einem Lehrgang, wartet dort oder fährt sie heim. */
  schoolTrip?: boolean
  /** Steht in einem Bereitstellungsraum oder kehrt dorthin zurück. */
  stagingId?: number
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
  /** Vom Team erzeugt, ohne dass Spieler es sehen. */
  disguised: boolean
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

/** Teile des Formulars für einen Einsatz. */
export type MissionSection = 'SITUATION' | 'NEEDS' | 'PERSONS' | 'COURSE' | 'CALL' | 'ORIGIN'

export interface MissionContent {
  key?: string
  keyword: string
  org: Org
  description: string
  requirements: Requirement[]
  durationSeconds: number
  credits: number
  unlock?: { buildings?: Record<string, number>; anyBuildings?: string[]; vehicles?: number; extensions?: string[] }
  /** Schlüssel aus lib/places.ts. */
  locationTypes?: string[]
  weight?: number
  season?: string
  major?: boolean
  escalations?: { template: string; probability: number; afterSeconds: number }[]
  reinforcements?: { probability: number; text: string; requirements: Requirement[]; credits: number }[]
  patients?: PersonGroup
  prisoners?: PersonGroup
  call?: CallScript
  weather?: WeatherKind[]
  procedure?: 'CLOSURE' | 'SEARCH' | 'BOMB' | 'CHASE' | 'GUARD'
  /** Nur bei Großlagen: Gebiet, in dem sie immer liegen. */
  site?: { name: string; lat: number; lon: number; km: number }
  extras?: ('TOW' | 'PSNV' | 'CARE' | 'BREATHING')[]
}

/** Was der Anrufer sagt. Ohne diese Angaben entsteht der Einsatz nie als Notruf. */
export interface CallScript {
  opening: string
  caller: string
  what: string
  count: string
  injuries?: string
  /** Ähnliche Vorlagen, die beim Einstufen als falsche Antworten erscheinen. */
  similar?: string[]
}

export interface DeployRequest {
  /** Als Notruf, den der Spieler erst abfragen muss. */
  asCall: boolean
  /** GLOBAL: ein einziger Einsatz, an dem alle gemeinsam arbeiten. */
  audience: 'PLAYER' | 'PLAYERS' | 'ALLIANCE' | 'REGION' | 'ALL' | 'GLOBAL'
  /** Nur bei GLOBAL: die Vorlage mal so viel, 0 = passend zu den aktiven Spielern. */
  scale: number
  audienceId?: number
  /** Nur bei PLAYERS. */
  audienceIds?: number[]
  /** Statt Vorlage: zufällige, verschiedene Einsätze, die beim jeweiligen Spieler entstehen können. */
  random?: boolean
  region?: Position[]
  place: 'POINT' | 'AREA' | 'STATION'
  point?: Position
  area?: Position[]
  template?: string
  custom?: MissionContent
  count: number
  bonus: number
  /** `HIDDEN`: getarnt, für Spieler ein gewöhnlicher Einsatz. */
  special: 'ADMIN' | 'EVENT' | 'HIDDEN'
  notice?: string
  activeOnly: boolean
  at?: string
  /** Nur bei GLOBAL: hier entsteht ein neuer Bereitstellungsraum für alle. */
  staging?: Position
  /** Nur bei GLOBAL: stattdessen dieser vorhandene. */
  stagingId?: number
}

/** Globaler Bereitstellungsraum mit seinen geplanten Lagen und allen Fahrzeugen. */
export interface GlobalArea {
  area: StagingArea
  planned: { id: number; title: string; startsAt: string }[]
  vehicles: StagingGuest[]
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
  email?: string
  role: Role
  credits: number
  /** Social-Media-Account: unbegrenzt Geld, kein Verbund, keine Statistik. */
  social: boolean
  rankPoints: number
  alliance?: string
  buildings: number
  vehicles: number
  createdAt: string
  lastSeen?: string
  bannedUntil?: string
  online: boolean
}

export interface Account {
  id: number
  name: string
  email?: string
  role: Role
  credits: number
  /** Social-Media-Account: unbegrenzt Geld, kein Verbund, keine Statistik. */
  social: boolean
  rankPoints: number
  createdAt: string
  lastSeen?: string
  bannedUntil?: string
  banReason?: string
  mutedUntil?: string
  notes: string
  secondFactor: boolean
  emailVerified: boolean
  password: boolean
  logins: LoginProvider[]
}

/** Vom Team gesetzte Einschränkungen und Notizen eines Kontos. */
export type Restrictions = Pick<Account, 'bannedUntil' | 'banReason' | 'mutedUntil' | 'notes'>

export interface PlayerDetail {
  account: Account
  alliance?: { id: number; name: string; tag: string; rank: Rank }
  buildings: Building[]
  vehicles: Vehicle[]
  personnel: Member[]
  missions: Mission[]
  transactions: Transaction[]
  logins: { kind: LoginKind; ip: string; userAgent: string; createdAt: string }[]
  related: { id: number; name: string; bannedUntil?: string; ips: string[] }[]
  warnings: Warning[]
  online: boolean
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

export interface AllianceDetail extends AllianceLook {
  id: number
  name: string
  tag: string
  description: string
  rules: string
  notice: string
  treasury: number
  taxPercent: number
  createdAt: string
  ranks: Rank[]
  welcome: string
  applications: boolean
  members: { id: number; name: string; rank: Rank; joinedAt: string; lastSeen?: string }[]
  buildings: Building[]
  transactions: { id: number; amount: number; reason: string; member?: string; createdAt: string }[]
}

/** Etwas, das jemand erledigen sollte. `badge`: Die Zahl steht auch in der Navigation. */
export interface AdminTask {
  key: string
  page: PageKey
  entry?: string
  label: string
  count: number
  level: 'INFO' | 'WARN' | 'URGENT'
  note?: string
  badge: boolean
}
export interface AdminOverview {
  tasks: AdminTask[]
  dates: { kind: 'EVENT' | 'DEPLOYMENT' | 'ALLIANCE_EVENT' | 'UPDATE' | 'MAINTENANCE'; title: string; note: string; at: string; until?: string; page: PageKey }[]
  today: { key: string; label: string; value: number; yesterday?: number }[]
  online: { id: number; name: string; rankPoints: number; alliance?: string }[]
}
export interface SearchHit { kind: 'PLAYER' | 'ALLIANCE' | 'TICKET' | 'SETTING'; page: PageKey; entry: string; label: string; note: string }
export type PlayerFilter = 'ALL' | 'ONLINE' | 'ACTIVE' | 'AWAY' | 'NEW' | 'TEAM' | 'BANNED' | 'MUTED' | 'WARNED' | 'SOCIAL' | 'LONELY' | 'EMPTY' | 'UNCONFIRMED'
export type PlayerSort = 'SEEN' | 'NAME' | 'CREATED' | 'CREDITS' | 'RANK' | 'BUILDINGS' | 'VEHICLES' | 'ALLIANCE' | 'NUMBER'
/** Summen in Credits, beide positiv. */
export interface PlayerBalance {
  spans: { days: number; income: number; expense: number }[]
  /** Herkunft und Verwendung der letzten 30 Tage. */
  parts: { label: string; income: number; expense: number; count: number }[]
}
export type AllianceFilter = 'ALL' | 'ACTIVE' | 'ASLEEP' | 'ALONE' | 'BUSY' | 'NEW'
export type AllianceSort = 'MEMBERS' | 'NAME' | 'TAG' | 'ACTIVE' | 'TREASURY' | 'TAX' | 'MISSIONS' | 'CREATED'
export interface AllianceSearch { q: string; page: number; filter: AllianceFilter; sort: AllianceSort; ascending: boolean }
export interface PlayerSearch { q: string; page: number; filter: PlayerFilter; sort: PlayerSort; ascending: boolean }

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
    openTickets: number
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

/** `needs`: Recht zum Ansehen, das dazugehört. */
export interface PermissionInfo { key: Permission; area: string; needs?: Permission; label: string; hint: string }

export interface Team {
  permissions: PermissionInfo[]
  roles: Partial<Record<Role, Permission[]>>
  members: { id: number; name: string; role: Role; secondFactor: boolean; lastSeen?: string; devices: number }[]
  ranks: StaffRole[]
}

export interface BulkRequest {
  action: 'CREDITS' | 'TRAINING' | 'MESSAGE' | 'MISSIONS' | 'VEHICLES'
  allianceId?: number
  amount?: number
  training?: string
  title?: string
  text: string
  rankFrom?: number
  rankTo?: number
  userIds?: number[]
  /** Nur bei Einsätzen: mit voller Vergütung beenden. */
  reward?: boolean
  /** Mit `reward`: nur Einsätze in Bearbeitung werden vergütet. */
  handled?: boolean
  /** Großlagen und globale Lagen blieben offen, so nach einem Update. */
  keepMajor?: boolean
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

export type ContentKind = 'mission-templates' | 'vehicle-types' | 'equipment-types' | 'building-types' | 'trainings'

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


export interface Setting {
  group: string
  key: string
  label: string
  kind: 'INTEGER' | 'DECIMAL' | 'FACTOR' | 'BOOLEAN' | 'CHOICE'
  min: number
  max: number
  value: number | boolean
  /** Vorgabe des Spiels. */
  standard: number | boolean
  /** Nur bei CHOICE, die Nummer ist der Wert. */
  options: string[]
}

/** Geänderte Einstellungen, Schlüssel → neuer Wert. */
export type SettingValues = Record<string, number | boolean>

export interface Economy {
  settings: Setting[]
  income: { rankId: number; label: string; players: number; credits: number; activeHours: number; creditsPerHour: number }[]
  templates: { key: string; keyword: string; created: number; done: number; expired: number; handled: number }[]
}

export interface BoosterOverview {
  enabled: boolean
  active: Booster[]
  /** Nicht eingesetzte Booster aller Spieler. */
  stock: number
  specials: { reward: SpecialReward; claims: number }[]
}

/** Was die Verwaltung an einer globalen Schule festlegt. `type`: Schlüssel des Gebäudetyps. */
export interface GlobalSchoolDraft extends Position {
  type: string
  name: string
  active: boolean
  plans: GlobalPlan[]
}

export interface QuestTrack {
  /** So viele bekommt jeder Spieler. */
  count: number
  bonus: QuestBonus
  quests: Quest[]
}
/** `from` und `to`: Monat und Tag wie 1231, bei beweglichen Feiertagen Tage vor (negativ) oder nach Ostern. */
export interface HolidayPlan {
  enabled: boolean
  from: number
  to: number
  decoration: boolean
  falling: boolean
  catchSeconds: number
  /** So viel Prozent der neuen Einsätze gehören zum Feiertag, 0 = keine. */
  missionPercent: number
  quests: QuestTrack
}
export interface HolidayRow {
  key: HolidayKey
  name: string
  movable: boolean
  plan: HolidayPlan
  /** Weicht vom Auslieferungszustand ab. */
  changed: boolean
  start: string
  end: string
  stats?: { players: number; quests: number; done: number; claimed: number }
  /** Einsätze, die an diesem Feiertag entstehen können. */
  missions: { key: string; keyword: string; org: Org }[]
}
export interface HolidayOverview {
  questsEnabled: boolean
  active?: HolidayKey
  holidays: HolidayRow[]
}
export type QuestPlan = Record<'daily' | 'weekly' | 'monthly', QuestTrack>
export interface QuestAdminOverview {
  enabled: boolean
  plan: QuestPlan
  stats: { period: QuestPeriod; players: number; quests: number; done: number; claimed: number }[]
}

export interface MilestoneStage {
  count: number
  credits: number
  boosters: Gift[]
}

export interface MilestoneTrack {
  /** Platzhalter in beiden Texten: {anzahl} */
  title: string
  text: string
  stages: MilestoneStage[]
}

export interface MilestonePlan {
  /** So viele Tage lässt sich die Belohnung abholen. */
  days: number
  discord: boolean
  online: MilestoneTrack
  players: MilestoneTrack
}

export interface MilestoneOverview {
  enabled: boolean
  online: number
  players: number
  plan: MilestonePlan
  /** `skipped`: zusammen mit einem höheren erreicht, deshalb ohne Belohnung. */
  reached: { id: number; kind: 'ONLINE' | 'PLAYERS'; count: number; reachedAt: string; skipped: boolean; rewardId?: number; claims: number }[]
}

export interface CreatorAdminCode {
  id: number
  code: string
  userId: number
  owner: string
  active: boolean
  note: string
  plan: CreatorPlan
  createdAt: string
  registrations: number
}
export interface CreatorOverview {
  enabled: boolean
  /** Vorlage für neue Codes. */
  plan: CreatorPlan
  codes: CreatorAdminCode[]
  /** Adresse des Spiels, fehlt, solange der Server sie nicht kennt. */
  address?: string
}
export interface CreatorPlayer {
  id: number
  name: string
  late: boolean
  /** Schon einmal aus demselben Netz angemeldet wie der Creator oder ein anderer mit diesem Code. */
  shared: boolean
  createdAt: string
}

/** Ohne `userId` und `allianceId` bekommen ihn alle Spieler. */
export interface BoosterGrant {
  userId?: number
  allianceId?: number
  booster: Gift
  count: number
  reason: string
}

export interface EventRow {
  event: GameEvent
  players: number
  claimed: number
}

export interface EventTemplate {
  key: string
  keyword: string
  org: Org
  season?: string
}

export type EventDraft = Omit<GameEvent, 'id'>

export interface Warning {
  id: number
  adminName: string
  reason: string
  createdAt: string
}

export interface Subject {
  id: number
  name: string
  role: Role
  warnings: number
  mutedUntil?: string
  bannedUntil?: string
}

export interface Reporter {
  id: number
  name: string
  reason?: string
  at: string
}

export interface MessageCase {
  messageId: number
  subject: Subject
  alliance?: string
  reporters: Reporter[]
  context: {
    id: number
    author: string
    recipient?: string
    text: string
    createdAt: string
    deleted: boolean
    reported: boolean
  }[]
}

/** Gemeldeter Beitrag im Forum. `subject` fehlt, wenn jemand ohne Spielkonto auf Discord geschrieben hat. */
export interface PostCase { postId: number; topicId: number; title: string; board: string; subject: Subject | null; author: string | null; text: string; at: string; reporters: Reporter[] }

/** Verwaltung des Forums, siehe ForumAdminController. */
/** `server`: hat auf Discord ein eigenes Emoji des Servers. */
export interface ForumTagDraft { id: number | null; name: string; emoji: string; team: boolean; server: boolean }
export interface ForumDraft { name: string; description: string; teamOnly: boolean; synced: boolean; channel: string; tags: ForumTagDraft[]; tagRequired: boolean }
/** `tags` fehlt, wenn sich daran nichts geändert hat. `tagsBefore`: was beim Öffnen da war, sonst ginge verloren, was inzwischen auf Discord dazukam. */
export type ForumBody = Omit<ForumDraft, 'tags' | 'tagRequired'> & { tags?: ForumTagDraft[]; tagRequired?: boolean; tagsBefore?: ForumTagDraft[] }
export interface ForumBoardAdmin { id: number; name: string; description: string; teamOnly: boolean; synced: boolean; channel: string | null; error: string | null; topics: number; posts: number; waiting: number; tags: (ForumTagDraft & { id: number })[]; tagRequired: boolean }
export interface SubsiteState {
  key: string; typed: string; shown: 'AUTO' | 'ON' | 'OFF'; url: string | null; reachable: boolean | null; problem: string | null; checkedAt: string | null; linked: boolean
}
/** Verwaltung des Wikis, siehe WikiAdminController. `about` fehlt, wenn es den Eintrag zum Hinweis nicht mehr gibt. */
export interface WikiDraft { title: string; text: string; subject: string | null; visible: boolean }
export interface WikiArticle extends WikiDraft { id: number; updatedAt: string; updatedBy: string | null }
export interface NewsSiteState { open: boolean; site: SubsiteState }
/** Gegenstück: die Java-Records im Paket `legal`. */
export interface LegalDraft {
  imprintOpen: boolean
  privacyOpen: boolean
  imprint: { name: string; address: string; email: string; contact: string; responsible: string; taxId: string; extra: string }
  privacy: { own: boolean; text: string; host: string; mail: string; extra: string }
}
/** `imprint` und `privacy` sind fertige Seiten, `text` ist der Text, den das Spiel zurzeit selbst schreibt. */
export interface LegalPreview { imprint: string; privacy: string; text: string; services: string[] }
export interface LegalState { draft: LegalDraft; links: { imprint?: string; privacy?: string }; preview: LegalPreview }
export interface DonationPayPal { active: boolean; test: boolean; clientId: string; hasSecret: boolean; brand: string; amounts: number[] }
export interface DonationState { open: boolean; page: DonationPage; paypal: DonationPayPal; site: SubsiteState }
export interface WikiState { options: { open: boolean; surprises: boolean }; articles: { article: WikiArticle; about: string | null }[]; site: SubsiteState }
export interface WikiHits { section: string; title: string; total: number; entries: { path: string; title: string; name: string }[] }
export interface ForumState {
  options: { open: boolean; guests: boolean; discord: boolean; discordNames: boolean }
  boards: ForumBoardAdmin[]
  discord: { online: boolean; readable: boolean; ready: boolean; server: string | null; channels: { id: string; name: string }[] }
  site: SubsiteState
}

export interface ProfileCase {
  subject: Subject
  reporters: Reporter[]
}

export interface MeasureRequest {
  delete: boolean
  measure: 'NONE' | 'WARN' | 'MUTE' | 'BAN'
  until?: string
  reason: string
}

export interface Announcement {
  id: number
  text: string
  level: 'INFO' | 'WARNING'
  audience: 'ALL' | 'ALLIANCE' | 'LEVEL'
  allianceId?: number
  alliance?: string
  /** Mit `audience` LEVEL: von diesem bis zu jenem Rang, ohne Angabe offen. */
  rankFrom?: number
  rankTo?: number
  startAt: string
  endAt: string
}

/** Nachricht, die im Spiel als Fenster aufgeht, je Spieler einmal. */
export interface AdminPopup extends Announcement {
  title: string
  button?: string | null
  link?: string | null
  /** Konten, für die sie gedacht ist, und wie viele sie schon geschlossen haben. */
  reach: number
  read: number
  question?: PopupQuestion
  answers: number
  average?: number
}

export interface FeedbackResults {
  popupId: number
  question: PopupQuestion
  total: number
  average?: number
  counts: { label: string; count: number; share: number }[]
  /** Wie viele etwas geschrieben haben. */
  written: number
  found: number
  answers: { userId: number; name: string; rating?: number; picks: number[]; said: string; text?: string; at: string }[]
}

/** Was Spieler für das Video-Fenster hochgeladen und gespeichert haben. */
export interface VideoUsage {
  bytes: number
  maxBytes: number
  players: { userId: number; name: string; files: number; links: number; bytes: number }[]
}

export interface Communication {
  announcements: Announcement[]
  popups: AdminPopup[]
  news: Article[]
  messages: BulkOverview[]
}

export interface NewsletterIssue {
  id: number
  topic: 'UPDATES' | 'EVENTS' | 'NEWS'
  subject: string
  text: string
  /** Fehlt bei Newslettern, die von selbst entstanden sind. */
  author?: string
  createdAt: string
  expiresAt: string
  total: number
  sent: number
  failed: number
  open: number
}

export interface NewsletterAdmin {
  overview: {
    /** Der Mailversand ist eingerichtet. */
    available: boolean
    /** Adresse des Spiels, wenn sie bekannt ist. */
    address?: string
    subscribers: number
    /** Davon mit bestätigter Adresse und nicht gesperrt. */
    readers: number
    version?: string
    imprint: string
    issues: NewsletterIssue[]
  }
  /** Warum der Versand gerade stockt. */
  problem?: string
}

export interface TicketOptions {
  staff: Named[]
  templates: TicketTemplate[]
  labels: string[]
  /** Bilder je Nachricht, 0 = keine. */
  images: number
}

export interface TicketTemplate { id: number; title: string; category?: TicketCategory; text: string }

export interface TicketCounts {
  states: Partial<Record<TicketState, number>>
  load: { free: number; needsAnswer: number; urgent: number; mine: number }
}

export interface TicketFilter {
  q: string
  state?: TicketState
  category?: TicketCategory
  priority?: TicketPriority
  label?: string
  /** 0 = ohne Zuständigen. */
  assignee?: number
  needsAnswer?: boolean
  order: 'NEWEST' | 'OLDEST' | 'PRIORITY'
  page: number
}

export interface TicketValues { state?: TicketState; assigneeId?: number; priority?: TicketPriority; addLabel?: string; removeLabel?: string; parentId?: number; related?: boolean }

export interface TicketPresence { others: { name: string; typing: boolean }[]; updatedAt: string }

export interface TextList {
  key: string
  label: string
  placeholder?: string
  maxLength: number
  optional: boolean
  values: string[]
}

export interface CallsignScheme {
  key: string
  name: string
  patterns: Record<CallsignGroup, string>
  /** Funkkennung je Fahrzeugtyp, leer oder ohne Eintrag gilt die allgemeine des Typs. */
  codes: Record<string, string>
  /** Kennwörter nach Ort, je Muster eine Liste. */
  words: Partial<Record<CallsignGroup, CallsignWord[]>>
}

export type CallsignGroup = Org | keyof typeof CALLSIGN_GROUPS

/** Ohne Lage sucht der Server den Ort beim Speichern. */
export interface CallsignWord {
  place: string
  word: string
  lat?: number
  lon?: number
}

export interface Callsigns {
  schemes: CallsignScheme[]
  /** So, wie sie ausgeliefert werden. */
  standards: CallsignScheme[]
}

export interface Icon {
  id: number
  /** So steht das Symbol in Inhalten, `img:<Nummer>`. */
  ref: string
  name: string
  used: number
  createdAt: string
}

export interface Suspicion {
  kind: 'FAST' | 'REGULAR' | 'SERIES' | 'NONSTOP' | 'SHARED_IP' | 'DONATIONS'
  userId: number
  name: string
  detail: string
}

export interface Address {
  ip: string
  accounts: { id: number; name: string; bannedUntil?: string }[]
  failed: number
  devices: string[]
  lastSeen: string
}

export type LoginKind = 'REGISTER' | 'LOGIN' | 'FAILED' | 'ADMIN' | 'RESET'

export interface Login {
  id: number
  kind: LoginKind
  /** Fehlt bei Fehlversuchen mit unbekanntem Namen. */
  userId?: number
  player?: string
  ip: string
  userAgent: string
  createdAt: string
}

export interface IpBlock {
  id: number
  network: string
  reason: string
  untilAt?: string
  createdBy: string
  createdAt: string
}

/** Auswählbarer Teil des Spielstands. `includes` verschwindet zwangsläufig mit. */
export interface ResetPart {
  key: string
  label: string
  includes: string[]
}

export interface SystemOverview {
  resetParts: ResetPart[]
  settings: Setting[]
  maintenance: { enabled: boolean; at?: string }
  routing: { available: boolean; dataDate?: string }
  jobs: { type: string; count: number; overdue: number; failed: number; next?: string }[]
  stuck: { id: number; type: string; refId: number; runAt: string; attempts: number; error?: string }[]
  tasks: {
    /** Der Server kann Aufträge ausführen. */
    available: boolean
    /** Zurzeit geht kein neuer Auftrag. */
    busy: boolean
    /** Ein Auftrag wartet auf seinen Start. */
    waiting: boolean
    status?: {
      /** backup, restore, reset, routing, restart, update, setup oder memory */
      task?: string
      state?: 'RUNNING' | 'DONE' | 'FAILED'
      message?: string
      startedAt?: string
      finishedAt?: string
      backups?: { name: string; size: number; createdAt: string }[]
    }
  }
}

export type ServerLog = 'APP' | 'ROUTING' | 'TASK' | 'INSTALL' | 'IMPORT' | 'NGINX'

/** Auskunft des Servers über sich selbst. */
export interface ServerFacts {
  /** Name des Dienstes und Zustand laut systemd, zum Beispiel `active`. */
  services: Record<string, string>
  domain: string
  email: string
  port: number
  tls: boolean
  certificateUntil?: string | null
  osmUrl: string
  ramGb: number
  /** Wie in der Konfiguration, zum Beispiel `4g`. */
  /** Belegter Speicher je Dienst in Byte, fehlt bei älteren Installationen. */
  memory?: Record<string, number>
  appHeap: string
  routingHeap: string
  diskFree: number
  diskTotal: number
}

export interface ServerState {
  version: string
  startedAt: string
  online: number
  tasks: SystemOverview['tasks']
  /** Fehlt, wenn der Server keine Auskunft gibt. */
  server?: ServerFacts
  /** Termin des geplanten Updates. */
  plannedAt?: string
}

export interface UsageSample {
  at: string
  cpu?: number
  memory: number
  memoryTotal: number
  heap: number
  heapMax: number
  disk: number
  diskTotal: number
  database: number
}

export interface ServerUsage {
  now: UsageSample
  samples: UsageSample[]
  /** Die größten Tabellen der Datenbank. */
  tables: { name: string; size: number }[]
}

export interface Release {
  current: string
  latest: string
  newer: boolean
  notes: string
  publishedAt: string
  checkedAt: string
}

export interface AiAttempt {
  at: string
  rating?: { strength: number; reason: string }
  error?: string
}

/** Was Suchmaschinen vom Spiel sehen. */
export interface SiteState {
  content: { title: string; description: string; text: string; code: string; indexed: boolean }
  /** Adresse des Spiels, sobald eine Domain bekannt ist. */
  url?: string
}

export interface LoginsState {
  discord: boolean
  google: boolean
  googleId: string
  hasSecret: boolean
  /** Weiterleitungs-URI für die Google Cloud Console, fehlt ohne Adresse des Spiels. */
  redirect?: string
  /** Anbieter, die auf der Anmeldeseite gerade erscheinen. */
  ready: LoginProvider[]
}

export interface MailState {
  active: boolean
  host: string
  port: number
  security: 'TLS' | 'STARTTLS' | 'NONE'
  username: string
  hasPassword: boolean
  sender: string
  /** Wege, auf denen Spieler zurzeit einen Code für ein neues Passwort bekommen. */
  channels: ('DISCORD' | 'MAIL')[]
}

/** Echte Stimmen am Telefon über ElevenLabs. `voices`: Kennungen je Sprecher */
export interface SpeechState {
  active: boolean
  model: string
  voices: Partial<Record<Speaker, string[]>>
  usage: { month: number; clips: number; bytes: number }
  perMonth: number
  last?: { at: string; error?: string }
}
export interface SpeechChoices {
  models: { id: string; name: string }[]
  voices: { id: string; name: string; gender: string; age: string; language: string }[]
}
export interface AiState {
  active: boolean
  hasKey: boolean
  model: string
  url: string
  /** Bewertungen in den letzten 24 Stunden. */
  today: number
  perDay: number
  last?: AiAttempt
}

/** Ein Funkspruch, den die KI geschrieben hat. key ist der Schlüssel der festen Texte zum selben Anlass. */
export interface RadioLine { id: number; key: string; text: string; createdAt: string }

export interface RadioLines {
  lines: RadioLine[]
  /** Letzter Versuch seit dem Start. */
  last?: { at: string; added: number; error?: string }
}

export type DiscordStatus = 'OFF' | 'CONNECTING' | 'ONLINE' | 'ERROR'

export interface DiscordOptions {
  /** Adresse des Spiels für Links, leer nimmt die Domain des Servers. */
  gameUrl: string
  tickets: boolean
  /** Offene Tickets je Mitglied. */
  maxOpen: number
  topics: { label: string; hint: string }[]
  news: boolean
  releases: boolean
  /** Beginn und Ende von Events melden. */
  events: boolean
  /** Beginn und Ergebnis globaler Großschadenslagen melden. */
  globals: boolean
  /** Verbünde dürfen Werbung schalten. */
  ads: boolean
  /** Neue Registrierungen im Kanal „registrierungen“ melden, den nur das Team sieht. */
  signups: boolean
  /** Antworten auf Fragen in Pop-ups im Kanal „feedback“ melden, den nur das Team sieht. */
  feedback: boolean
  moderation: boolean
  /** Eigener Bereich „Teamzentrale“ mit Übersicht, Aufgaben und Abwesenheiten. */
  team: boolean
  roles: string[]
  layout: string
  welcome: string
  rules: string
  roleText: string
  ticketIntro: string
  ticketReply: string
  /** Farbe der Nachrichten, zum Beispiel „#E3141B“. */
  color: string
  images: boolean
  /** Muster für die Namen der Bereiche, {name} ist der Name. */
  categoryStyle: string
  /** Feste Rollen als „Name #Farbe“. */
  roleNames: Record<string, string>
  /** Rechte für everyone, support, mod und lead. */
  rights: Record<string, string[]>
  /** Je Recht eine eigene Rolle anlegen. */
  rightRoles: boolean
  look: {
    on: boolean; name: string; description: string; icon: boolean; banner: boolean; verification: string; notifications: string
    filter: string; afkMinutes: number; botName: string; botText: string; activity: string
    /** Eigenschaften im Serverprofil, je Emoji, Leerzeichen und Text. */
    traits: string[]; emojis: boolean; stickers: boolean
    /** Der Bot schreibt die Emojis des Servers statt der normalen. */
    icons: boolean
  }
  link: { on: boolean; required: boolean; mirror: boolean; text: string }
  join: { on: boolean; text: string; dm: boolean; dmText: string; leave: boolean; leaveText: string }
  /** Automatische Moderation, 0 schaltet eine Zahl ab. */
  guard: {
    on: boolean; messages: number; seconds: number; repeats: number; mentions: number; caps: number; invites: boolean; links: boolean
    domains: string[]; gameWords: boolean; words: string[]; strikes: number; timeoutMinutes: number
  }
  /** Meldet neue Videos. Leerer Kanal ist der eigene des Bots, leere Benachrichtigung niemand. */
  tiktok: DiscordClips & { account: string }
  instagram: DiscordClips
  /** Eigene Bereiche der Verbünde. */
  alliances: { on: boolean; atOnce: boolean; minMembers: number; max: number }
  /** Was den Server lebendig macht. */
  life: {
    /** Eigene Sprachkanäle, {name} im Namen ist das Mitglied. */
    rooms: { on: boolean; name: string; size: number; max: number }
    /** Punkte und Stufen. Rollen als „10 🎖️ Name #Farbe“. */
    levels: { on: boolean; message: number; pause: number; voice: number; announce: boolean; credits: number; roles: string[] }
    /** Fragen als „Frage | richtig | falsch | falsch“. */
    quiz: { on: boolean; ai: boolean; hour: number; points: number; credits: number; questions: string[] }
    alarm: { on: boolean; perDay: number; points: number; texts: string[] }
    suggestions: boolean
    counters: boolean
    weekly: boolean
    polls: boolean
    sites: { on: boolean; more: string[] }
    creators: boolean
    /** Direktnachricht nach so vielen Tagen Pause. Texte als „Überschrift | Text“. */
    away: { on: boolean; days: number; texts: string[] }
    /** Jede Woche ein Code für Credits im Spiel. `day` 1 = Montag. */
    weeklyCode: { on: boolean; day: number; hour: number; credits: number; ping: string; linkedOnly: boolean }
    /** Kanal, in dem die KI Fragen beantwortet, dazu eigene Hinweise des Teams. */
    questions: { on: boolean; perHour: number; perDay: number; hours: number; notes: string[] }
  }
}

/** Eine Frage an die KI auf Discord, ohne answer hat sie nicht geantwortet. */
export interface DiscordQuestion {
  id: number
  name: string
  question: string
  answer?: string
  sure?: boolean
  helpful?: boolean
  createdAt: string
}

export interface QuestionTrial { answer: string; sure: boolean; sources: string[] }

export interface DiscordGiveaway {
  id: number
  title: string
  text: string
  credits: number
  booster?: Gift
  winners: number
  createdBy: string
  createdAt: string
  endsAt: string
  endedAt?: string
  cancelled: boolean
  entries: number
  won: string[]
}

/** Die letzten Wochencodes, der neueste zuerst. */
export interface DiscordCodes {
  nextAt?: string
  hint?: string
  codes: { id: number; code: string; credits: number; postedAt?: string; uses: number }[]
}

/** Mitglieder nach einem Angriff zurückholen. */
export interface DiscordArtProgress { on: boolean; done: number; all: number; missing: number; full: boolean }
/** Emojis, Sticker und Serverprofil, `notes` nennt, was zuletzt geschah. */
/** gone: war auf dem Server und wurde dort gelöscht, replaces: normale Emojis, an deren Stelle der Bot es schreibt. */
export interface DiscordEmoji { name: string; file: string; moving: boolean; there: boolean; gone: boolean; replaces: string[] }
export interface DiscordArt { emojis: DiscordArtProgress; stickers: DiscordArtProgress; working: boolean; checkedAt?: string; notes: string[] }
export interface DiscordRestore {
  /** Das Spiel fragt beim Verknüpfen nach der Erlaubnis. */
  on: boolean
  linked: number
  allowed: number
  /** Dorthin kämen sie jetzt. */
  server?: string
  /** Warum es gerade nicht geht. */
  problem?: string
  run?: { server: string; startedAt: string; finishedAt?: string; stopped: boolean; open: number; joined: number; present: number; revoked: number; banned: number; full: number; failed: number }
}

/** Was die Erinnerungen nach einer Pause bewirken. */
export interface DiscordAway { waiting: number; reminded: number; back: number; closed: number; off: number }

/** Meldungen über Neues aus einem sozialen Netzwerk. */
export interface DiscordClips { on: boolean; channel: string; ping: string; text: string; minutes: number }
export interface DiscordInstagram {
  /** Fehlt ohne Verbindung. */
  account?: string
  /** Fehlt, wenn der Schlüssel nicht abläuft. */
  expiresAt?: string
  /** Der Server verlängert ihn vorher von selbst. */
  renews: boolean
  checkedAt?: string
  error?: string
  hint?: string
  posts: { id: string; title: string; link: string; createdAt: string; posted: boolean }[]
  channels: { id: string; name: string }[]
}
export interface DiscordTikTok {
  /** Letzter Versuch seit dem Start. */
  checkedAt?: string
  error?: string
  /** Warum gerade niemand benachrichtigt würde. */
  hint?: string
  videos: { id: string; title: string; link: string; createdAt: string; posted: boolean }[]
  channels: { id: string; name: string }[]
}

export type DiscordMode = 'EXTEND' | 'STYLE' | 'RESET'

export interface DiscordPortal {
  /** Verzögerung in Millisekunden, negativ ohne Verbindung. */
  ping: number
  members: number
  linked: number
  invite: string
  channels: { id: string; name: string }[]
  links: { userId: number; player: string; discordId: string; discordName: string; rankId: number; linkedAt: string }[]
  incidents: { id: number; userId: string; user: string; kind: 'AUTO' | 'WARN' | 'MUTE' | 'PURGE'; detail: string; by: string; createdAt: string }[]
  /** Verbünde mit eigenem Bereich, danach die mit verknüpften Mitgliedern. */
  alliances: { id: number; name: string; tag: string; linked: number; present: number; since?: string; reason?: string }[]
}

export interface DiscordState {
  bot: {
    status: DiscordStatus
    error?: string
    name?: string
    invite?: string
    /** Darf der Bot Texte lesen? */
    content: boolean
    /** Erfährt der Bot, wer beitritt und geht? */
    members: boolean
    /** Rechte, die dem Bot auf dem Server fehlen. */
    missing: string[]
    servers: { id: string; name: string }[]
    server?: string
    ready: boolean
    running: boolean
    progress: string[]
  }
  /** Verknüpfen mit einem Klick über Discord. redirect fehlt, solange die Adresse des Spiels nicht bekannt ist. */
  login: { secret: boolean; redirect?: string }
  options: DiscordOptions
  defaults: DiscordOptions
  /** Vergebbare Rechte, team nur für Rollen des Teams. */
  rights: { key: string; label: string; team: boolean }[]
  /** Namen der Rollen für einzelne Rechte. */
  grants: string[]
  tickets: {
    id: number
    guildId: string
    channelId: string
    user: string
    topic: string
    subject: string
    claimedBy?: string
    createdAt: string
  }[]
}

/** Offene Arbeit an Grafikpacks. */
export interface GraphicsWork {
  pending: GalleryEntry[]
  /** Bilder, die in die Bildersuche sollen. */
  images: { id: string; kind: ImageKind; name: string; userId: number; user: string; createdAt: string }[]
  reports: { userId?: number | null; packId?: number | null; name: string; reporters: { name: string; reason: string; at: string }[] }[]
  usage: { images: number; bytes: number; packs: number; published: number }
}

/** Logo oder Banner eines Verbunds für die Moderation. */
export interface AllianceImage {
  id: string
  kind: AllianceImageKind
  allianceId: number
  alliance: string
  userId?: number
  user?: string
  createdAt: string
}

export interface UploadedImage {
  id: string
  kind: ImageKind
  name: string
  userId: number
  user: string
  /** Hat das Bild hochgeladen, bei Mitarbeitern an einem Pack nicht der Besitzer. Fehlt, wenn es das Konto nicht mehr gibt. */
  uploaderId?: number | null
  uploader?: string | null
  bytes: number
  used: boolean
  /** Wer es hochgeladen hat, darf gerade nichts gestalten. */
  blocked: boolean
  /** Freigabe für die Bildersuche. */
  share?: 'PENDING' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN' | null
  /** Aus der Bildersuche übernommen. */
  copy: boolean
  createdAt: string
}

/** Video für das Fenster über der Karte. */
export interface VideoState {
  video?: { id: string; name: string; mediaType: string; bytes: number; createdAt: string } | null
  maxBytes: number
  partBytes: number
}

export interface SoundsWork {
  pending: SoundGalleryEntry[]
  reports: { packId: number; name: string; reporters: { name: string; reason: string; at: string }[] }[]
  usage: { files: number; bytes: number; packs: number; published: number }
}

export interface UploadedSound {
  id: string
  name: string
  userId: number
  user: string
  uploaderId?: number | null
  uploader?: string | null
  seconds: number
  bytes: number
  used: boolean
  /** Wer ihn hochgeladen hat, darf gerade nichts gestalten. */
  blocked: boolean
  createdAt: string
}

/** Was in der Moderation wartet, `fresh` ist seit der letzten Frage neu. */
export interface ApplicationForm {
  open: boolean
  intro: string
  minAge: number
  waitDays: number
  posts: ApplicationPost[]
  questions: ApplicationQuestion[]
}
export interface TeamApplication {
  id: number
  userId: number
  name: string
  role: Role
  post: string
  answers: ApplicationAnswer[]
  state: ApplicationState
  /** Nur für das Team. */
  note: string
  reply: string
  createdAt: string
  decidedAt?: string
  decidedBy?: string
  registeredAt: string
  lastSeen?: string
  rankPoints: number
  discord?: string
  /** Fehlt wie `discord` und `lastSeen` ohne das Recht, Spieler anzusehen. */
  warnings?: number
}
export interface ApplicationOverview { form: ApplicationForm; applications: TeamApplication[]; keepDays: number }

export interface ModerationWaiting {
  open: number
  latest: number
  fresh: { id: number; kind: string; text: string }[]
}

export interface MedalOverview {
  enabled: boolean
  medals: Medal[]
  /** So viele Spieler haben sie, nach Schlüssel. */
  holders: Record<string, number>
}

/** Einsätze der Spieler, die auf eine Entscheidung warten. */
export interface OwnMissionWork {
  pending: OwnMissionEntry[]
  reports: { mission: OwnMissionEntry; reporters: { name: string; reason: string; at: string }[] }[]
  /** Verfasser darunter, die nichts mehr bauen dürfen. */
  blocked: number[]
}

/** Klinikgruppe eines Spielers oder Verbunds. */
export interface ListedClinicGroup {
  id: number
  name: string
  owner: string
  alliance: boolean
  clinics: string[]
}
