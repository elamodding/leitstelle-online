import type { Follow } from './courses'
import type { MissionContent } from '@/admin/types'
import type { DeckCode, DeckState, DeckView } from './deck'
import type { DeviceReport, DeviceState } from './device'
import type { Way } from './exactRoutes'
import type { ApplicationView, Watch, PopupAnswer, RealStationGroup, OwnVideos,
  AllianceFunds, BoosterKind, GoalKind, ProjectKind,
} from './types'
import type { OwnMissionChoices, OwnMissionEntry, OwnMissionOverview, OwnMissionPay,
  Bank, PlanOverview, BoardSummary, MissionBoard, Puzzle, PuzzleOutcome, Blueprint, StationDraft, StationReading, StationWish, ClinicDetail, ClinicGroup, ClinicOverview, Market, PlannedSite, PriceRange, AllianceBoard, DateAnswer, ForumThread, Friend, MedalProgress, PlayerCard,
  NoteKind,
  PatrolRoute,
  Route,
  PossibleFilter,
  MissionRecord,
  MissionRecordDetail,
  PossiblePage,
  WeatherNow,
  AllianceEvents,
  CreatorCode,
  CreatorReward,
  Duty,
  OpenCourse, School,
  AdOffer,
  AaoPreset,
  AaoShare,
  SharedAao,
  Alliance,
  AllianceImageKind,
  AllianceOverviewData,
  AllianceProfile,
  RankDraft,
  AllianceSummary,
  Article,
  Borders, Building, CenterReport, ControlRules, Shift,
  CareCourse,
  CallQuestion, CrewCall,
  Designs,
  GalleryEntry,
  FoundImage,
  GraphicsOverview,
  SoundContent,
  SoundGalleryEntry,
  SoundsOverview,
  QuestClaim,
  QuestOverview,
  ImageKind,
  Inmate,
  PackContent,
  PatientFile,
  StagingArea, StationGap,
  StagingGuest,
  StationDesign,
  CampaignOutcome,
  Coverage,
  Demolition,
  RefitKind, RefitOverview, Resale,
  Relocation,
  DiscordAccount,
  DiscordCode,
  DiscordOffer,
  EmailState,
  ExternalOutcome,
  LoginProvider,
  DutyHours,
  DutyScope,
  InboxMessage,
  Member,
  MemberBuilding,
  Org,
  OwnRequest,
  Place,
  PlayerEvent,
  PlayerSettings,
  Profile,
  Tempo,
  Protocol,
  PublicConfig,
  Snapshot,
  StationDetail,
  StationSummary,
  Statistics, Activity, Online,
  Ticket,
  TicketCategory,
  TicketImage,
  TicketThread,
  Transaction,
  TransportOptions,
  TravelTime,
  TreasuryEntry,
  Vehicle,
  VehicleMission,
  World, RewardClaim, Rewards,
  ControlKind, DispatchEntry, NewsletterState, SocialSource,
} from './types'

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly maintenance = false,
    readonly discordRequired = false,
  ) {
    super(message)
  }
}

function csrfToken(): string | undefined {
  return document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1]
}

/** „Als Spieler ansehen“: Nummer des angezeigten Spielers aus der Adresse `/?ansicht=…`. */
export const viewedPlayer = typeof location === 'undefined'
  ? undefined : Number(new URLSearchParams(location.search).get('ansicht')) || undefined

/** In der Leseansicht beträfe alles außer diesen Abfragen das eigene Konto des Teammitglieds. */
const allowedWhileViewing = (method: string, path: string) =>
  method === 'GET' && ['/api/v1/admin/', '/api/v1/places', '/api/v1/config'].some((p) => path.startsWith(p))

export const request = <T>(method: string, path: string, body?: unknown): Promise<T> =>
  send(method, path, body === undefined ? undefined : JSON.stringify(body), 'application/json')

/** Schickt eine Datei unverändert, die Art steht im Kopf der Anfrage. */
export const upload = <T>(path: string, file: Blob): Promise<T> => send('POST', path, file, file.type)

/** Wie `request`, die Antwort ist aber eine Datei. */
export async function requestFile(path: string, body: unknown): Promise<ArrayBuffer> {
  if (!csrfToken()) await fetch('/api/v1/config')
  const response = await fetch(path, {
    method: 'POST', body: JSON.stringify(body), headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': decodeURIComponent(csrfToken() ?? '') },
  }).catch(() => {
    throw new ApiError(0, 'Der Server ist nicht erreichbar.')
  })
  if (response.ok) return response.arrayBuffer()
  const error = (await response.json().catch(() => ({}))) as { message?: string }
  throw new ApiError(response.status, error.message ?? 'Der Server antwortet nicht richtig.')
}

/** Lädt eine Aufnahme. `undefined`, wenn der Server zu diesem Satz keine hat. */
async function recording(path: string): Promise<ArrayBuffer | undefined> {
  const response = await fetch(path, { signal: AbortSignal.timeout(RECORDING_MS) })
  return response.status === 200 ? response.arrayBuffer() : undefined
}
/** Danach spricht lieber der Browser, als dass der Anrufer ewig schweigt. */
const RECORDING_MS = 10_000

/** Etwas länger, als der Webserver selbst auf eine Antwort wartet. */
const GET_MS = 35_000

async function send<T>(method: string, path: string, body: string | Blob | undefined, type: string): Promise<T> {
  if (viewedPlayer && !allowedWhileViewing(method, path)) {
    throw new ApiError(403, 'In der Leseansicht ist das nicht möglich.')
  }
  const headers: Record<string, string> = {}
  if (method !== 'GET') {
    // Der Server setzt das CSRF-Cookie mit jeder Antwort. Nach dem Abmelden fehlt es kurz.
    if (!csrfToken()) await fetch('/api/v1/config')
    headers['X-XSRF-TOKEN'] = decodeURIComponent(csrfToken() ?? '')
  }
  if (body !== undefined) headers['Content-Type'] = type
  let response: Response
  let text: string
  // Hält ein Tablet die Seite an, bleibt eine Abfrage manchmal für immer offen.
  const abort = new AbortController()
  const timer = method === 'GET' ? setTimeout(() => abort.abort(), GET_MS) : undefined
  try {
    response = await fetch(path, { method, headers, body, signal: abort.signal })
    text = await response.text()
  } catch {
    throw new ApiError(0, 'Der Server ist nicht erreichbar.')
  } finally {
    clearTimeout(timer)
  }
  let data: unknown
  try {
    data = text ? JSON.parse(text) : undefined
  } catch {
    data = undefined
  }
  if (!response.ok) {
    const error = (data ?? {}) as { message?: string; maintenance?: boolean; discordRequired?: boolean }
    throw new ApiError(response.status, error.message ?? 'Der Server antwortet nicht richtig.', error.maintenance, error.discordRequired)
  }
  return data as T
}

/** Verbundsgebäude haben eigene Adressen, dort zahlt die Kasse. */
const site = (building: Building) => `/api/v1/${building.allianceId ? 'alliance/' : ''}buildings/${building.id}`

