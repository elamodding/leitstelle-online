import { request, requestFile, upload } from '@/lib/api'
import type { OwnMissionEntry, OwnVideos, AllianceBoard, EarnedMedal, ForumPost, HolidayKey, Medal, AllianceAd, AllianceEvents, AllianceFunds, AllianceImageKind, AllianceProfile as OwnProfile, RankDraft as AllianceRankDraft, Article, Booster, Building, CreatorPlan, DutyHours, GalleryEntry, SoundGalleryEntry, GameEvent, GlobalSchool, Gift, PersonKind, ProjectKind, Ticket, TicketImage, TicketState, SpecialReward, StagingArea, TicketThread, Transaction, RefitKind, Vehicle } from '@/lib/types'
import type { InsightChoices, Report } from './insights'
import type {
  ForumBoardAdmin, ForumDraft, ForumState, WikiDraft, WikiHits, WikiState, PostCase, SubsiteState, AdminPopup, AllianceFilter, AllianceSearch, PlayerBalance, PlayerFilter, VideoState, VideoUsage, AdminOverview, AdminTask, PlayerSearch, SearchHit, OwnMissionWork,
  Account, Address, AdminDevice, AdminSession, HolidayOverview, HolidayPlan, GlobalArea, GlobalSchoolDraft, AiAttempt, AiState, SpeechChoices, SpeechState, LoginsState, SiteState, MailState, MilestoneOverview, MilestonePlan, MedalOverview, QuestAdminOverview, QuestPlan, NewsletterAdmin, RadioLines, DiscordGiveaway, DiscordQuestion, QuestionTrial, DiscordMode, DiscordOptions, DiscordPortal, DiscordState, DiscordTikTok, ServerUsage, UsageSample, AllianceDetail, AllianceImage, AllianceRow, Announcement, AuditEntry, BoosterGrant, BoosterOverview, CreatorAdminCode, CreatorOverview, CreatorPlayer, BulkOverview, BulkRequest,
  Callsigns, CallsignScheme, Choices, Communication, ContentData, ContentItem, ContentKind, ContentVersion, DashboardData,
  DeployRequest, Deployment, Economy, EventDraft, EventRow, EventTemplate, GraphicsWork, SoundsWork, Icon, IpBlock, Login, LoginKind,
  MeasureRequest, MessageCase, MissionContent, MissionDetail, ModerationWaiting, Named, Permission, PlayerDetail, PlayerRow,
  Position, ProfileCase, Release, Requirement, Restrictions, Role, ServerLog, ServerState, Setting, SettingValues, Situation, Suspicion, SystemOverview,
  RankDraft, RankOverview, StaffRole, Team, TextList, TicketCounts, TicketFilter, TicketOptions, TicketPresence, TicketTemplate, TicketValues, UploadedImage, UploadedSound,
} from './types'

const ROOT = '/api/v1/admin'
const get = <T>(path: string) => request<T>('GET', ROOT + path)
const post = <T = void>(path: string, body?: unknown) => request<T>('POST', ROOT + path, body)
const put = <T = void>(path: string, body: unknown) => request<T>('PUT', ROOT + path, body)
const remove = <T = void>(path: string) => request<T>('DELETE', ROOT + path)

/** Suchtext und Seitenzahl als Adressteil, leere Werte entfallen. */
export function query(values: Record<string, string | number | boolean | undefined>): string {
  const text = new URLSearchParams(Object.entries(values)
    .filter(([, v]) => v !== undefined && v !== '').map(([k, v]) => [k, String(v)])).toString()
  return text ? `?${text}` : ''
}

/** Wie im Spiel, dazu der Aushang. */
export type AllianceProfile = OwnProfile & { notice: string }