export const api = {
  config: () => request<PublicConfig>('GET', '/api/v1/config'),
  /** Beschreibung des Spiels für die Anmeldeseite. */
  intro: () => request<{ text: string }>('GET', '/api/v1/site/intro'),
  register: (name: string, email: string, password: string, creator: string) =>
    request<Profile>('POST', '/api/v1/auth/register', { name, email, password, creator }),
  /** Wem ein Creator-Code gehört und was er bringt, vor der Registrierung. */
  creatorOffer: (code: string) => request<{ code: string; creator: string; reward: CreatorReward }>('GET', `/api/v1/auth/creator?code=${encodeURIComponent(code)}`),
  creatorCodes: () => request<CreatorCode[]>('GET', '/api/v1/creator'),
  deviceData: () => request<DeviceState>('GET', '/api/v1/me/device-data'),
  /** `team`: nur nach einer Frage des Teams sehen. */
  askDevice: (team = false) => request<{ ask: boolean; team: boolean }>('POST', `/api/v1/me/device-data/question${team ? '?team=true' : ''}`),
  deviceAskShown: () => request<void>('POST', '/api/v1/me/device-data/question/shown'),
  /** Mit `false` löscht der Server auch alles, was schon gespeichert ist. */
  allowDeviceData: (allowed: boolean) => request<DeviceState>('PUT', '/api/v1/me/device-data', { allowed, personal: true }),
  reportDevice: (id: string, report: DeviceReport) => request<void>('PUT', `/api/v1/me/device-data/${id}`, report),
  askDiscord: () => request<{ ask: boolean; restore: boolean }>('POST', '/api/v1/discord/reminder'),
  askCreator: () => request<{ ask: boolean }>('POST', '/api/v1/creator/ask'),
  declineCreator: () => request<void>('DELETE', '/api/v1/creator/ask'),
  redeemCreator: (code: string) => request<CreatorReward>('POST', '/api/v1/creator/redeem', { code }),
  forgotPassword: (login: string) => request<{ request: string }>('POST', '/api/v1/auth/forgot', { login }),
  resetPassword: (login: string, ticket: string, code: string, password: string) => request<void>('POST', '/api/v1/auth/reset', { login, request: ticket, code, password }),
  login: (login: string, password: string) => request<Profile>('POST', '/api/v1/auth/login', { login, password }),
  external: () => request<ExternalOutcome>('GET', '/api/v1/auth/external'),
  startExternal: (provider: LoginProvider) => request<{ url: string }>('POST', `/api/v1/auth/external/${provider.toLowerCase()}`),
  registerExternal: (name: string, creator: string) => request<Profile>('POST', '/api/v1/auth/register/external', { name, creator }),
  account: () => request<EmailState>('GET', '/api/v1/me/account'),
  setEmail: (email: string, password: string) => request<EmailState>('PUT', '/api/v1/me/email', { email, password }),
  confirmEmail: (code: string) => request<{ account: EmailState; credits: number }>('POST', '/api/v1/me/email/confirm', { code }),
  connectLogin: (provider: LoginProvider, password: string) => request<{ url: string }>('POST', `/api/v1/me/logins/${provider.toLowerCase()}`, { password }),
  disconnectLogin: (provider: LoginProvider) => request<void>('DELETE', `/api/v1/me/logins/${provider.toLowerCase()}`),
  logout: () => request<void>('POST', '/api/v1/auth/logout'),
  me: () => request<Profile>('GET', '/api/v1/me'),
  realStations: (group: RealStationGroup) => request<[number, number, string][]>('GET', `/api/v1/real-stations/${group}`),
  borders: () => request<Borders>('GET', '/api/v1/borders?stand=2'),
  state: () => request<Snapshot>('GET', viewedPlayer ? `/api/v1/admin/players/${viewedPlayer}/state` : '/api/v1/state'),
  world: () => request<World>('GET', '/api/v1/world'),
  newsletter: () => request<NewsletterState>('GET', '/api/v1/newsletter'),
  saveNewsletter: (active: boolean) => request<{ newsletter: NewsletterState; credits: number }>('PUT', '/api/v1/newsletter', { active }),
  /** Über den Link aus der E-Mail, ohne Anmeldung. Was das Abbestellen gerade kostet. */
  newsletterLoss: (token: string) => request<{ credits: number }>('GET', `/api/v1/newsletter/unsubscribe?token=${encodeURIComponent(token)}`),
  leaveNewsletter: (token: string) => request<{ credits: number }>('POST', `/api/v1/newsletter/unsubscribe?token=${encodeURIComponent(token)}`),
  quests: () => request<QuestOverview>('GET', '/api/v1/quests'),
  /** Ohne Nummer alles, was bereitliegt. */
  catchFigure: () => request<QuestOverview>('POST', '/api/v1/quests/catch'),
  claimQuests: (id?: number) => request<QuestClaim>('POST', id ? `/api/v1/quests/${id}/claim` : '/api/v1/quests/claim'),
  claimDaily: () => request<RewardClaim>('POST', '/api/v1/rewards/daily/claim'),
  claimSpecial: (id: number) => request<RewardClaim>('POST', `/api/v1/rewards/specials/${id}/claim`),
  useBooster: (id: number) => request<Rewards>('POST', `/api/v1/boosters/${id}/use`),
  claimReward: (id: number) => request<PlayerEvent[]>('POST', `/api/v1/events/${id}/claim`),
  applications: () => request<ApplicationView>('GET', '/api/v1/team-applications'),
  apply: (post: string, answers: Record<string, string>, oldEnough: boolean) => request<ApplicationView>('POST', '/api/v1/team-applications', { post, answers, oldEnough }),
  withdrawApplication: (id: number) => request<ApplicationView>('DELETE', `/api/v1/team-applications/${id}`),
  news: () => request<Article[]>('GET', '/api/v1/news'),
  answerPopup: (id: number, answer: PopupAnswer) => request<void>('POST', `/api/v1/news/popups/${id}/answer`, answer),
  readPopup: (id: number) => request<void>('POST', `/api/v1/news/popups/${id}/read`),
  ownVideos: () => request<OwnVideos>('GET', '/api/v1/my-videos'),
  beginOwnVideo: (name: string, bytes: number) => request<{ id: string }>('POST', '/api/v1/my-videos/files', { name, bytes }),
  appendOwnVideo: (id: string, offset: number, part: File) => upload<void>(`/api/v1/my-videos/files/${id}/parts?offset=${offset}`, part),
  finishOwnVideo: (id: string) => request<OwnVideos>('POST', `/api/v1/my-videos/files/${id}/finish`),
  addYoutube: (name: string, youtubeId: string, portrait: boolean) => request<OwnVideos>('POST', '/api/v1/my-videos/links', { name, youtubeId, portrait }),
  deleteOwnVideo: (id: string) => request<OwnVideos>('DELETE', `/api/v1/my-videos/${id}`),
  discord: () => request<DiscordAccount>('GET', '/api/v1/discord'),
  deck: () => request<DeckState>('GET', '/api/v1/me/deck'),
  deckCode: () => request<DeckCode>('POST', '/api/v1/me/deck/code'),
  removeDeck: (id: number) => request<DeckState>('DELETE', `/api/v1/me/deck/${id}`),
  showDeck: (tab: string, view: DeckView) => request<void>('PUT', `/api/v1/me/deck/view/${tab}`, view),
  /** Läuft auch zu Ende, wenn der Browser das Fenster gerade schließt. */
  hideDeck: (tab: string) => fetch(`/api/v1/me/deck/view/${tab}`, { method: 'DELETE', keepalive: true, headers: { 'X-XSRF-TOKEN': decodeURIComponent(csrfToken() ?? '') } }),
  discordCode: (fresh: boolean) => request<DiscordCode>('POST', '/api/v1/discord/code', { fresh }),
  redeemWeeklyCode: (code: string) => request<{ credits: number; offer?: DiscordOffer }>('POST', '/api/v1/discord/weekly-code', { code }),
  discordLogin: () => request<{ url: string }>('POST', '/api/v1/discord/login'),
  discordAway: (on: boolean) => request<DiscordAccount>('PUT', '/api/v1/discord/away', { on }),
  discordWithdraw: () => request<DiscordAccount>('DELETE', '/api/v1/discord/restore'),
  discordUnlink: () => request<DiscordAccount>('DELETE', '/api/v1/discord'),
  tickets: () => request<Ticket[]>('GET', '/api/v1/tickets'),
  ticket: (id: number) => request<TicketThread>('GET', `/api/v1/tickets/${id}`),
  createTicket: (category: TicketCategory, subject: string, text: string, images: string[], tech?: Record<string, string>) =>
    request<TicketThread>('POST', '/api/v1/tickets', { category, subject, text, images, tech }),
  answerTicket: (id: number, text: string, images: string[], tech?: Record<string, string>) =>
    request<TicketThread>('POST', `/api/v1/tickets/${id}/messages`, { text, images, tech }),
  uploadTicketImage: (image: Blob) => upload<TicketImage>('/api/v1/tickets/images', image),
  closeTicket: (id: number) => request<TicketThread>('POST', `/api/v1/tickets/${id}/close`),
  reopenTicket: (id: number) => request<TicketThread>('POST', `/api/v1/tickets/${id}/reopen`),
  rateTicket: (id: number, stars: number, text: string) => request<TicketThread>('POST', `/api/v1/tickets/${id}/rating`, { stars, text }),
  inviteToTicket: (id: number, name: string) => request<TicketThread>('POST', `/api/v1/tickets/${id}/players`, { name }),
  removeFromTicket: (id: number, player: number) => request<void>('DELETE', `/api/v1/tickets/${id}/players/${player}`),
  reportPlayer: (id: number, reason: string) => request<void>('POST', `/api/v1/players/${id}/report`, { reason }),
  inbox: () => request<InboxMessage[]>('GET', '/api/v1/inbox'),
  readInbox: () => request<void>('POST', '/api/v1/inbox/read'),
  deleteInbox: (id: number) => request<void>('DELETE', `/api/v1/inbox/${id}`),
  setSpeed: (speed: number) => request<Profile>('PUT', '/api/v1/me/speed', { speed }),
  beginPractice: () => request<Profile>('POST', '/api/v1/me/practice'),
  socialAccounts: (q: string) => request<SocialSource[]>('GET', `/api/v1/social/accounts?q=${encodeURIComponent(q)}`),
  openSession: (userId: number) => request<Profile>('POST', '/api/v1/social/session', { userId }),
  closeSession: () => request<Profile>('DELETE', '/api/v1/social/session'),
  endPractice: () => request<Profile>('DELETE', '/api/v1/me/practice'),
  setTempo: (tempo: Tempo & { speed: number }) => request<Profile>('PUT', '/api/v1/me/tempo', tempo),
  saveSettings: (settings: PlayerSettings) => request<Profile>('PUT', '/api/v1/me/settings', settings),
  transactions: (before?: number) =>
    request<Transaction[]>('GET', `/api/v1/me/transactions${before ? `?before=${before}` : ''}`),
  places: (query: string, near?: { lat: number; lon: number }) => request<Place[]>('GET', `/api/v1/places?q=${encodeURIComponent(query)}${near ? `&lat=${near.lat.toFixed(4)}&lon=${near.lon.toFixed(4)}` : ''}`),
  /** `vehicle`: Schlüssel des ersten Fahrzeugs, das im selben Schritt gekauft wird. */
  build: (type: string, name: string, lat: number, lon: number, volunteer = false, vehicle?: string, area?: string, control?: ControlKind, kind?: string) =>
    request<Building>('POST', '/api/v1/buildings', { type, name, lat, lon, volunteer, vehicle, area, control, kind }),
  setControlKind: (id: number, kind: ControlKind) => request<Building>('PUT', `/api/v1/buildings/${id}/control`, { kind }),
  hireDispatcher: (id: number) => request<Building>('POST', `/api/v1/buildings/${id}/dispatchers`),
  dismissDispatcher: (id: number, dispatcher: number) =>
    request<Building>('DELETE', `/api/v1/buildings/${id}/dispatchers/${dispatcher}`),
  specializeDispatcher: (id: number, dispatcher: number, org: Org) => request<Building>('POST', `/api/v1/buildings/${id}/dispatchers/${dispatcher}/course`, { org }),
  rosterDispatcher: (id: number, dispatcher: number, shift: Shift, lead: boolean) => request<Building>('PUT', `/api/v1/buildings/${id}/dispatchers/${dispatcher}`, { shift, lead }),
  setControlRules: (id: number, rules: ControlRules) => request<Building>('PUT', `/api/v1/buildings/${id}/control/rules`, rules),
  /** Zwei Wochen aller eigenen Leitstellen. */
  centers: () => request<CenterReport[]>('GET', '/api/v1/centers'),
  /** Ohne `centerId` ist wieder die nächste Leitstelle zuständig. */
  assignCenter: (stations: number[], centerId?: number) => request<Building[]>('PUT', '/api/v1/stations/center', { stations, centerId }),
  /** Zuletzt automatisch disponierte Einsätze. */
  dispatched: (center: number) => request<DispatchEntry[]>('GET', `/api/v1/dispatched?center=${center}`),
  setStaffing: (id: number, volunteer: boolean) =>
    request<Building>('PUT', `/api/v1/buildings/${id}/staffing`, { volunteer }),
  advertise: (id: number, strength: number, days: number) =>
    request<Building>('POST', `/api/v1/buildings/${id}/advertising`, { strength, days }),
  planCampaign: (id: number, strength: number, days: number) =>
    request<Building>('POST', `/api/v1/buildings/${id}/public-relations/planned`, { strength, days }),
  publicRelations: (id: number, description: string, days: number) =>
    request<CampaignOutcome>('POST', `/api/v1/buildings/${id}/public-relations`, { description, days }),
  answerRelations: (id: number, answers: string[]) =>
    request<CampaignOutcome>('POST', `/api/v1/buildings/${id}/public-relations/answers`, { answers }),
  extendBuilding: (id: number, key: string) =>
    request<Building>('POST', `/api/v1/buildings/${id}/extensions`, { key }),
  raiseBuilding: (building: Building) => request<Building>('POST', `${site(building)}/level`),
  skipConstruction: (building: Building, id: number) => request<Building>('POST', `${site(building)}/constructions/${id}/skip`),
  relocation: (building: Building) => request<Relocation>('GET', `${site(building)}/relocation`),
  /** `fee`: Kosten, die dem Spieler angezeigt wurden. */
  renameBuilding: (building: Building, name: string) => request<Building>('PUT', `${site(building)}/name`, { name }),
  moveBuilding: (building: Building, lat: number, lon: number, fee: number) => request<Building>('PUT', `${site(building)}/position`, { lat, lon, fee }),
  extensionRemoval: (id: number, key: string) => request<{ refund: number; running: boolean }>('GET', `/api/v1/buildings/${id}/extensions/${key}/removal`),
  removeExtension: (id: number, key: string, refund: number) => request<Building>('DELETE', `/api/v1/buildings/${id}/extensions/${key}?refund=${refund}`),
  demolition: (building: Building) => request<Demolition>('GET', `${site(building)}/demolition`),
  /** `fee`: Kosten, die der Spieler gesehen und bestätigt hat. */
  demolish: (building: Building, fee: number) => request<void>('DELETE', `${site(building)}?fee=${fee}`),
  /** Mögliche Ziele für ein Fahrzeug mit Sprechwunsch. */
  transportOptions: (vehicleId: number) =>
    request<TransportOptions>('GET', `/api/v1/vehicles/${vehicleId}/transport`),
  patient: (personId: number) => request<PatientFile>('GET', `/api/v1/persons/${personId}`),
  patientMeasures: (personId: number, measures: string[]) => request<void>('POST', `/api/v1/persons/${personId}/measures`, { measures }),
  patientCourse: (personId: number, course: CareCourse) => request<void>('POST', `/api/v1/persons/${personId}/course`, { course }),
  patientDestination: (personId: number, buildingId?: number) => request<void>('PUT', `/api/v1/persons/${personId}/destination`, { buildingId }),
  patientRendezvous: (personId: number, buildingId: number) => request<void>('POST', `/api/v1/persons/${personId}/rendezvous`, { buildingId }),
  patientUrgent: (personId: number) => request<void>('POST', `/api/v1/persons/${personId}/urgent`, {}),
  patientTeleDoctor: (personId: number) => request<void>('POST', `/api/v1/persons/${personId}/tele-doctor`, {}),
  inmates: (buildingId: number) => request<Inmate[]>('GET', `/api/v1/buildings/${buildingId}/persons`),
  /** `forced`: auch in eine Klinik, die sich abgemeldet hat. */
  transport: (vehicleId: number, buildingId: number, forced = false) =>
    request<void>('POST', `/api/v1/vehicles/${vehicleId}/transport`, { buildingId, forced }),
  transportToPost: (vehicleId: number, postId: number) => request<void>('POST', `/api/v1/vehicles/${vehicleId}/transport`, { postId }),
  buildPost: (vehicleId: number) => request<void>('POST', `/api/v1/vehicles/${vehicleId}/treatment-post`),
  dismantlePost: (vehicleId: number) => request<void>('DELETE', `/api/v1/vehicles/${vehicleId}/treatment-post`),
  buyVehicle: (buildingId: number, type: string, airHorn = false) =>
    request<Vehicle>('POST', `/api/v1/buildings/${buildingId}/vehicles`, { type, airHorn }),
  buyVehicles: (buildingId: number, type: string, airHorn: boolean, count: number) =>
    request<Vehicle[]>('POST', `/api/v1/buildings/${buildingId}/vehicles/several`, { type, airHorn, count }),
  writeNote: (kind: NoteKind, refId: number, text: string) => request<void>('PUT', '/api/v1/notes', { kind, refId, text }),
  ignorePlayer: (id: number, ignored: boolean) => request<void>('PUT', `/api/v1/players/${id}/ignored`, { ignored }),
  missionRecords: (before?: string) => request<MissionRecord[]>('GET', `/api/v1/mission-records${before ? `?before=${encodeURIComponent(before)}` : ''}`),
  missionRecord: (id: number) => request<MissionRecordDetail>('GET', `/api/v1/mission-records/${id}`),
  possibleMissions: (filter: PossibleFilter, org: string, text: string, offset: number) =>
    request<PossiblePage>('GET', `/api/v1/missions/possible?${new URLSearchParams({ filter, org, q: text, offset: String(offset) })}`),
  ownMissions: () => request<OwnMissionOverview>('GET', '/api/v1/own-missions'),
  ownMissionChoices: () => request<OwnMissionChoices>('GET', '/api/v1/own-missions/choices'),
  /** Was ein Einsatz mit diesen Angaben bringt. Speichert nichts. */
  ownMissionPay: (data: MissionContent) => request<OwnMissionPay>('POST', '/api/v1/own-missions/pay', { data }),
  createOwnMission: (data: MissionContent) => request<{ id: number; overview: OwnMissionOverview }>('POST', '/api/v1/own-missions', { data }),
  saveOwnMission: (id: number, data: MissionContent, base: string) => request<OwnMissionOverview>('PUT', `/api/v1/own-missions/${id}`, { data, base }),
  deleteOwnMission: (id: number) => request<OwnMissionOverview>('DELETE', `/api/v1/own-missions/${id}`),
  consentOwnMission: (id: number, consent: boolean) => request<OwnMissionOverview>('PUT', `/api/v1/own-missions/${id}/consent`, { consent }),
  submitOwnMission: (id: number, consent: boolean) => request<OwnMissionOverview>('POST', `/api/v1/own-missions/${id}/submission`, { consent }),
  withdrawOwnMission: (id: number) => request<OwnMissionOverview>('DELETE', `/api/v1/own-missions/${id}/submission`),
  tryOwnMission: (id: number, buildingId: number, call: boolean) =>
    request<{ id: number; overview: OwnMissionOverview }>('POST', `/api/v1/own-missions/${id}/trial`, { buildingId, call }),
  missionGallery: (q: string, org: string, page: number) =>
    request<OwnMissionEntry[]>('GET', `/api/v1/own-missions/gallery?${new URLSearchParams({ q, org, page: String(page) })}`),
  adoptMission: (id: number) => request<OwnMissionOverview>('POST', `/api/v1/own-missions/gallery/${id}/adoption`),
  dropMission: (id: number) => request<OwnMissionOverview>('DELETE', `/api/v1/own-missions/gallery/${id}/adoption`),
  reportMission: (id: number, reason: string) => request<void>('POST', `/api/v1/own-missions/gallery/${id}/report`, { reason }),
  createCheckpoint: (buildingId: number, guard: string, vehicles: number, minutes: number) =>
    request<{ id: number }>('POST', '/api/v1/operations/checkpoint', { buildingId, guard, vehicles, minutes }),
  createExercise: (buildingId: number, template: string) => request<{ id: number }>('POST', '/api/v1/operations/exercise', { buildingId, template }),
  missionBoards: () => request<BoardSummary[]>('GET', '/api/v1/boards'),
  missionBoard: (id: number) => request<MissionBoard>('GET', `/api/v1/boards/${id}`),
  placeUnits: (id: number, vehicles: number[], section: number | null) => request<MissionBoard>('PUT', `/api/v1/boards/${id}/units`, { vehicles, section }),
  takeTask: (id: number) => request<Puzzle>('POST', `/api/v1/boards/tasks/${id}`),
  answerTask: (id: number, answer: number[]) => request<PuzzleOutcome>('PUT', `/api/v1/boards/tasks/${id}`, { answer }),
  dropTask: (id: number) => request<void>('DELETE', `/api/v1/boards/tasks/${id}`),
  plans: () => request<PlanOverview>('GET', '/api/v1/plans'),
  acceptPlan: (id: number, first: number[], second: number[]) => request<PlanOverview>('PUT', `/api/v1/plans/${id}`, { first, second }),
  dropPlan: (id: number) => request<PlanOverview>('DELETE', `/api/v1/plans/${id}`),
  planRelief: (missionId: number, leaving: number[], arriving: number[], minutes: number) => request<PlanOverview>('POST', '/api/v1/plans/reliefs', { missionId, leaving, arriving, minutes }),
  cancelRelief: (id: number) => request<PlanOverview>('DELETE', `/api/v1/plans/reliefs/${id}`),
  endOperation: (missionId: number) => request<void>('DELETE', `/api/v1/operations/${missionId}`),
  previewPatrol: (points: PatrolRoute['points']) => request<{ points: [number, number][]; meters: number; seconds: number }>('POST', '/api/v1/patrols/preview', { points }),
  savePatrol: (id: number, name: string, points: PatrolRoute['points']) => request<void>('POST', `/api/v1/patrols/${id}`, { name, points }),
  deletePatrol: (id: number) => request<void>('DELETE', `/api/v1/patrols/${id}`),
  startPatrol: (id: number, vehicleIds: number[], rounds: number) => request<{ sent: number }>('POST', `/api/v1/patrols/${id}/start`, { vehicleIds, rounds }),
  stopPatrol: (vehicleIds: number[]) => request<void>('POST', '/api/v1/patrols/stop', { vehicleIds }),
  renumberCallsigns: (all: boolean) => request<{ changed: number }>('POST', '/api/v1/vehicles/callsigns', { all }),
  fitAirHorn: (vehicleId: number) => request<Vehicle>('POST', `/api/v1/vehicles/${vehicleId}/air-horn`),
  buyEquipment: (buildingId: number, type: string, count = 1) =>
    request<Building>('POST', `/api/v1/buildings/${buildingId}/equipment`, { type, count }),
  /** Ohne Fahrzeug wird abgeladen. */
  loadEquipment: (id: number, vehicleId?: number) =>
    request<Building>('PUT', `/api/v1/equipment/${id}/vehicle`, { vehicleId }),
  /** Legt auf einmal fest, was das Fahrzeug mitnimmt. Alles andere lädt es ab. */
  arrangeEquipment: (vehicleId: number, equipment: number[]) => request<Building>('PUT', `/api/v1/vehicles/${vehicleId}/equipment`, { equipment }),
  equipmentResale: (id: number) => request<Resale>('GET', `/api/v1/equipment/${id}/resale`),
  /** `price`: Betrag, den der Spieler gesehen und bestätigt hat. */
  sellEquipment: (id: number, price: number) => request<Building>('DELETE', `/api/v1/equipment/${id}?price=${price}`),
  refits: (id: number) => request<RefitOverview>('GET', `/api/v1/vehicles/${id}/refit`),
  refit: (id: number, targets: Partial<Record<RefitKind, number>>, cost: number) => request<RefitOverview>('POST', `/api/v1/vehicles/${id}/refit`, { targets, cost }),
  cancelRefit: (id: number) => request<RefitOverview>('DELETE', `/api/v1/vehicles/${id}/refit`),
  vehicleResale: (id: number) => request<Resale>('GET', `/api/v1/vehicles/${id}/resale`),
  loadOnTrailer: (id: number) => request<Building>('POST', `/api/v1/vehicles/${id}/trailer`),
  sellVehicle: (id: number, price: number) => request<void>('DELETE', `/api/v1/vehicles/${id}?price=${price}`),
  /** Ohne Schlüssel kommen wieder alle Einsätze. */
  specialize: (id: number, key?: string) =>
    request<Building>('PUT', `/api/v1/buildings/${id}/specialization`, { key }),
  /** Nur für Social-Media-Accounts. */
  grantPersonnel: (buildingId: number, count: number, trainings: string[]) => request<void>('POST', `/api/v1/buildings/${buildingId}/personnel`, { count, trainings }),
  teachPersonnel: (training: string, ids: number[]) => request<{ count: number }>('POST', '/api/v1/personnel/trainings', { training, ids }),
  personnel: () => request<Member[]>('GET', '/api/v1/personnel'),
  dismiss: (buildingId: number, ids: number[]) =>
    request<void>('POST', `/api/v1/buildings/${buildingId}/personnel/dismiss`, { ids }),
  /** `fee` ist die angezeigte Gebühr, hat sie sich geändert, lehnt der Server ab. */
  moveStaff: (buildingId: number, move: { ids: number[]; vehicleId: number; targetId: number; fee: number }) =>
    request<void>('POST', `/api/v1/buildings/${buildingId}/personnel/move`, move),
  /** Ohne Antwort, wenn die Schule einem anderen Mitglied gehört. */
  startCourse: (schoolId: number, course: { training: string; ids: number[]; vehicleIds: number[]; waitMinutes: number; shared: boolean; fee?: number } & Follow) =>
    request<Building | undefined>('POST', `/api/v1/buildings/${schoolId}/courses`, course),
  joinCourse: (id: number, ids: number[], vehicleIds: number[], follow?: Follow) => request<Building | undefined>('POST', `/api/v1/courses/${id}/participants`, { ids, vehicleIds, ...follow }),
  /** Folgelehrgang für die eigenen Leute, ohne `training` fahren sie heim. */
  followUp: (id: number, training?: string, price?: number) => request<void>('PUT', `/api/v1/courses/${id}/follow-up`, { training: training ?? null, price }),
  beginCourse: (id: number) => request<Building>('POST', `/api/v1/courses/${id}/start`),
  leaveCourse: (id: number) => request<Building | undefined>('DELETE', `/api/v1/courses/${id}`),
  shareSchool: (id: number, rooms: number, fee: number) => request<Building>('PUT', `/api/v1/buildings/${id}/sharing`, { rooms, fee }),
  shareCourse: (id: number) => request<Building | undefined>('POST', `/api/v1/courses/${id}/share`),
  allianceCourses: () => request<OpenCourse[]>('GET', '/api/v1/alliance/courses'),
  allianceSchools: () => request<School[]>('GET', '/api/v1/alliance/schools'),
  duties: (buildingId: number) => request<Duty[]>('GET', `/api/v1/buildings/${buildingId}/duties`),
  watch: (id: number) => request<Watch[]>('GET', `/api/v1/buildings/${id}/watch`),
  setCrew: (vehicleId: number, ids: number[]) => request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/crew`, { ids }),
  crewStation: (buildingId: number) => request<{ crewed: number; open: number[] }>('POST', `/api/v1/buildings/${buildingId}/crew/auto`),
  autoCrew: (vehicleId: number) => request<Vehicle>('POST', `/api/v1/vehicles/${vehicleId}/crew/auto`),
  /** Ohne Dienstzeit rund um die Uhr. Antwort: alle geänderten Fahrzeuge. */
  setDuty: (vehicleId: number, duty: DutyHours | undefined, scope: DutyScope) =>
    request<Vehicle[]>('PUT', `/api/v1/vehicles/${vehicleId}/duty`, { ...duty, scope }),
  setDoctorPickup: (vehicleId: number, pickup: boolean) =>
    request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/doctor`, { pickup }),
  setDrone: (vehicleId: number, drone: boolean) =>
    request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/drone`, { drone }),
  setOutOfService: (vehicleId: number, outOfService: boolean) =>
    request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/service`, { outOfService }),
  relocate: (vehicleId: number, buildingId: number) =>
    request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/station`, { buildingId }),
  vehicleMissions: (vehicleId: number) => request<VehicleMission[]>('GET', `/api/v1/vehicles/${vehicleId}/missions`),
  /** Ohne `id` entsteht eine neue Vorlage. Alle AAO-Aufrufe antworten mit der ganzen Liste. */
  saveAao: (id: number | undefined, preset: Omit<AaoPreset, 'id' | 'source'> & { follow?: boolean }) =>
    request<AaoPreset[]>(id ? 'PUT' : 'POST', `/api/v1/aao${id ? `/${id}` : ''}`, preset),
  deleteAao: (id: number) => request<AaoPreset[]>('DELETE', `/api/v1/aao/${id}`),
  /** Was Verbund und Freunde freigegeben haben. */
  shareAao: (id: number, share: AaoShare) => request<AaoPreset[]>('PUT', `/api/v1/aao/${id}/share`, { share }),
  sharedAao: () => request<SharedAao[]>('GET', '/api/v1/aao/shared'),
  adoptAao: (ids: number[], follow: boolean) => request<AaoPreset[]>('POST', '/api/v1/aao/shared/adopt', { ids, follow }),
  orderAao: (ids: number[]) => request<AaoPreset[]>('PUT', '/api/v1/aao/order', { ids }),
  renameVehicle: (id: number, callsign: string) => request<Vehicle>('PATCH', `/api/v1/vehicles/${id}`, { callsign }),
  /**
   * `busy` regelt Fahrzeuge, die gerade in einem anderen eigenen Einsatz gebunden sind: Mit `followUp` kommen sie
   * danach, mit `redirect` verlassen sie ihn sofort.
   */
  alarm: (missionId: number, vehicleIds: number[], busy?: 'followUp' | 'redirect', lights = true) =>
    request<{ alarmed: number[]; queued: number[]; rejected: number[] }>('POST', `/api/v1/missions/${missionId}/alarm`, {
      vehicleIds,
      redirect: busy === 'redirect',
      followUp: busy === 'followUp',
      lights,
    }),
  /** `toChat`: auch im Verbundschat posten. */
  report: (missionId: number, text: string, toChat = false) =>
    request<void>('POST', `/api/v1/missions/${missionId}/reports`, { text, toChat }),
  unshare: (missionId: number) => request<void>('DELETE', `/api/v1/missions/${missionId}/share`),
  share: (missionId: number) => request<void>('POST', `/api/v1/missions/${missionId}/share`),
  alliance: (id: number) => request<AllianceSummary>('GET', `/api/v1/alliances/${id}`),
  searchAlliances: (query: string) =>
    request<AllianceSummary[]>('GET', `/api/v1/alliances?q=${encodeURIComponent(query)}`),
  foundAlliance: (name: string, tag: string, description: string) =>
    request<Alliance>('POST', '/api/v1/alliances', { name, tag, description }),
  applyToAlliance: (id: number, text: string) =>
    request<OwnRequest[]>('POST', `/api/v1/alliances/${id}/application`, { text }),
  /** Bewerbung zurückziehen oder Einladung ablehnen. */
  withdrawRequest: (id: number) => request<OwnRequest[]>('DELETE', `/api/v1/alliances/${id}/request`),
  joinAlliance: (id: number) => request<Alliance>('POST', `/api/v1/alliances/${id}/join`),
  allianceOverview: () => request<AllianceOverviewData>('GET', '/api/v1/alliance/overview'),
  /** Genaue Strecken für höchstens 50 Fahrzeuge, ganze (`whole`) für höchstens 5. */
  routes: (ids: number[], meters: number, whole: boolean) =>
    request<Way[]>('GET', `/api/v1/${viewedPlayer ? `admin/players/${viewedPlayer}/` : ''}routes?ids=${ids.join()}&meters=${meters}&whole=${whole}`),
  allianceMap: () => request<{ buildings: MemberBuilding[]; vehicles: Vehicle[] }>('GET', '/api/v1/alliance/map'),
  dissolveAlliance: () => request<void>('DELETE', '/api/v1/alliance'),
  saveAllianceProfile: (profile: AllianceProfile) =>
    request<Alliance>('PUT', '/api/v1/alliance/profile', profile),
  saveNotice: (text: string) => request<Alliance>('PUT', '/api/v1/alliance/notice', { text }),
  invite: (name: string) => request<Alliance>('POST', '/api/v1/alliance/invitations', { name }),
  acceptRequest: (userId: number) => request<Alliance>('POST', `/api/v1/alliance/requests/${userId}/accept`),
  /** Bewerbung ablehnen oder Einladung zurückziehen. */
  rejectRequest: (userId: number) => request<Alliance>('DELETE', `/api/v1/alliance/requests/${userId}`),
  setRank: (userId: number, rankId: number) =>
    request<Alliance>('PUT', `/api/v1/alliance/members/${userId}/rank`, { rankId }),
  /** Alle Ränge auf einmal, von oben nach unten. */
  saveRanks: (ranks: RankDraft[], known: number[]) => request<Alliance>('PUT', '/api/v1/alliance/ranks', { ranks, known }),
  uploadAllianceImage: (kind: AllianceImageKind, file: File) => upload<Alliance>(`/api/v1/alliance/images/${kind}`, file),
  removeAllianceImage: (kind: AllianceImageKind) => request<Alliance>('DELETE', `/api/v1/alliance/images/${kind}`),
  /** Mitglied entfernen, mit der eigenen Nummer austreten. */
  removeMember: (userId: number) => request<void>('DELETE', `/api/v1/alliance/members/${userId}`),
  setTax: (percent: number) => request<Alliance>('PUT', '/api/v1/alliance/tax', { percent }),
  donate: (amount: number) => request<Alliance>('POST', '/api/v1/alliance/donations', { amount }),
  treasuryEntries: (before?: number) =>
    request<TreasuryEntry[]>('GET', `/api/v1/alliance/transactions${before ? `?before=${before}` : ''}`),
  allianceAds: () => request<AdOffer>('GET', '/api/v1/alliance/ads'),
  /** `price`: der angezeigte Preis, hat er sich geändert, lehnt der Server ab. */
  bookAd: (text: string, days: number, price: number) => request<AdOffer>('POST', '/api/v1/alliance/ads', { text, days, price }),
  stopAd: (id: number) => request<AdOffer>('DELETE', `/api/v1/alliance/ads/${id}`),
  allianceFunds: () => request<AllianceFunds>('GET', '/api/v1/alliance/funds'),
  /** `stage`: die Stufe, auf die eingezahlt werden soll. Ist sie inzwischen fertig, lehnt der Server ab. */
  payProject: (kind: ProjectKind, stage: number, amount: number) => request<AllianceFunds>('POST', `/api/v1/alliance/funds/projects/${kind}`, { stage, amount }),
  buyAllianceBooster: (kind: BoosterKind, hours: number, price: number) => request<AllianceFunds>('POST', '/api/v1/alliance/funds/boosters', { kind, hours, price }),
  askGrant: (vehicleType: string, amount: number, reason: string) => request<AllianceFunds>('POST', '/api/v1/alliance/funds/grants', { vehicleType, amount, reason }),
  decideGrant: (id: number, approve: boolean) => request<AllianceFunds>('PUT', `/api/v1/alliance/funds/grants/${id}`, { approve }),
  withdrawGrant: (id: number) => request<AllianceFunds>('DELETE', `/api/v1/alliance/funds/grants/${id}`),
  setStarter: (credits: number) => request<AllianceFunds>('PUT', '/api/v1/alliance/funds/starter', { credits }),
  startGoal: (kind: GoalKind, minimum: number, pool: number, places: number) => request<AllianceFunds>('POST', '/api/v1/alliance/funds/goals', { kind, minimum, pool, places }),
  cancelGoal: (id: number) => request<AllianceFunds>('DELETE', `/api/v1/alliance/funds/goals/${id}`),
  buildForAlliance: (type: string, name: string, lat: number, lon: number) =>
    request<Building>('POST', '/api/v1/alliance/buildings', { type, name, lat, lon }),
  extendAllianceBuilding: (id: number, key: string) =>
    request<Building>('POST', `/api/v1/alliance/buildings/${id}/extensions`, { key }),
  startMajor: (template: string, lat: number, lon: number) =>
    request<{ id: number }>('POST', '/api/v1/alliance/major-missions', { template, lat, lon }),
  createStaging: (name: string, position: { lat: number; lon: number }) => request<StagingArea>('POST', '/api/v1/staging', { name, position }),
  renameStaging: (id: number, name: string) => request<StagingArea>('PATCH', `/api/v1/staging/${id}`, { name }),
  dissolveStaging: (id: number) => request<void>('DELETE', `/api/v1/staging/${id}`),
  stagingVehicles: (id: number) => request<StagingGuest[]>('GET', `/api/v1/staging/${id}/vehicles`),
  sendToStaging: (id: number, vehicleIds: number[], emergency: boolean) => request<{ sent: number[]; unmanned: number[]; rejected: number[] }>('POST', `/api/v1/staging/${id}/send`, { vehicleIds, emergency }),
  stationGaps: () => request<StationGap[]>('GET', '/api/v1/staging/gaps'),
  coverStation: (buildingId: number, vehicleId: number) => request<StagingArea>('POST', '/api/v1/staging/covers', { buildingId, vehicleId }),
  recallFromStaging: (id: number, vehicleIds: number[]) => request<void>('POST', `/api/v1/staging/${id}/recall`, { vehicleIds }),
  dropContainer: (vehicleId: number, next?: number) => request<void>('POST', `/api/v1/vehicles/${vehicleId}/container/drop`, { next }),
  containerFetchers: (id: number) => request<Record<number, number>>('GET', `/api/v1/containers/${id}/fetchers`),
  fetchContainer: (id: number, vehicleId: number) => request<{ sent: boolean }>('POST', `/api/v1/containers/${id}/fetch`, { vehicleId }),
  allianceEvents: () => request<AllianceEvents>('GET', '/api/v1/alliance/events'),
  startAllianceEvent: (plan: { name: string; lat: number; lon: number; radius: number; minutes: number; price: number }) => request<AllianceEvents>('POST', '/api/v1/alliance/events', plan),
  stopAllianceEvent: () => request<AllianceEvents>('DELETE', '/api/v1/alliance/events/running'),
  board: () => request<AllianceBoard>('GET', '/api/v1/alliance/board'),
  addDate: (date: { title: string; text: string; startsAt: string; minutes: number }) => request<AllianceBoard>('POST', '/api/v1/alliance/board/dates', date),
  answerDate: (id: number, answer: DateAnswer) => request<AllianceBoard>('PUT', `/api/v1/alliance/board/dates/${id}/answer`, { answer }),
  removeDate: (id: number) => request<AllianceBoard>('DELETE', `/api/v1/alliance/board/dates/${id}`),
  addPoll: (poll: { question: string; options: string[]; multiple: boolean; hours: number }) => request<AllianceBoard>('POST', '/api/v1/alliance/board/polls', poll),
  votePoll: (id: number, choices: number[]) => request<AllianceBoard>('PUT', `/api/v1/alliance/board/polls/${id}/vote`, { choices }),
  endPoll: (id: number) => request<AllianceBoard>('POST', `/api/v1/alliance/board/polls/${id}/end`),
  removePoll: (id: number) => request<AllianceBoard>('DELETE', `/api/v1/alliance/board/polls/${id}`),
  addTopic: (title: string, text: string) => request<ForumThread>('POST', '/api/v1/alliance/board/topics', { title, text }),
  topic: (id: number) => request<ForumThread>('GET', `/api/v1/alliance/board/topics/${id}`),
  markTopic: (id: number, pinned: boolean, closed: boolean) => request<ForumThread>('PUT', `/api/v1/alliance/board/topics/${id}`, { pinned, closed }),
  removeTopic: (id: number) => request<AllianceBoard>('DELETE', `/api/v1/alliance/board/topics/${id}`),
  replyTopic: (id: number, text: string) => request<ForumThread>('POST', `/api/v1/alliance/board/topics/${id}/posts`, { text }),
  editPost: (id: number, text: string) => request<ForumThread>('PUT', `/api/v1/alliance/board/posts/${id}`, { text }),
  removePost: (id: number) => request<{ thread?: ForumThread }>('DELETE', `/api/v1/alliance/board/posts/${id}`),
  player: (id: number) => request<PlayerCard>('GET', `/api/v1/players/${id}`),
  medals: () => request<MedalProgress[]>('GET', '/api/v1/medals'),
  plannedSites: () => request<PlannedSite[]>('GET', '/api/v1/planned-sites'),
  planSite: (type: string, name: string, lat: number, lon: number) => request<PlannedSite[]>('POST', '/api/v1/planned-sites', { type, name, lat, lon }),
  changeSite: (id: number, name: string, lat: number, lon: number) => request<PlannedSite[]>('PUT', `/api/v1/planned-sites/${id}`, { name, lat, lon }),
  removeSite: (id: number) => request<PlannedSite[]>('DELETE', `/api/v1/planned-sites/${id}`),
  blueprints: () => request<Blueprint[]>('GET', '/api/v1/blueprints'),
  readStation: (text: string, type?: string) => request<StationReading>('POST', '/api/v1/blueprints/read', { text, type }),
  draftStation: (wish: StationWish) => request<StationDraft>('POST', '/api/v1/blueprints/draft', wish),
  startBlueprint: (name: string, keep: number, plan: StationWish) => request<Building>('POST', '/api/v1/blueprints', { name, keep, plan }),
  planBlueprint: (name: string, keep: number, plan: StationWish, replaces?: number) => request<PlannedSite[]>('POST', '/api/v1/blueprints/sites', { start: { name, keep, plan }, replaces }),
  changeBlueprint: (id: number, paused: boolean, keep: number) => request<Blueprint[]>('PUT', `/api/v1/blueprints/${id}`, { paused, keep }),
  skipBlueprintStep: (id: number, key: string) => request<Blueprint[]>('DELETE', `/api/v1/blueprints/${id}/steps/${key}`),
  cancelBlueprint: (id: number) => request<Blueprint[]>('DELETE', `/api/v1/blueprints/${id}`),
  market: () => request<Market>('GET', '/api/v1/market'),
  priceRange: (vehicleId: number) => request<PriceRange>('GET', `/api/v1/market/range/${vehicleId}`),
  offerVehicle: (offer: { vehicleId: number; kind: 'SALE' | 'LOAN'; buyerId: number | null; price: number; days: number }) => request<Market>('POST', '/api/v1/market/offers', offer),
  withdrawOffer: (id: number) => request<Market>('DELETE', `/api/v1/market/offers/${id}`),
  acceptOffer: (id: number, buildingId: number, price: number) => request<Market>('POST', `/api/v1/market/offers/${id}/accept`, { buildingId, price }),
  endLoan: (vehicleId: number) => request<Market>('DELETE', `/api/v1/market/loans/${vehicleId}`),
  clinics: () => request<ClinicOverview[]>('GET', '/api/v1/clinics'),
  clinic: (id: number) => request<ClinicDetail>('GET', `/api/v1/clinics/${id}`),
  closeClinic: (id: number, minutes: number) => request<ClinicDetail>('PUT', `/api/v1/clinics/${id}/closure`, { minutes }),
  openClinic: (id: number) => request<ClinicDetail>('DELETE', `/api/v1/clinics/${id}/closure`),
  clinicGroups: () => request<ClinicGroup[]>('GET', '/api/v1/clinics/groups'),
  saveClinicGroup: (id: number | undefined, name: string, clinics: number[]) => request<ClinicGroup[]>(id ? 'PUT' : 'POST', `/api/v1/clinics/groups${id ? `/${id}` : ''}`, { name, clinics }),
  dissolveClinicGroup: (id: number) => request<ClinicGroup[]>('DELETE', `/api/v1/clinics/groups/${id}`),
  bank: () => request<Bank>('GET', '/api/v1/bank'),
  takeCredit: (amount: number, days: number) => request<Bank>('POST', '/api/v1/bank/credit', { amount, days }),
  payOffCredit: (amount: number) => request<Bank>('POST', '/api/v1/bank/payoff', { amount }),
  friends: () => request<Friend[]>('GET', '/api/v1/friends'),
  askFriend: (name: string) => request<Friend[]>('POST', '/api/v1/friends', { name }),
  befriend: (id: number) => request<Friend[]>('POST', `/api/v1/friends/${id}`),
  unfriend: (id: number) => request<Friend[]>('DELETE', `/api/v1/friends/${id}`),
  abortMajor: (id: number) => request<void>('DELETE', `/api/v1/alliance/major-missions/${id}`),
  chat: (text: string, recipientId?: number) => request<void>('POST', '/api/v1/chat', { text, recipientId }),
  deleteChat: (id: number) => request<void>('DELETE', `/api/v1/chat/${id}`),
  reportChat: (id: number) => request<void>('POST', `/api/v1/chat/${id}/report`),
  recall: (missionId: number, vehicleIds: number[]) =>
    request<void>('POST', `/api/v1/missions/${missionId}/recall`, { vehicleIds }),
  travelTimes: (missionId: number, lights = true) => request<TravelTime[]>('GET', `/api/v1/missions/${missionId}/travel-times?lights=${lights}`),
  /** Bleibt nach diesem Brand ein Löschfahrzeug als Brandwache? */
  setFireWatch: (missionId: number, on: boolean) => request<void>('PUT', `/api/v1/missions/${missionId}/fire-watch`, { on }),
  /** Schickt eigene Fahrzeuge heim, die am Einsatz niemand mehr braucht. */
  recallSurplus: (missionId: number) => request<{ vehicles: number }>('POST', `/api/v1/missions/${missionId}/recall-surplus`),
  weather: (at: { lat: number; lon: number }) => request<WeatherNow>('GET', `/api/v1/weather?lat=${at.lat}&lon=${at.lon}`),
  pair: (vehicleId: number, partnerId?: number) => request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/partner`, { partnerId }),
  serviceVehicle: (vehicleId: number) => request<Vehicle>('POST', `/api/v1/vehicles/${vehicleId}/service`),
  reserve: (vehicleId: number, reserve: boolean) => request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/reserve`, { reserve }),
  /** Voralarm für Fahrzeuge auf der Wache, `on: false` hebt ihn auf. Antwort: die geänderten Fahrzeuge. */
  prealert: (vehicleIds: number[], on: boolean) => request<Vehicle[]>('PUT', '/api/v1/vehicles/prealert', { vehicleIds, on }),
  standby: (vehicleId: number, standby: boolean) => request<Vehicle>('PUT', `/api/v1/vehicles/${vehicleId}/standby`, { standby }),
  recording,
  answerCall: (missionId: number) => request<void>('POST', `/api/v1/missions/${missionId}/call/answer`),
  saveProtocol: (missionId: number, fields: Protocol) =>
    request<void>('PUT', `/api/v1/missions/${missionId}/call/protocol`, { fields }),
  /** Angekündigte Lagemeldung anhören. Sie kommt als Funkmeldung und steht im Einsatzverlauf. */
  answerRadio: (messageId: number) => request<void>('POST', `/api/v1/radio/${messageId}/answer`),
  answerCrew: (id: number) => request<CrewCall>('POST', `/api/v1/crew-calls/${id}/answer`),
  tellCrew: (id: number, text: string) => request<CrewCall>('POST', `/api/v1/crew-calls/${id}/say`, { text }),
  hangUpCrew: (id: number) => request<void>('DELETE', `/api/v1/crew-calls/${id}`),
  askCaller: (missionId: number, question: CallQuestion) =>
    request<void>('POST', `/api/v1/missions/${missionId}/call/questions`, { question }),
  /** Eigene Worte an den Anrufer. */
  tellCaller: (missionId: number, text: string) => request<void>('POST', `/api/v1/missions/${missionId}/call/talk`, { text }),
  sounds: () => request<SoundsOverview>('GET', '/api/v1/sounds'),
  activeSounds: () => request<{ packId?: number | null; content: SoundContent }>('GET', '/api/v1/sounds/active'),
  /** @param pack Pack eines anderen, an dem man mitarbeitet */
  uploadSound: (name: string, file: File, pack?: number) =>
    upload<{ id: string; overview: SoundsOverview }>(`/api/v1/sounds/files?${new URLSearchParams({ name, ...(pack ? { pack: String(pack) } : {}) })}`, file),
  deleteSound: (id: string) => request<SoundsOverview>('DELETE', `/api/v1/sounds/files/${id}`),
  createSoundPack: (name: string) => request<{ id: number; overview: SoundsOverview }>('POST', '/api/v1/sounds/packs', { name }),
  saveSoundPack: (id: number, pack: { name: string; description: string; content: SoundContent; base?: string }) =>
    request<SoundsOverview>('PUT', `/api/v1/sounds/packs/${id}`, pack),
  deleteSoundPack: (id: number) => request<SoundsOverview>('DELETE', `/api/v1/sounds/packs/${id}`),
  inviteToSoundPack: (id: number, name: string) => request<SoundsOverview>('POST', `/api/v1/sounds/packs/${id}/members`, { name }),
  removeFromSoundPack: (id: number, member: number) => request<SoundsOverview>('DELETE', `/api/v1/sounds/packs/${id}/members/${member}`),
  submitSoundPack: (id: number) => request<SoundsOverview>('POST', `/api/v1/sounds/packs/${id}/submission`, { rights: true }),
  withdrawSoundPack: (id: number) => request<SoundsOverview>('DELETE', `/api/v1/sounds/packs/${id}/submission`),
  chooseSoundPack: (packId: number | null) => request<SoundsOverview>('PUT', '/api/v1/sounds/choice', { packId }),
  soundGallery: (q: string, page: number) =>
    request<SoundGalleryEntry[]>('GET', `/api/v1/sounds/gallery?${new URLSearchParams({ q, page: String(page) })}`),
  adoptSoundPack: (id: number) => request<SoundsOverview>('POST', `/api/v1/sounds/gallery/${id}/adoption`),
  dropSoundPack: (id: number) => request<SoundsOverview>('DELETE', `/api/v1/sounds/gallery/${id}/adoption`),
  reportSoundPack: (packId: number, reason: string) => request<void>('POST', '/api/v1/sounds/reports', { packId, reason }),
  graphics: () => request<GraphicsOverview>('GET', '/api/v1/graphics'),
  testDrive: (lat: number, lon: number, vehicle: string) => request<Route>('GET', `/api/v1/graphics/drive?${new URLSearchParams({ lat: String(lat), lon: String(lon), vehicle })}`),
  designs: () => request<Designs>('GET', '/api/v1/graphics/designs'),
  /** @param pack Pack eines anderen, an dem man mitarbeitet */
  uploadGraphic: (kind: ImageKind, name: string, file: File, pack?: number) =>
    upload<{ id: string; overview: GraphicsOverview }>(`/api/v1/graphics/images?${new URLSearchParams({ kind, name, ...(pack ? { pack: String(pack) } : {}) })}`, file),
  searchImages: (kind: ImageKind, q: string, page: number) => request<FoundImage[]>('GET', `/api/v1/graphics/search?${new URLSearchParams({ kind, q, page: String(page) })}`),
  takeImage: (id: string, pack?: number) => request<{ id: string; overview: GraphicsOverview }>('POST', `/api/v1/graphics/search/${id}/copy${pack ? `?pack=${pack}` : ''}`),
  shareImage: (id: string, name: string) => request<GraphicsOverview>('POST', `/api/v1/graphics/images/${id}/share`, { rights: true, name }),
  unshareImage: (id: string) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/images/${id}/share`),
  deleteGraphic: (id: string) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/images/${id}`),
  createPack: (name: string) => request<{ id: number; overview: GraphicsOverview }>('POST', '/api/v1/graphics/packs', { name }),
  savePack: (id: number, pack: { name: string; description: string; content: PackContent; base?: string }) =>
    request<GraphicsOverview>('PUT', `/api/v1/graphics/packs/${id}`, pack),
  deletePack: (id: number) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/packs/${id}`),
  inviteToPack: (id: number, name: string) => request<GraphicsOverview>('POST', `/api/v1/graphics/packs/${id}/members`, { name }),
  removeFromPack: (id: number, member: number) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/packs/${id}/members/${member}`),
  submitPack: (id: number) => request<GraphicsOverview>('POST', `/api/v1/graphics/packs/${id}/submission`, { rights: true }),
  withdrawPack: (id: number) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/packs/${id}/submission`),
  choosePack: (packId: number | null) => request<GraphicsOverview>('PUT', '/api/v1/graphics/choice', { packId }),
  alignStations: () => request<GraphicsOverview>('DELETE', '/api/v1/graphics/stations/packs'),
  designStation: ({ buildingId, ...design }: StationDesign) =>
    request<GraphicsOverview>('PUT', `/api/v1/graphics/stations/${buildingId}`, design),
  gallery: (q: string, page: number) =>
    request<GalleryEntry[]>('GET', `/api/v1/graphics/gallery?${new URLSearchParams({ q, page: String(page) })}`),
  adoptPack: (id: number) => request<GraphicsOverview>('POST', `/api/v1/graphics/gallery/${id}/adoption`),
  dropPack: (id: number) => request<GraphicsOverview>('DELETE', `/api/v1/graphics/gallery/${id}/adoption`),
  reportGraphics: (target: { userId: number } | { packId: number }, reason: string) =>
    request<void>('POST', '/api/v1/graphics/reports', { ...target, reason }),
  classifyCall: (missionId: number, template: string) =>
    request<void>('POST', `/api/v1/missions/${missionId}/call/classification`, { template }),
  stationSummaries: (days: 1 | 7 | 30) => request<StationSummary[]>('GET', `/api/v1/statistics/stations?days=${days}`),
  stationStatistics: (id: number, days: 1 | 7 | 30) => request<StationDetail>('GET', `/api/v1/statistics/stations/${id}?days=${days}`),
  activity: (days: 1 | 7 | 30) => request<Activity>('GET', `/api/v1/statistics/activity?days=${days}`),
  online: () => request<Online>('GET', '/api/v1/online'),
  statistics: (days: 1 | 7 | 30) => request<Statistics>('GET', `/api/v1/statistics?days=${days}`),
  coverage: (minutes: number, org: Org | '') =>
    request<Coverage>('GET', `/api/v1/coverage?minutes=${minutes}${org && `&org=${org}`}`),
}