export const adminApi = {
  session: () => get<AdminSession>('/session'),
  setup: (password: string) => post<{ secret: string; uri: string }>('/session/setup', { password }),
  verify: (code: string, remember: boolean) => post<AdminSession>('/session/verify', { code, remember }),
  devices: () => get<AdminDevice[]>('/devices'),
  /** Ohne Nummer alle. */
  forgetDevice: (id?: number) => remove(id === undefined ? '/devices' : `/devices/${id}`),
  forgetDevicesOf: (user: number) => remove(`/team/${user}/devices`),
  leave: () => remove('/session'),
  choices: () => get<Choices>('/choices'),
  targets: (q: string) => get<{ players: Named[]; alliances: Named[] }>(`/targets${query({ q })}`),
  dashboard: () => get<DashboardData>('/dashboard'),
  overview: () => get<AdminOverview>('/overview'),
  tasks: () => get<AdminTask[]>('/tasks'),
  search: (q: string) => get<SearchHit[]>(`/search${query({ q })}`),
  insights: () => get<InsightChoices>('/insights'),
  /** `undefined`, solange der Server noch rechnet. */
  insight: (topic: string, days: number, fresh: boolean) => get<Report | undefined>(`/insights/${topic}${query({ days, fresh: fresh || undefined })}`),

  live: () => get<Situation>('/live'),
  deployments: () => get<Deployment[]>('/deployments'),
  deploy: (body: DeployRequest) => post<{ id: number; recipients: number }>('/deployments', body),
  cancelDeployment: (id: number) => remove(`/deployments/${id}`),
  staging: () => get<GlobalArea[]>('/staging'),
  createStaging: (body: { name: string; position: Position; missionId?: number }) => post<StagingArea>('/staging', body),
  editStaging: (id: number, body: { name: string; keep: boolean }) => put<void>(`/staging/${id}`, body),
  dissolveStaging: (id: number) => remove(`/staging/${id}`),
  assignStaging: (missionId: number, stagingId?: number) => put<void>(`/missions/${missionId}/staging`, { stagingId }),
  mission: (id: number) => get<MissionDetail>(`/missions/${id}`),
  setRequirements: (id: number, requirements: Requirement[]) => put(`/missions/${id}/requirements`, { requirements }),
  escalate: (id: number, template: string) => post(`/missions/${id}/escalate`, { template }),
  addPersons: (id: number, body: { kind: PersonKind; count: number; department?: string; needsDoctor: boolean; needsTransport: boolean }) =>
    post(`/missions/${id}/persons`, body),
  finishMission: (id: number, reward: boolean) => post(`/missions/${id}/finish`, { reward }),
  deleteMission: (id: number) => remove(`/missions/${id}`),

  players: (search: PlayerSearch) => get<PlayerRow[]>(`/players${query({ ...search })}`),
  player: (id: number) => get<PlayerDetail>(`/players/${id}`),
  playerCounts: (q: string) => get<Record<PlayerFilter, number>>(`/players/counts${query({ q })}`),
  playerTransactions: (id: number, filter: { q?: string; sign?: number; before?: number }) =>
    get<Transaction[]>(`/players/${id}/transactions${query(filter)}`),
  playerBalance: (id: number) => get<PlayerBalance>(`/players/${id}/balance`),
  playerTickets: (id: number) => get<Ticket[]>(`/tickets/players/${id}`),
  money: (id: number, body: { mode: 'ADD' | 'SUBTRACT' | 'SET'; amount: number; reason: string }) =>
    post<Account>(`/players/${id}/money`, body),
  saveAccount: (id: number, body: Restrictions & { before: Restrictions }) =>
    put<Account>(`/players/${id}/account`, body),
  saveLogin: (id: number, name: string, email: string) => put<Account>(`/players/${id}/login`, { name, email }),
  newPassword: (id: number) => post<{ password: string }>(`/players/${id}/password`),
  message: (id: number, title: string, text: string) => post(`/players/${id}/messages`, { title, text }),
  deletePlayer: (id: number) => remove(`/players/${id}`),
  createMember: (login: { name: string; email: string }, role: Role) =>
    post<{ id: number; password: string }>('/team/members', { login, role }),
  setRole: (id: number, role: Role) => put(`/players/${id}/role`, { role }),
  resetSecondFactor: (id: number) => remove(`/players/${id}/second-factor`),

  addBuilding: (body: { userId?: number; allianceId?: number; type: string; name: string } & Position) =>
    post<Building>('/buildings', body),
  saveBuilding: (id: number, body: { name: string; level: number; extensions: string[] }) =>
    put<Building>(`/buildings/${id}`, body),
  moveBuilding: (id: number, position: Position) => put<Building>(`/buildings/${id}/position`, position),
  assignCenter: (id: number, centerId?: number) => put<Building>(`/buildings/${id}/center`, { centerId }),
  deleteBuilding: (id: number) => remove(`/buildings/${id}`),
  addVehicle: (buildingId: number, type: string) => post<Vehicle>('/vehicles', { buildingId, type }),
  renameVehicle: (id: number, callsign: string) => put<Vehicle>(`/vehicles/${id}/callsign`, { callsign }),
  relocateVehicle: (id: number, buildingId: number) => put<Vehicle>(`/vehicles/${id}/station`, { buildingId }),
  setDuty: (id: number, duty: DutyHours | undefined) => put<Vehicle>(`/vehicles/${id}/duty`, { ...duty }),
  refitVehicle: (id: number, levels: Partial<Record<RefitKind, number>>) => put<Vehicle>(`/vehicles/${id}/refits`, levels),
  recallVehicle: (id: number) => post(`/vehicles/${id}/recall`),
  resetVehicle: (id: number) => post(`/vehicles/${id}/reset`),
  deleteVehicle: (id: number) => remove(`/vehicles/${id}`),
  addEquipment: (buildingId: number, type: string) => post<Building>('/equipment', { buildingId, type }),
  /** Ohne Fahrzeug wird abgeladen. */
  loadEquipment: (buildingId: number, id: number, vehicleId?: number) =>
    put<Building>(`/buildings/${buildingId}/equipment/${id}/vehicle`, { vehicleId }),
  deleteEquipment: (buildingId: number, id: number) => remove(`/buildings/${buildingId}/equipment/${id}`),
  addPersonnel: (buildingId: number, count: number, trainings: string[]) =>
    post('/personnel', { buildingId, count, trainings }),
  teach: (id: number, training: string, ids?: number[]) =>
    post<{ count: number }>(`/players/${id}/trainings`, { training, ids }),
  finishCourses: (id: number) => post<{ count: number }>(`/players/${id}/courses/finish`),

  alliances: (search: AllianceSearch) => get<AllianceRow[]>(`/alliances${query({ ...search })}`),
  allianceCounts: (q: string) => get<Record<AllianceFilter, number>>(`/alliances/counts${query({ q })}`),
  allianceAds: () => get<AllianceAd[]>('/alliance-ads'),
  stopAd: (id: number, refund: boolean, reason: string) => post(`/alliance-ads/${id}/stop`, { refund, reason }),
  alliance: (id: number) => get<AllianceDetail>(`/alliances/${id}`),
  createAlliance: (body: { name: string; tag: string; description: string; leaderId: number }) =>
    post<{ id: number }>('/alliances', body),
  saveAlliance: (id: number, body: AllianceProfile) => put(`/alliances/${id}`, body),
  addMember: (id: number, userId: number) => post(`/alliances/${id}/members`, { userId }),
  setRank: (userId: number, rankId: number) => put(`/players/${userId}/rank`, { rankId }),
  saveAllianceRanks: (id: number, ranks: AllianceRankDraft[], known: number[]) => put(`/alliances/${id}/ranks`, { ranks, known }),
  uploadAllianceImage: (id: number, kind: AllianceImageKind, file: File) => upload<void>(`${ROOT}/alliances/${id}/images/${kind}`, file),
  removeAllianceImage: (id: number, kind: AllianceImageKind) => remove(`/alliances/${id}/images/${kind}`),
  removeMember: (userId: number) => remove(`/players/${userId}/alliance`),
  bookTreasury: (id: number, amount: number, set: boolean, reason: string) =>
    post(`/alliances/${id}/treasury`, { amount, set, reason }),
  allianceEvents: (id: number) => get<AllianceEvents>(`/alliances/${id}/events`),
  startAllianceEvent: (id: number, plan: { name: string; lat: number; lon: number; radius: number; minutes: number }) => post<AllianceEvents>(`/alliances/${id}/events`, plan),
  allianceFunds: (id: number) => get<AllianceFunds>(`/alliances/${id}/funds`),
  setProjectStage: (id: number, kind: ProjectKind, stage: number) => put(`/alliances/${id}/funds/projects/${kind}`, { stage }),
  cancelGrant: (id: number, grant: number) => remove(`/alliances/${id}/funds/grants/${grant}`),
  cancelGoal: (id: number, goal: number) => remove(`/alliances/${id}/funds/goals/${goal}`),
  stopAllianceEvent: (id: number) => remove(`/alliances/${id}/events/running`),
  allianceBoard: (id: number) => get<AllianceBoard>(`/alliances/${id}/board`),
  alliancePosts: (id: number, topic: number) => get<ForumPost[]>(`/alliances/${id}/board/topics/${topic}`),
  removeFromBoard: (id: number, kind: string, item: number) => remove<AllianceBoard>(`/alliances/${id}/board/${kind}/${item}`),
  setTax: (id: number, percent: number) => put(`/alliances/${id}/tax`, { percent }),
  dissolveAlliance: (id: number) => remove(`/alliances/${id}`),
  mergeAlliance: (id: number, sourceId: number) => post(`/alliances/${id}/merge`, { sourceId }),

  bulk: () => get<BulkOverview[]>('/bulk'),
  bulkCount: (action: BulkRequest['action'], allianceId?: number) => get<{ count: number }>(`/bulk/count${query({ action, allianceId })}`),
  startBulk: (body: BulkRequest) => post<{ id: number }>('/bulk', body),

  content: (kind: ContentKind) => get<ContentItem[]>(`/content/${kind}`),
  exportContent: (kind: ContentKind) => get<ContentData[]>(`/content/${kind}/export`),
  contentVersions: (kind: ContentKind, key: string) => get<ContentVersion[]>(`/content/${kind}/${key}/versions`),
  saveContent: (kind: ContentKind, data: ContentData, active: boolean) =>
    put(`/content/${kind}/${data.key}`, { data, active }),
  importContent: (kind: ContentKind, items: ContentData[]) =>
    post<{ count: number }>(`/content/${kind}/import`, { items }),
  bulkContent: (kind: ContentKind, body: { keys: string[]; creditsPercent?: number; active?: boolean }) =>
    post<{ count: number }>(`/content/${kind}/bulk`, body),
  testMission: (data: MissionContent, position?: Position) =>
    post('/content/mission-templates/test', { data, position }),
  deleteContent: (kind: ContentKind, key: string) => remove(`/content/${kind}/${key}`),

  economy: () => get<Economy>('/economy'),
  saveEconomy: (values: SettingValues) => put<Setting[]>('/economy', values),

  boosters: () => get<BoosterOverview>('/boosters'),
  playerBoosters: (id: number) => get<Booster[]>(`/boosters/players/${id}`),
  grantBoosters: (grant: BoosterGrant) => post<{ players: number }>('/boosters', grant),
  withdrawBooster: (id: number) => remove(`/boosters/${id}`),
  saveSpecial: (id: number, reward: Omit<SpecialReward, 'id'>) => put<SpecialReward>(`/boosters/specials/${id}`, reward),
  globalSchools: () => get<GlobalSchool[]>('/global-schools'),
  saveGlobalSchool: (id: number | undefined, school: GlobalSchoolDraft) =>
    id === undefined ? post<GlobalSchool>('/global-schools', school) : put<GlobalSchool>(`/global-schools/${id}`, school),
  deleteGlobalSchool: (id: number) => remove<void>(`/global-schools/${id}`),
  medals: () => get<MedalOverview>('/medals'),
  saveMedals: (medals: Medal[]) => put<MedalOverview>('/medals', { medals }),
  resetMedals: () => remove<MedalOverview>('/medals'),
  playerMedals: (id: number) => get<EarnedMedal[]>(`/medals/players/${id}`),
  giveMedal: (id: number, key: string) => post<EarnedMedal[]>(`/medals/players/${id}/${key}`),
  takeMedal: (id: number, key: string) => remove<EarnedMedal[]>(`/medals/players/${id}/${key}`),
  quests: () => get<QuestAdminOverview>('/quests'),
  saveQuests: (plan: QuestPlan) => put<QuestAdminOverview>('/quests', plan),
  resetQuests: () => remove<QuestAdminOverview>('/quests'),
  holidays: () => get<HolidayOverview>('/holidays'),
  saveHoliday: (key: HolidayKey, plan: HolidayPlan) => put<HolidayOverview>(`/holidays/${key}`, plan),
  resetHoliday: (key: HolidayKey) => remove<HolidayOverview>(`/holidays/${key}`),
  milestones: () => get<MilestoneOverview>('/milestones'),
  saveMilestones: (plan: MilestonePlan) => put<MilestoneOverview>('/milestones', plan),
  resetMilestones: () => remove<MilestoneOverview>('/milestones'),
  creators: () => get<CreatorOverview>('/creators'),
  saveCreator: (id: number, code: Pick<CreatorAdminCode, 'code' | 'userId' | 'active' | 'note' | 'plan'>) => put<CreatorAdminCode>(`/creators/${id}`, code),
  activateCreator: (id: number, active: boolean) => put<CreatorAdminCode>(`/creators/${id}/active`, { active }),
  deleteCreator: (id: number) => remove(`/creators/${id}`),
  saveCreatorPlan: (plan: CreatorPlan) => put<CreatorPlan>('/creators/plan', plan),
  creatorPlayers: (id: number) => get<CreatorPlayer[]>(`/creators/${id}/players`),
  discountCreator: (id: number, userId: number) => remove(`/creators/${id}/players/${userId}`),
  deleteSpecial: (id: number) => remove(`/boosters/specials/${id}`),
  events: () => get<{ events: EventRow[]; templates: EventTemplate[] }>('/events'),
  /** Mit Nummer 0 entsteht ein neues Event. Das gilt ebenso für Ankündigungen und Neuigkeiten. */
  saveEvent: (id: number, event: EventDraft) => put<GameEvent>(`/events/${id}`, event),
  deleteEvent: (id: number) => remove(`/events/${id}`),

  waiting: (after?: number) => get<ModerationWaiting>(`/moderation/waiting${after === undefined ? '' : `?after=${after}`}`),
  reports: () => get<{ messages: MessageCase[]; profiles: ProfileCase[]; posts: PostCase[] }>('/moderation/reports'),
  resolvePost: (id: number, body: MeasureRequest) => post(`/moderation/posts/${id}/resolve`, body),
  resolveMessage: (id: number, body: MeasureRequest) => post(`/moderation/messages/${id}/resolve`, body),
  resolveProfile: (userId: number, body: MeasureRequest) => post(`/moderation/profiles/${userId}/resolve`, body),
  measure: (userId: number, body: MeasureRequest) => post(`/moderation/players/${userId}`, body),
  deleteWarning: (userId: number, id: number) => remove(`/moderation/players/${userId}/warnings/${id}`),
  ownMissions: () => get<OwnMissionWork>('/moderation/own-missions'),
  publishedMissions: (q: string, org: string, page: number) =>
    get<{ missions: OwnMissionEntry[]; blocked: number[] }>(`/moderation/own-missions/published${query({ q, org, page })}`),
  approveMission: (id: number, base: string, data?: MissionContent) => post(`/moderation/own-missions/${id}/approve`, { base, data }),
  editPublishedMission: (id: number, base: string, data: MissionContent) => put(`/moderation/own-missions/${id}`, { base, data }),
  rejectMission: (id: number, reason: string) => post(`/moderation/own-missions/${id}/reject`, { reason }),
  removeMission: (id: number, reason: string) => post(`/moderation/own-missions/${id}/remove`, { reason }),
  askMissionConsent: (id: number) => post(`/moderation/own-missions/${id}/consent`),
  takeOverMission: (id: number, base: string) => post(`/moderation/own-missions/${id}/game`, { base }),
  closeMissionReports: (id: number) => remove(`/moderation/own-missions/${id}/reports`),
  blockMissionAuthor: (id: number, blocked: boolean, reason: string) => put(`/moderation/own-missions/players/${id}/block`, { blocked, reason }),
  sounds: () => get<SoundsWork>('/moderation/sounds'),
  publishedSoundPacks: (q: string, page: number) => get<SoundGalleryEntry[]>(`/moderation/sounds/packs${query({ q, page })}`),
  approveSoundPack: (id: number) => post(`/moderation/sounds/packs/${id}/approve`),
  rejectSoundPack: (id: number, reason: string) => post(`/moderation/sounds/packs/${id}/reject`, { reason }),
  removeSoundPack: (id: number, reason: string) => post(`/moderation/sounds/packs/${id}/remove`, { reason }),
  playerSounds: (q: string, page: number) => get<UploadedSound[]>(`/moderation/sounds/files${query({ q, page })}`),
  deletePlayerSound: (id: string, reason: string) => post(`/moderation/sounds/files/${id}/delete`, { reason }),
  closeSoundReport: (pack: number) => remove(`/moderation/sounds/reports/${pack}`),
  graphics: () => get<GraphicsWork>('/moderation/graphics'),
  publishedPacks: (q: string, page: number) => get<GalleryEntry[]>(`/moderation/graphics/packs${query({ q, page })}`),
  approvePack: (id: number) => post(`/moderation/graphics/packs/${id}/approve`),
  rejectPack: (id: number, reason: string) => post(`/moderation/graphics/packs/${id}/reject`, { reason }),
  removePack: (id: number, reason: string) => post(`/moderation/graphics/packs/${id}/remove`, { reason }),
  playerImages: (q: string, user: number, page: number) => get<UploadedImage[]>(`/moderation/graphics/images${query({ q, user, page })}`),
  approveImage: (id: string) => post(`/moderation/graphics/images/${id}/approve`),
  rejectImage: (id: string, reason: string) => post(`/moderation/graphics/images/${id}/reject`, { reason }),
  deletePlayerImage: (id: string, reason: string) => post(`/moderation/graphics/images/${id}/delete`, { reason }),
  allianceImages: (q: string, page: number) => get<AllianceImage[]>(`/moderation/graphics/alliance-images${query({ q, page })}`),
  deleteAllianceImage: (id: string, reason: string) => post(`/moderation/graphics/alliance-images/${id}/delete`, { reason }),
  blockDesigner: (id: number, blocked: boolean, reason: string) => put(`/moderation/graphics/players/${id}/block`, { blocked, reason }),
  closeGraphicsReport: ({ userId, packId }: { userId?: number | null; packId?: number | null }) =>
    remove(`/moderation/graphics/reports${query({ user: userId ?? undefined, pack: packId ?? undefined })}`),
  words: () => get<string[]>('/moderation/words'),
  saveWords: (words: string[]) => put<string[]>('/moderation/words', { words }),

  communication: () => get<Communication>('/communication'),
  allianceNames: (q: string) =>
    get<(Named & { tag: string })[]>(`/communication/alliances${query({ q })}`),
  saveAnnouncement: (id: number, body: Omit<Announcement, 'id' | 'alliance'>) =>
    put<Announcement>(`/communication/announcements/${id}`, body),
  deleteAnnouncement: (id: number) => remove(`/communication/announcements/${id}`),
  savePopup: (id: number, body: Omit<AdminPopup, 'id' | 'alliance' | 'reach' | 'read'> & { again: boolean }) => put<AdminPopup>(`/communication/popups/${id}`, body),
  wiki: () => get<WikiState>('/wiki'),
  wikiOptions: (body: WikiState['options']) => put<WikiState>('/wiki/options', body),
  wikiAddress: (body: { address: string; shown: string }) => put<WikiState>('/wiki/address', body),
  checkWiki: () => post<SubsiteState>('/wiki/address/check'),
  wikiSearch: (q: string) => get<WikiHits[]>(`/wiki/search${query({ q })}`),
  addWikiArticle: (body: WikiDraft) => post('/wiki/articles', body),
  saveWikiArticle: (id: number, body: WikiDraft) => put(`/wiki/articles/${id}`, body),
  deleteWikiArticle: (id: number) => remove(`/wiki/articles/${id}`),
  forum: () => get<ForumState>('/forum'),
  forumOptions: (body: ForumState['options']) => put<ForumState>('/forum/options', body),
  forumAddress: (body: { address: string; shown: string }) => put<ForumState>('/forum/address', body),
  checkForum: () => post<SubsiteState>('/forum/address/check'),
  addForumBoard: (body: ForumDraft) => post<ForumBoardAdmin>('/forum/boards', body),
  saveForumBoard: (id: number, body: ForumDraft) => put<ForumBoardAdmin>(`/forum/boards/${id}`, body),
  orderForum: (ids: number[]) => post('/forum/boards/order', { ids }),
  deleteForumBoard: (id: number, into: number | undefined, topics: number) => remove(`/forum/boards/${id}${query({ into, topics })}`),
  deletePopup: (id: number) => remove(`/communication/popups/${id}`),
  saveNews: (id: number, body: { title: string; text: string; published: boolean }) =>
    put<Article>(`/communication/news/${id}`, body),
  newsletter: () => get<NewsletterAdmin>('/communication/newsletter'),
  testNewsletter: (body: { subject: string; text: string }) => post<void>('/communication/newsletter/test', body),
  sendNewsletter: (body: { subject: string; text: string }) => post<{ count: number }>('/communication/newsletter', body),
  stopNewsletter: (id: number) => post<void>(`/communication/newsletter/${id}/stop`),
  saveImprint: (imprint: string) => put<void>('/communication/newsletter/imprint', { imprint }),
  deleteNews: (id: number) => remove(`/communication/news/${id}`),
  sendMessage: (body: { allianceId?: number; rankFrom?: number; rankTo?: number; names?: string[]; title: string; text: string }) =>
    post<{ count: number }>('/communication/messages', body),

  ticketCounts: () => get<TicketCounts>('/tickets/counts'),
  tickets: (filter: TicketFilter) => get<Ticket[]>(`/tickets${query({ ...filter })}`),
  ticketOptions: () => get<TicketOptions>('/tickets/options'),
  ticket: (id: number) => get<TicketThread>(`/tickets/${id}`),
  /** Nur die genannten Werte ändern sich, `assigneeId` 0 hebt die Zuweisung auf. */
  inviteToTicket: (id: number, name: string) => post<TicketThread>(`/tickets/${id}/players`, { name }),
  removeFromTicket: (id: number, player: number) => remove<TicketThread>(`/tickets/${id}/players/${player}`),
  updateTicket: (id: number, values: TicketValues) => put<TicketThread>(`/tickets/${id}`, values),
  updateTickets: (ids: number[], values: Omit<TicketValues, 'removeLabel' | 'related'>) => post<{ changed: number }>('/tickets/bulk', { ids, ...values }),
  answerTicket: (id: number, message: { text: string; note: boolean; images: string[]; then?: TicketState; related: boolean }) => post<TicketThread>(`/tickets/${id}/messages`, message),
  ticketPresence: (id: number, typing: boolean) => post<TicketPresence>(`/tickets/${id}/presence`, { typing }),
  uploadTicketImage: (image: Blob) => upload<TicketImage>(`${ROOT}/tickets/images`, image),
  saveTicketTemplate: (id: number | undefined, values: Omit<TicketTemplate, 'id'>) =>
    id === undefined ? post<TicketTemplate[]>('/tickets/templates', values) : put<TicketTemplate[]>(`/tickets/templates/${id}`, values),
  deleteTicketTemplate: (id: number) => remove<TicketTemplate[]>(`/tickets/templates/${id}`),

  texts: () => get<TextList[]>('/texts'),
  saveTexts: (key: string, values: string[]) => put<TextList[]>(`/texts/${key}`, { values }),
  callsigns: () => get<Callsigns>('/callsigns'),
  saveCallsigns: (key: string, patterns: CallsignScheme['patterns'], codes: CallsignScheme['codes']) =>
    put<Callsigns>(`/callsigns/${key}`, { patterns, codes }),
  renumberCallsigns: () => post<{ changed: number }>('/callsigns/renumber'),
  icons: () => get<Icon[]>('/icons'),
  uploadIcon: (name: string, file: File) => upload<Icon[]>(`${ROOT}/icons${query({ name })}`, file),
  deleteIcon: (id: number) => remove<Icon[]>(`/icons/${id}`),

  video: () => get<VideoState>('/video'),
  beginVideo: (name: string, bytes: number) => post<{ id: string }>(`/video${query({ name, bytes })}`),
  appendVideo: (id: string, offset: number, part: File) => upload<void>(`${ROOT}/video/${id}/parts${query({ offset })}`, part),
  finishVideo: (id: string) => post<VideoState>(`/video/${id}/finish`),
  deleteVideo: () => remove<VideoState>('/video'),
  videoUsage: () => get<VideoUsage>('/video/players'),
  videosOf: (userId: number) => get<OwnVideos>(`/video/players/${userId}`),
  deleteVideoOf: (userId: number, id: string) => remove<OwnVideos>(`/video/players/${userId}/${id}`),
  deleteVideosOf: (userId: number) => remove<VideoUsage>(`/video/players/${userId}`),

  suspicions: () => get<Suspicion[]>('/security/suspicions'),
  addresses: () => get<Address[]>('/security/addresses'),
  logins: (filter: { q?: string; kind?: LoginKind; before?: number }) =>
    get<Login[]>(`/security/logins${query(filter)}`),
  blocks: () => get<IpBlock[]>('/security/blocks'),
  block: (network: string, reason: string, untilAt?: string) =>
    post<IpBlock[]>('/security/blocks', { network, reason, untilAt }),
  unblock: (id: number) => remove<IpBlock[]>(`/security/blocks/${id}`),

  system: () => get<SystemOverview>('/system'),
  saveSystem: (values: SettingValues) => put<Setting[]>('/system/settings', values),
  setMaintenance: (enabled: boolean, at?: string) =>
    post<SystemOverview['maintenance']>('/system/maintenance', { enabled, at }),
  restartJobs: () => post<{ count: number }>('/system/jobs/restart'),
  backup: () => post('/system/backup'),
  restore: (name: string) => post('/system/restore', { name, confirm: name }),
  hardReset: (parts: string[], confirm: string) => post('/system/reset', { parts, confirm }),
  rebuildRouting: (url?: string) => post('/system/routing', { url }),

  server: () => get<ServerState>('/server'),
  serverLog: (source: ServerLog) => get<{ text: string }>(`/server/logs/${source}`),
  restartServer: () => post('/server/restart'),
  release: (fresh: boolean) => get<Release>(`/server/release${query({ fresh })}`),
  planUpdate: (at: string | null) => put('/server/update/plan', { at }),
  updateServer: () => post('/server/update'),
  setupServer: (body: { domain: string; email: string; port: number }) => post('/server/setup', body),
  setMemory: (app: number, routing: number) => post('/server/memory', { app, routing }),

  site: () => get<SiteState>('/site'),
  saveSite: (body: SiteState['content']) => put<SiteState>('/site', body),
  loginSetup: () => get<LoginsState>('/login-setup'),
  saveLoginSetup: (body: Pick<LoginsState, 'discord' | 'google' | 'googleId'> & { googleSecret: string }) => put<LoginsState>('/login-setup', body),
  mail: () => get<MailState>('/mail'),
  /** `password`: leer behält das gespeicherte. */
  saveMail: (body: Pick<MailState, 'host' | 'port' | 'security' | 'username' | 'sender'> & { password: string }) => put<MailState>('/mail', body),
  mailOff: () => remove<MailState>('/mail'),
  testMail: (to: string, christmas?: boolean) => post<void>('/mail/test', { to, christmas }),
  ai: () => get<AiState>('/ai'),
  aiModels: (key: string, url: string) => post<string[]>('/ai/models', { key, url }),
  saveAi: (body: { key: string; url: string; model: string }) => put<AiState>('/ai', body),
  aiOff: () => remove<AiState>('/ai'),
  testAi: (text: string) => post<AiAttempt>('/ai/test', { text }),
  speech: () => get<SpeechState>('/speech'),
  speechChoices: (key: string) => post<SpeechChoices>('/speech/choices', { key }),
  speechSample: (body: { key: string; model: string; voice: string; text: string }) => requestFile(`${ROOT}/speech/sample`, body),
  saveSpeech: (body: { key: string; model: string; voices: SpeechState['voices'] }) => put<SpeechState>('/speech', body),
  speechOff: () => remove<SpeechState>('/speech'),
  clearSpeech: () => remove<SpeechState>('/speech/clips'),
  radioLines: () => get<RadioLines>('/ai/radio'),
  writeRadioLines: () => post<RadioLines>('/ai/radio'),
  deleteRadioLine: (id: number) => remove<RadioLines>(`/ai/radio/${id}`),

  discord: () => get<DiscordState>('/discord'),
  discordToken: (token: string) => put<DiscordState>('/discord/token', { token }),
  discordSecret: (secret: string) => put<DiscordState>('/discord/secret', { secret }),
  discordOff: () => remove<DiscordState>('/discord'),
  discordReconnect: () => post<DiscordState>('/discord/reconnect'),
  discordServer: (server: string) => put<DiscordState>('/discord/server', { server }),
  saveDiscord: (options: DiscordOptions) => put<DiscordState>('/discord/options', options),
  discordSetup: (mode: DiscordMode, server?: string) => post<DiscordState>('/discord/setup', { mode, server }),
  discordPortal: () => get<DiscordPortal>('/discord/portal'),
  discordPost: (message: { channel: string; title: string; text: string; ping?: string }) => post<void>('/discord/posts', message),
  discordTikTok: () => get<DiscordTikTok>('/discord/tiktok'),
  discordTikTokCheck: () => post<DiscordTikTok>('/discord/tiktok/check'),
  discordTikTokPost: (link: string) => post<DiscordTikTok>('/discord/tiktok/posts', { link }),
  discordQuestions: () => get<DiscordQuestion[]>('/discord/questions'),
  tryDiscordQuestion: (question: string) => post<QuestionTrial>('/discord/questions/trial', { question }),
  deleteDiscordQuestion: (id: number) => remove<DiscordQuestion[]>(`/discord/questions/${id}`),
  discordGiveaways: () => get<DiscordGiveaway[]>('/discord/giveaways'),
  startGiveaway: (draft: { title: string; text: string; credits: number; booster?: Gift; winners: number; endsAt: string }) =>
    post<DiscordGiveaway[]>('/discord/giveaways', draft),
  cancelGiveaway: (id: number) => remove<DiscordGiveaway[]>(`/discord/giveaways/${id}`),
  discordUnlink: (userId: number) => remove<DiscordPortal>(`/discord/links/${userId}`),
  discordForget: (id: number) => remove<DiscordPortal>(`/discord/incidents/${id}`),
  serverUsage: (days: number) => get<ServerUsage>(`/server/usage?days=${days}`),
  serverClean: () => post<UsageSample>('/server/clean'),


  ranks: () => get<RankOverview>('/ranks'),
  saveRanks: (ranks: RankDraft[], loaded: RankDraft[]) => put<RankOverview>('/ranks', { ranks, loaded }),
  restoreRanks: () => post<RankOverview>('/ranks/restore'),
  setSocial: (id: number, social: boolean) => put<Account>(`/players/${id}/social`, { social }),
  setRankPoints: (id: number, points: number, reason: string) => put<Account>(`/players/${id}/rank-points`, { points, reason }),
  team: () => get<Team>('/team'),
  saveStaffRank: (role: Role, look: { name: string; color: string }) => put<StaffRole>(`/team/roles/${role}/look`, look),
  savePermissions: (role: Role, permissions: Permission[]) => put(`/team/roles/${role}`, { permissions }),
  audit: (filter: { q?: string; type?: string; target?: string; before?: number }) =>
    get<AuditEntry[]>(`/audit${query(filter)}`),
}
