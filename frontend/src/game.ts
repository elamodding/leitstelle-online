import { resumeSpeed } from '@/lib/tempo'
import { defineStore } from 'pinia'
import { computed, reactive, ref, shallowRef, triggerRef, watch } from 'vue'
import { api, ApiError, viewedPlayer } from './lib/api'
import { deckTab } from './lib/deck'
import { isUnfinished } from './lib/construction'
import { refittedType } from './lib/refit'
import { treatingType } from './lib/treatment'
import { baysOf, equippedType, flexibleSlots, generalSlotsNeeded, needsBay, storageOf } from './lib/equipment'
import { isHome } from '@/lib/courses'
import { formatClock, formatNumber } from './lib/format'
import { currentPhase } from './lib/holidays'
import { isRecent, rememberedUpdate, rememberUpdate } from './lib/update'
import { connectLive, watchSleep, type Live } from './lib/live'
import { looksOf } from './lib/graphics'
import { isEmergency, poseAt } from './lib/route'
import { isInReach, isMajor, sharedReach } from './lib/mission'
import { mentions, splitMentions } from './lib/chat'
import { notifyHidden } from './lib/desktop'
import { secondRole } from './lib/second'
import { hornSample, hush, playAlert, playChat, playEffect } from './lib/sound'
import { loadSamples } from './sounds'
import { hornOf } from './lib/siren'
import { canSpeak, loadVoices, playCall, silence, silenceCall, speak, type Speaker } from './speech'
import { hangUp, tell, unlock } from './telephone'
import { callLines, crewLine, type CallLine } from './lib/callLines'
import { useBoard } from './board'
import { useFriends } from './friends'
import { useBank, useBlueprints, useClinics, useFunds, useMarket, useMissionBoards, usePlans, useSites } from './lists'
import { useQuests } from './quests'
import { factorOf, giftName, giftText } from '@/lib/rewards'
import { isOpen } from './lib/staging'
import { keepFiner } from './lib/exactRoutes'
import { bundled, groupBy, keep, keepMap } from './lib/keep'
import { isLean } from './lib/quality'
import type {
  IgnoredPlayer,
  Note,
  NoteKind,
  Obstacle,
  Patrols,
  AaoPreset,
  Alliance,
  Building,
  BuildingExtension, BuildingLevels,
  BuildingType,
  ChatMessage, CrewCall,
  Designs,
  EquipmentType,
  Feature,
  LiveEvent,
  MajorTemplate,
  MemberBuilding,
  Mission,
  OwnRequest,
  PlayerSettings,
  Popup, PopupAnswer, Profile,
  PublicConfig,
  RadioMessage,
  StagingArea, DroppedContainer,
  DiscordOffer,
  Rewards,
  Right,
  Snapshot,
  Tempo,
  Training,
  Vehicle,
  VehicleRole,
  VehicleType,
  World,
} from './lib/types'

export interface Toast {
  id: number
  text: string
  kind: 'info' | 'error' | 'success'
  /** Beendeter Einsatz, zu dem es einen Bericht gibt. */
  record?: number
}

export type AllianceTab = 'overview' | 'calendar' | 'polls' | 'forum' | 'members' | 'requests' | 'treasury' | 'buildings' | 'courses' | 'majors' | 'events' | 'market' | 'funds' | 'grants' | 'ads' | 'rules' | 'profile'

export type HelpTab = 'news' | 'guide' | 'tickets'

/** Was gerade auf der Karte platziert wird. */
export type Placing =
  /** `plan`: nur vormerken. `site`: vorgemerkter Bauplatz, der jetzt bebaut wird. */
  | { kind: 'building'; name: string; type: BuildingType; alliance: boolean; plan?: boolean; site?: { id: number; lat: number; lon: number } }
  /** Echte Wache: Die Fahrzeugliste ist bestätigt, es fehlt nur der Bauplatz. */
  | { kind: 'takeover'; name: string; type: BuildingType; address?: string; site?: { id: number; lat: number; lon: number } }
  | { kind: 'major'; name: string; template: MajorTemplate }
  | { kind: 'event'; name: string; radius: number; minutes: number; price: number }
  | { kind: 'staging'; name: string }
  /** Strecke für Streifenfahrten, jeder Klick setzt einen Punkt. */
  | { kind: 'patrol'; name: string; id: number; points: { lat: number; lon: number }[] }
  | { kind: 'move'; name: string; type: BuildingType; alliance: boolean; building: Building }

/** Bereiche des Fensters „Einstellungen“. */
export type SettingsTab = 'play' | 'view' | 'sound' | 'deck' | 'names' | 'community' | 'account'

export type Dialog =
  | { kind: 'mission'; id: number }
  | { kind: 'building'; id: number; tab?: 'statistics' | 'expansion' | 'staff' }
  /** `from`: Wache, zu der es nach dem Schließen zurückgeht. */
  | { kind: 'vehicle'; id: number; from?: number }
  /** Fahrzeugkauf für eine Wache. */
  | { kind: 'shop'; id: number }
  | { kind: 'aao' }
  | { kind: 'staging'; id: number }
  | { kind: 'site'; id: number }
  /** Echte Wache aus einer Fahrzeugliste übernehmen. */
  | { kind: 'takeover' }
  | { kind: 'bank' }
  | { kind: 'clinics' }
  | { kind: 'centers' }
  /** Personal aller Wachen: wo noch Leute oder Ausbildungen fehlen. */
  | { kind: 'staffing' }
  /** Abgesetzter Abrollbehälter. */
  | { kind: 'container'; id: number }
  | { kind: 'crewCall' }
  | { kind: 'goals' }
  | { kind: 'practice'; finished?: boolean }
  | { kind: 'account' }
  | { kind: 'inbox' }
  | { kind: 'help'; tab?: HelpTab }
  /** Bewerbung für das Team. */
  | { kind: 'application' }
  /** Auswahl der Organisation für die erste Wache. */
  | { kind: 'start' }
  /** Rundgang, `finished` direkt nach dem ersten Einsatz. */
  | { kind: 'tour'; finished?: boolean }
  /** Bildergeschichte: So funktioniert das Spiel. */
  | { kind: 'intro' }
  | { kind: 'events' }
  | { kind: 'rewards'; /** Wochencode aus dem Link von Discord */ code?: string }
  | { kind: 'quests' }
  /** Profil eines Spielers */
  | { kind: 'player'; id: number }
  | { kind: 'medals' }
  | { kind: 'friends' }
  /** Alle Einsätze, die es gibt, mit dem, was dafür fehlt. */
  | { kind: 'possible' }
  /** Einsatzberichte, `id`: gleich dieser. */
  | { kind: 'records'; id?: number }
  | { kind: 'ownMissions' }
  /** Streifen, Kontrollstellen und Übungen */
  | { kind: 'plan'; tab?: 'patrol' | 'checkpoint' | 'exercise' }
  /** Aufträge mit festem Beginn, `id`: gleich dieser. */
  | { kind: 'plans'; id?: number }
  /** Lagetafel dieses Einsatzes. */
  | { kind: 'missionBoard'; id: number }
  /** Gesammelte Booster zum Einlösen. */
  | { kind: 'boosters' }
  /** Eigene Creator-Codes und ihre Stufen. */
  | { kind: 'creator' }
  /** Account für eine temporäre Sitzung auswählen. */
  | { kind: 'social' }
  /** Nachfrage, ob ein schon registrierter Spieler einen Code nachtragen möchte. */
  | { kind: 'creatorAsk' }
  /** Erinnerung an das Verknüpfen mit Discord. */
  | { kind: 'discordAsk' }
  | { kind: 'discordRestoreAsk' }
  /** Frage, ob das Spiel technische Daten der Geräte speichern darf. */
  /** `team`: Das Team fragt noch einmal. */
  | { kind: 'deviceAsk'; team?: boolean }
  /** Häufigkeit neuer Einsätze. */
  | { kind: 'tempo' }
  /** Kleines Laufspiel für die Zeit ohne Einsätze. */
  | { kind: 'run' }
  | { kind: 'settings'; tab?: SettingsTab }
  | { kind: 'layout' }
  | { kind: 'statistics'; tab?: 'online' }
  | { kind: 'ranks' }
  /** Schulen des Teams, `id`: gleich diese. */
  | { kind: 'globalSchools'; id?: number }
  | { kind: 'graphics' }
  | { kind: 'sounds' }
  | { kind: 'videos' }
  /** Gestaltung eines Verbundsmitglieds melden. */
  | { kind: 'graphicsReport'; id: number; name: string }
  | { kind: 'report'; id: number; name: string }
  | { kind: 'alliance'; tab?: AllianceTab; join?: number }
  | { kind: 'transport'; id: number; missionId?: number }
  /** Patientenakte. `back` führt nach dem Schließen zurück ins Einsatzfenster. */
  | { kind: 'patient'; id: number; missionId: number; back: boolean }
  | null

const RADIO_LIMIT = 50
/** So lange nach dem Annehmen gilt eine Meldung des Fahrzeugs als Antwort. */
const ANSWER_MS = 15_000
const CHAT_LIMIT = 200
const RESYNC_MS = 120_000
const OFFLINE_CHECK_MS = 10_000
const VIEW_MS = 5_000
/** Nach einer gescheiterten Abfrage, etwa weil das WLAN nach dem Aufwachen noch fehlt. */
const RETRY_MS = 5_000
const RETRY_MAX_MS = 40_000
/** So schnell muss nach einem Alarm die erste Meldung kommen, sonst ist die Verbindung tot. */
const ANSWER_LIVE_MS = 4_000
/** Dauert eine Antwort länger, sagt sie nichts über die Uhrzeit: Vielleicht hat das Gerät dazwischen geschlafen. */
const CLOCK_MS = 5_000

/** Gilt, bis der Server seine Werte schickt, und für jeden, den eine andere Version nicht kennt. */
const DEFAULT_LIMITS: World['limits'] = {
  videoFiles: 3, videoMegabytes: 40, videoLinks: 30,
  checkpointMinutes: 120, clinicGroupMax: 0, clinicGroupWalkIns: 0, clinicGroupSpeed: 0, ticketImages: 0, checkpointCredits: 0, exercisesPerDay: 0, planBonus: 0, reliefBonus: 0, rendezvousSeconds: 0, missionsPerStation: 0, vehiclesPerExtra: 0, salary: 0, salaryHours: 1, staffMoveFee: 0, campaignCost: 0, campaignPlanCost: 0, campaignHours: 0, doctorCost: 0, containerSeconds: 0, prealertMinutes: 0, maxRoadKm: 0, campaignMembers: 0, turnoutMin: 0, turnoutMax: 0,
  fireTurnoutMin: 0, fireTurnoutMax: 0, emsTurnoutMin: 0, emsTurnoutMax: 0, policeTurnoutMin: 0, policeTurnoutMax: 0, otherTurnoutMin: 0, otherTurnoutMax: 0,
  minBreathing: 2, pauseMinutes: 5, switchHours: 0, buildTimeFactor: 1, buildMaxHours: 12, skipPerMinute: 0, followUps: 5, missionRadius: 3000, terrainRadius: 10000,
  pumpMaxFactor: 3, serviceKm: 1000, treatmentMinPatients: 5, refundHours: 24, demolitionPercent: 10, courseFactor: 1, courseSharing: 0, courseMaxFee: 0, allianceMissionKm: 0, thwMissionKm: 0, courseMaxWait: 0, leaderBonus: 0, extraBonus: 0, breathingSpeed: 0, standbyVehicles: 6, leaderVehicles: 0, dutyMin: 0, dutyMax: 0, foundingCost: 0, maxMembers: 0, ownerShare: 0,
  majorMinMembers: 0, eventMaxMinutes: 120, eventInterval: 60, eventMaxOpen: 60, eventMaxKm: 50, eventMinMembers: 2, eventCostPerMinute: 0, eventBonus: 0, eventLeftover: 60, maxMajors: 0, globalMaxRoadKm: 0, buildingFactor: 1, vehicleFactor: 1, freeStations: 0, graphicPacks: 0, soundPacks: 0, soundFiles: 0, soundMegabytes: 0, soundSeconds: 0, graphicImages: 0, graphicMegabytes: 0, graphicLights: 0, graphicRotors: 0, graphicFrames: 0, maxSpeed: 5, missionSeconds: 75, responseMinutes: 12, callBonus: 0, airHornCost: 0,
  updateNoticeMinutes: 60, updateFinishes: 1, stagingAreas: 3, plannedSites: 100, blueprints: 10, loanDays: 14, speedCar: 150, speedVan: 130, speedTruck: 100, speedHeavy: 90, globalStagingHours: 12, dispatchers: 5, dispatchPerDay: 5, dispatchTrainingMinutes: 360, dispatchCredits: 0.5, dispatcherCost: 0,
  dispatchInterval: 10, dispatchLevel2: 15, dispatchLevel3: 50, dispatchLevel4: 120, dispatchLevel5: 250, dispatchLevelMissions: 1, dispatchLevelCredits: 0.02, dispatchLeadMissions: 1,
  dispatchFocusCredits: 0.1, dispatchFocusCost: 0, dispatchFocusMinutes: 240,
}
const NO_REWARDS: Rewards = {
  daily: { enabled: false, streak: 0, day: 1, claimed: true, nextAt: '9999-01-01T00:00:00Z', credits: [] },
  specials: [], boostersEnabled: false, boosters: [], active: [], projects: {},
}
const complete = (world: World): World => ({ ...world, rewards: world.rewards ?? NO_REWARDS, holidays: world.holidays ?? [], popups: world.popups ?? [], limits: { ...DEFAULT_LIMITS, ...world.limits } })

/** Zentraler Spielzustand: Snapshot laden, danach Änderungen per WebSocket einarbeiten. */
export const useGame = defineStore('game', () => {
  /** Der Server ist erreichbar, aber gerade laden zu viele Spieler zugleich. */
  const crowded = ref(false)
  const phase = ref<'loading' | 'login' | 'game' | 'discord' | 'maintenance' | 'offline'>('loading')
  const config = ref<PublicConfig>()
  const connected = ref(false)
  const me = ref<Profile>()
  const buildingTypes = shallowRef<BuildingType[]>([])
  const vehicleTypes = shallowRef<VehicleType[]>([])
  const equipmentTypes = shallowRef<EquipmentType[]>([])
  const vehicleRoles = shallowRef<VehicleRole[]>([])
  const trainings = shallowRef<Training[]>([])
  /** Steigt, sobald sich an den Schulen der anderen Mitglieder etwas ändert. */
  const schoolsVersion = ref(0)
  const aao = ref<AaoPreset[]>([])
  /** Steigt, sobald jemand im Verbund oder unter den Freunden eine freigegebene Vorlage ändert. */
  const aaoShared = ref(0)
  const world = shallowRef<World>({
    limits: DEFAULT_LIMITS,
    features: { teamApplications: false, deviceData: false, streamDeck: false, map3d: true, chat: true, allianceBuildings: true, allianceMap: true, majorMissions: true, allianceEvents: true, globalMissions: true, allianceAds: true, tickets: true, emergencyCalls: true, graphicPacks: true, graphicGallery: true, imageSearch: true, videoWindow: true, playerVideos: false, youtubeVideos: false, runGame: false, soundPacks: true, soundGallery: true, callTalk: true, aiRating: false, ticketAi: false, dailyRewards: true, boosters: true, dispatchCenter: true, practice: false, phoneVoice: true, realVoices: false, radioVoice: true, onlineList: true, quests: false, staging: true, weather: false, checkpoints: false, exercises: false, patrols: false, traffic: false, allianceBoard: false, medals: false, friends: false, sitePlans: false, blueprints: false, vehicleTrade: false, bank: false, refits: false, staffMoves: false, ownMissions: false, clinics: false, preannounce: false, treatmentPosts: false, missionPlans: false, missionBoards: false, allianceFunds: false, ticketRating: false, stationCover: false, fireWatch: false, maintenance: false },
    snippets: [], callsignSchemes: [], majorTemplates: [], events: [], banners: [], popups: [], unreadTickets: 0, ranks: [], staffRanks: [], rewards: NO_REWARDS, practiceSites: [], globalSchools: [], holidays: [],
  })
  const limits = computed(() => world.value.limits)
  /** Was der Spieler ausgeben kann. Social-Media-Accounts zahlen nie. */
  const funds = computed(() => (me.value?.social ? Infinity : me.value?.credits ?? 0))
  const has = (feature: Feature) => world.value.features[feature]
  const alliance = ref<Alliance>()
  /** Eigene Bewerbungen und erhaltene Einladungen. */
  const allianceRequests = ref<OwnRequest[]>([])
  const majorTemplates = computed(() => world.value.majorTemplates)
  /** Älteste zuerst. */
  const chat = ref<ChatMessage[]>([])
  const inboxUnread = ref(0)
  /** Zählt hoch, sobald sich an der eigenen Bewerbung für das Team etwas ändert. */
  const applicationVersion = ref(0)
  /** Das Team hat vielleicht nach technischen Daten gefragt: gerade eben oder während die Verbindung weg war. */
  const deviceQuestion = ref(false)
  /** Veröffentlichung der zuletzt gelesenen Neuigkeit. */
  const newsSeen = ref(localStorage.getItem('newsSeen') ?? '')
  const newsUnread = computed(() => (world.value.newsAt ?? '') > newsSeen.value)
  /** Zuletzt geändertes Ticket, damit ein offenes Gespräch sich erneuert. */
  const ticketChange = ref<{ id: number; key: number }>()
  /** Zuletzt gedrückte Taste am Stream Deck. Ausgeführt wird sie in `deck.ts`. */
  const deckCommand = ref<{ tab: string; action: string; value: string }>()
  const deckVersion = ref(0)
  /** Geschlossene Ankündigungen, nur für diese Sitzung. */
  const hiddenBanners = ref(new Set<number>())
  const banners = computed(() => world.value.banners.filter((b) => !hiddenBanners.value.has(b.id)))
  /** Mit der Runde, denn das Team kann ein Pop-up allen noch einmal zeigen. */
  const hiddenPopups = ref(new Set<string>())
  /** Nachricht des Teams, die als Nächstes aufgeht. */
  const popup = computed(() => world.value.popups.find((p) => !hiddenPopups.value.has(`${p.id}/${p.round}`)))
  const runningEvents = computed(() => world.value.events.filter((e) => e.running))
  /** Hinweis des Teams, bleibt bis zum Schließen stehen. */
  const notice = ref('')
  /** Eben erreichter Rang, bis die Karte dazu wieder zu ist. */
  const promotion = ref<{ rankId: number; reward: number }>()
  /** Gerade abgeschlossener Einsatz mit Vergütung, für die Anzeige an Karte und Guthaben. */
  const reward = ref<{ id: number; credits: number; lat: number; lon: number }>()
  /** Glückwunsch zu einem erreichten Ziel. */
  const cheer = ref<{ title: string; text: string; credits?: number }>()
  /** Einfache Ansicht für neue Spieler. */
  const simple = computed(() => !viewedPlayer && !!me.value?.settings.simple)
  const comrades = shallowRef(new Map<number, Vehicle>())
  /** Gebäude der anderen Mitglieder für die Karte. */
  const memberBuildings = shallowRef(new Map<number, MemberBuilding>())
  const designs = shallowRef<Designs>({ players: [], packs: [] })
  let designTimer: ReturnType<typeof setTimeout> | undefined
  let worldTimer: ReturnType<typeof setTimeout> | undefined
  let catalogTimer: ReturnType<typeof setTimeout> | undefined
  // Eigene Werte, damit nicht jede Buchung alle Kartenzeichen erneuert.
  const ownId = computed(() => me.value?.id)
  const foreignDesigns = computed(() => me.value?.settings.foreignDesigns ?? true)
  /** Aussehen von Fahrzeugen und Wachen nach den Grafikpacks ihrer Besitzer. */
  const looks = computed(() => looksOf(designs.value, ownId.value, foreignDesigns.value))
  const buildings = shallowRef(new Map<number, Building>())
  const vehicles = shallowRef(new Map<number, Vehicle>())
  const missions = shallowRef(new Map<number, Mission>())
  /** Eigene Bereitstellungsräume und offene globale. */
  const stagingAreas = shallowRef(new Map<number, StagingArea>())
  /** Räume bevorstehender globaler Lagen, die noch keine Fahrzeuge aufnehmen. */
  const comingAreas = shallowRef(new Map<number, StagingArea>())
  /** Eigene Abrollbehälter an Einsatzstellen. */
  const containers = shallowRef(new Map<number, DroppedContainer>())
  /** Im globalen Raum `id` hat sich ein Fahrzeug bewegt. Jede Meldung ist ein neues Objekt. */
  const stagingMoved = shallowRef<{ id: number }>()
  const radio = ref<RadioMessage[]>([])
  /** Einzelruf einer Besatzung. Er bleibt nach dem Ende stehen, bis das Fenster zugeht. */
  const crewCall = ref<CrewCall>()
  const toasts = ref<Toast[]>([])
  const dialog = ref<Dialog>(null)
  const placing = ref<Placing | null>(null)
  /** Kartenmittelpunkt anfordern. `key` erlaubt wiederholtes Zentrieren auf dieselbe Stelle. */
  /** `pin` markiert die Stelle, beim Platzieren wird sie zum Bauplatz vorgeschlagen. */
  const focus = ref<{ lat: number; lon: number; zoom: number; key: number; pin?: string }>()
  /** Mitte der sichtbaren Karte */
  const mapCenter = ref<{ lat: number; lon: number }>()
  const selectedVehicleId = ref<number>()
  /** Karte um so viele Stufen näher heran (oder weiter weg). `key` erlaubt dieselbe Stufe mehrmals. */
  const mapZoom = ref<{ step: number; key: number }>()
  const sound = ref(localStorage.getItem('sound') !== 'off')
  const chatSound = ref(localStorage.getItem('chatSound') === 'on')
  /** Ton, wenn ein Fahrzeug sprechen will. Wer nie gewählt hat, hört ihn wie die übrigen Töne. */
  const requestSound = ref((localStorage.getItem('requestSound') ?? localStorage.getItem('sound')) !== 'off')
  /** Funksprüche vorlesen. Wer den Ton ausgeschaltet hat, bekommt auch keine Stimmen. */
  const voice = ref((localStorage.getItem('voice') ?? localStorage.getItem('sound')) !== 'off')
  /** Serverzeit minus lokale Zeit. */
  const clockOffset = ref(0)
  /** Geräusche der Einsatzstelle im Funkspruch, nur auf diesem Gerät */
  /** Das Alarmierungsfenster schließt sich nach dem Alarmieren. */
  const closeAfterAlarm = ref(localStorage.getItem('closeAfterAlarm') === 'on')
  /** Vorschläge, leere Wachen zu besetzen. */
  const coverHints = ref(localStorage.getItem('coverHints') !== 'off')
  /** Anrufer und Besatzungen am Telefon sprechen. */
  const phoneVoice = ref((localStorage.getItem('phoneVoice') ?? localStorage.getItem('sound')) !== 'off')
  const ambience = ref(localStorage.getItem('ambience') !== 'off')
  const now = ref(Date.now())

  let live: Live | undefined
  let unwatch: (() => void) | undefined
  /** Gescheiterte Abfragen in Folge. */
  let failed = 0
  let startId = 0
  let retryTimer: ReturnType<typeof setTimeout> | undefined
  /** Zeitpunkt der letzten Meldung über den Live-Kanal. */
  let lastEvent = 0
  let clockSet = false
  let pending: LiveEvent[] | null = null
  let resyncTimer: ReturnType<typeof setInterval> | undefined
  let loadId = 0
  let lastLoad = 0
  let lastTransactionId = 0
  const finished = new Set<number>()
  /** Nicht mehr freigegebene Einsätze. Verspätete Änderungen dürfen sie nicht zurückholen. */
  const withdrawn = new Set<number>()
  /** Stand der Kasse. Ihre Meldungen überholen manchmal die des Verbunds. */
  let treasuryVersion = 0

  let beat = 0
  // Alles mit einer laufenden Uhr zeichnet sich dabei neu. Auf schwachen Geräten reicht einmal je Sekunde.
  setInterval(() => {
    if (++beat % 2 && isLean.value) return
    now.value = serverNow()
  }, 500)

  /** Der Server läuft inzwischen mit einer anderen Version, diese Seite passt nicht mehr zu ihm. */
  const outdated = ref(false)
  async function checkVersion() {
    const current = await api.config()
    if (config.value && current.version !== config.value.version) outdated.value = true
    config.value = current
  }
  /** Feiertag, der gerade die Gestaltung bestimmt. */
  const holiday = computed(() => currentPhase(phase.value === 'game' ? world.value.holidays : config.value?.holidays, now.value))
  /** Ein Update steht an oder läuft. Antwortet der Server nicht, zählt, was er zuletzt gesagt hat. */
  const updating = computed(() => isRecent(phase.value === 'game' ? world.value.updateAt : rememberedUpdate(), now.value))
  watch(() => world.value.updateAt, (at) => phase.value === 'game' && rememberUpdate(at))
  /** Was beim Neuladen verloren ginge, zum Beispiel ein angefangener Chattext. */
  const unsaved = reactive(new Set<'chat' | 'layout' | 'forum'>())
  /** Neu laden, sobald gerade kein Fenster offen ist, niemand tippt und alles gespeichert ist. */
  watch([outdated, now], ([old]) => {
    const typing = document.activeElement?.matches('input, textarea, select')
    if (old && !dialog.value && !placing.value && !typing && !unsaved.size && !me.value?.settings.setup) location.reload()
  })
  /** Nach dem Sperren oder einem App-Wechsel: Verbindung erneuern und den ganzen Stand holen. */
  function wake(asleep: boolean) {
    if (phase.value !== 'game') return
    refresh(asleep)
  }
  /** Der Neuaufbau holt den Stand selbst, siehe `disconnected`. */
  function refresh(renew: boolean) {
    if (renew && connected.value) live?.renew()
    // Bleibt der Neuaufbau aus, weil die Verbindung schon beim Schließen ist, holt die Seite den Stand selbst.
    if (!renew || connected.value) void loadSnapshot()
  }
  /**
   * Nach einem Alarm muss sich etwas melden. Bleibt es still, hört die Seite dem Server nicht mehr zu.
   *
   * @param since Zeitpunkt vor der Anfrage, denn die Meldung kommt manchmal vor der Antwort
   */
  function expectLive(since: number) {
    setTimeout(() => {
      if (phase.value === 'game' && !viewedPlayer && lastEvent < since && lastLoad < since) refresh(true)
    }, ANSWER_LIVE_MS)
  }

  /** Eigene Fahrzeuge nach Wache und nach Einsatz. Sonst durchsuchte jede Wache und jeder Einsatz bei jeder Meldung alle Fahrzeuge. */
  let atStations = new Map<number, Vehicle[]>()
  const byStation = computed<ReadonlyMap<number, Vehicle[]>>(() => (atStations = groupBy(vehicles.value.values(), (v) => v.buildingId, atStations)))
  let atMissions = new Map<number, Vehicle[]>()
  const byMission = computed(() => (atMissions = groupBy(vehicles.value.values(), (v) => v.missionId ?? undefined, atMissions)))
  const NONE: Vehicle[] = []
  const vehiclesOf = (buildingId: number) => byStation.value.get(buildingId) ?? NONE
  /** Krankenhäuser ohne Stellplätze zählen wie auf dem Server nicht mit. */
  /** So viele Einsätze darf eine Wache zugleich haben: je mehr Fahrzeuge, desto mehr, dazu die aus ihren Erweiterungen. */
  function stationLimit(id: number, own = vehiclesOf(id).length) {
    const { missionsPerStation, vehiclesPerExtra } = limits.value
    return missionsPerStation + (vehiclesPerExtra ? Math.floor(own / vehiclesPerExtra) : 0) + extraMissions(id)
  }
  function extraMissions(id: number) {
    const building = buildings.value.get(id)
    return (building && buildingType.value.get(building.typeId)?.extensions.filter((e) => building.extensions.includes(e.key)).reduce((sum, e) => sum + (e.extraMissions ?? 0), 0)) ?? 0
  }
  const maxMissions = computed(() => [...buildings.value.values()]
    .filter((b) => b.slots > 0 && !b.allianceId && !isUnfinished(b)).reduce((sum, b) => sum + stationLimit(b.id), 0))
  const vehicleType = computed(() => new Map(vehicleTypes.value.map((t) => [t.id, t])))
  const equipmentType = computed(() => new Map(equipmentTypes.value.map((t) => [t.id, t])))
  /** Fahrzeugtyp samt den Funktionen seiner verladenen Ausrüstung. */
  function peopleAt(buildingId: number): number | undefined {
    const station = buildings.value.get(buildingId)
    if (!station?.volunteer) return undefined
    const out = vehiclesOf(buildingId).filter((v) => !isHome(v)).reduce((sum, v) => sum + v.crew, 0)
    return Math.max(0, station.personnel - out)
  }
  const typeOf = (vehicle: Vehicle) => equippedType(treatingType(refittedType(vehicleType.value.get(vehicle.typeId), vehicle), vehicle, serverNow()), vehicle, equipmentType.value)
  /**
   * Belegte allgemeine Stellplätze, auf Wunsch schon mit einem weiteren Fahrzeug oder Anhänger. Wer auf einem Platz aus
   * einer Erweiterung steht, zählt nicht mit. Unendlich, wenn Ausrüstung keinen Platz findet.
   */
  function usedSlots(building: Building, extra: { vehicle?: string; equipment?: string; count?: number } = {}, vehicles = vehiclesOf(building.id)): number {
    const own = vehicles.map((v) => vehicleType.value.get(v.typeId)?.key ?? '')
      .concat(useMarket().lentFrom(building.id).map((l) => vehicleType.value.get(l.typeId)?.key ?? ''))
    const station = buildingType.value.get(building.typeId)
    const placed = building.equipment.map((e) => equipmentType.value.get(e.typeId)).filter((t) => !!t && needsBay(t, station)).map((t) => t!.key)
    const added = (key: string) => Array<string>(extra.count ?? 1).fill(key)
    return generalSlotsNeeded(baysOf(building, station),
      extra.vehicle ? [...own, ...added(extra.vehicle)] : own, extra.equipment ? [...placed, ...added(extra.equipment)] : placed, flexibleSlots(building, station))
  }
  /**
   * Für die Anzeige: Überzählige Anhänger aus früheren Versionen zählen nicht mit.
   *
   * @param vehicles wer die Fahrzeuge der Wache schon kennt, rechnet damit nicht bei jeder Meldung anderer Wachen neu
   */
  function takenSlots(building: Building, vehicles = vehiclesOf(building.id)): number {
    const used = usedSlots(building, {}, vehicles)
    return Number.isFinite(used) ? used : vehicles.length
  }
  /** Freie Lagerplätze für Rollcontainer. */
  const freeStorage = (building: Building) => storageOf(building, buildingType.value.get(building.typeId))
    - building.equipment.reduce((sum, e) => sum + (equipmentType.value.get(e.typeId)?.size ?? 0), 0)
  const buildingType = computed(() => new Map(buildingTypes.value.map((t) => [t.id, t])))

  /** Preis eines Gebäudes. Die ersten Wachen kann das Team kostenlos stellen, nicht aber für Verbünde. */
  function buildingPrice(type: BuildingType, forAlliance: boolean): number {
    const own = [...buildings.value.values()].filter((b) => !b.allianceId && buildingType.value.get(b.typeId)?.baseSlots).length
    if (!forAlliance && type.baseSlots > 0 && own < limits.value.freeStations) return 0
    // Teure Wachen sind als allererstes Gebäude günstiger, damit das Startkapital reicht.
    if (!forAlliance && type.capacity.firstCost !== undefined && ![...buildings.value.values()].some((b) => !b.allianceId)) {
      return Math.round(Math.min(type.capacity.firstCost, type.cost) * limits.value.buildingFactor)
    }
    return Math.round(type.cost * limits.value.buildingFactor)
  }
  const extensionPrice = (extension: BuildingExtension) => Math.round(extension.cost * limits.value.buildingFactor)
  /** Nach einem Abriss, ohne auf die Meldung des Servers zu warten. */
  function removeVehicle(id: number) {
    vehicles.value.delete(id)
    triggerRef(vehicles)
  }
  function removeBuilding(id: number) {
    buildings.value.delete(id)
    for (const v of vehicles.value.values()) if (v.buildingId === id) vehicles.value.delete(v.id)
    triggerRef(buildings)
    triggerRef(vehicles)
  }
  const levelPrice = (levels: BuildingLevels, level: number) => Math.round(levels.cost * level * limits.value.buildingFactor)
  /** Bauzeit in Sekunden. */
  const buildSeconds = (minutes: number, forAlliance = false) => Math.round(Math.min(Math.round(minutes * 60 * limits.value.buildTimeFactor),
    limits.value.buildMaxHours * 3600) / factorOf(world.value.rewards, 'BUILD', now.value, forAlliance))
  /** Preis eines Fahrzeugs oder einer Ausrüstung. */
  const vehiclePrice = (type: { cost: number }) => Math.round(type.cost * limits.value.vehicleFactor)

  /** Fahrzeuge anderer Mitglieder, aber nur solange sie einem sichtbaren Einsatz zugeordnet sind. */
  const comradeVehicles = computed(() => {
    const result = new Map<number, Vehicle>()
    for (const mission of missions.value.values()) {
      for (const id of mission.vehicleIds) {
        const vehicle = comrades.value.get(id)
        if (vehicle) result.set(id, vehicle)
      }
    }
    return result
  })
  const findVehicle = (id: number) => vehicles.value.get(id) ?? comrades.value.get(id)
  /** Alle Fahrzeuge eines Einsatzes, eigene und fremde. */
  const ownStations = computed(() => [...buildings.value.values()].filter((b) => !b.allianceId && b.slots > 0))
  /** Als Text, damit nicht jede Fahrzeugmeldung Karte und Liste neu rechnen lässt. */
  const ownTargets = computed(() => [...new Set([...vehicles.value.values()].map((v) => v.missionId).filter((id) => id !== undefined && id !== null))].sort().join())
  const involved = computed(() => new Set(ownTargets.value.split(',').filter(Boolean).map(Number)))
  const hasThw = computed(() => ownStations.value.some((b) => buildingType.value.get(b.typeId)?.org === 'thw'))
  const reaches = (mission: Mission) => isInReach(mission, me.value?.id, sharedReach(mission, limits.value, hasThw.value), ownStations.value, (id) => involved.value.has(id))
  /** Was Liste und Karte zeigen: ohne freigegebene Einsätze am anderen Ende des Landes. */
  const shownMissions = computed(() => new Map([...missions.value].filter(([, m]) => reaches(m))))
  const vehiclesAt = (mission: Mission) => {
    const others = mission.vehicleIds.map((id) => comradeVehicles.value.get(id)).filter((v) => v !== undefined)
    return [...(byMission.value.get(mission.id) ?? NONE), ...others]
  }
  const can = (right: Right) => alliance.value?.rights.includes(right) ?? false
  /** Schulen darf auch die Ausbildungsleitung bauen, alles andere nur die Finanzen. */
  const canBuild = (type?: BuildingType) => can(type?.capacity.classrooms ? 'SCHOOLS' : 'FINANCE')
  const isMine = (item: { userId: number }) => item.userId === me.value?.id
  /** Ohne Patienten, denen ein Rettungswagen eines anderen Spielers zum Notarzt entgegenfährt. Die brauchen keinen eigenen Notarzt. */
  const withoutForeignMeetings = (persons: Mission['persons']) => persons.filter((p) => !p.rendezvous || (p.vehicleId != null && vehicles.value.get(p.vehicleId)?.userId === me.value?.id))
  /** Eigene Sprechwünsche und mit dem Recht dazu auch die der anderen Mitglieder. */
  const mayAnswer = (item: { userId: number }) => isMine(item) || (can('RADIO') && !viewedPlayer)
  const memberName = (id: number) => alliance.value?.members.find((m) => m.id === id)?.name ?? 'Unbekannt'

  function serverNow() {
    return Date.now() + clockOffset.value
  }

  /** Gerade wird eine Live-Meldung verarbeitet. */
  let applying = false

  function toast(text: string, kind: Toast['kind'] = 'info', record?: number) {
    // Was der Server meldet, steht schon im Hauptfenster.
    if (applying && secondRole) return
    const id = Date.now() + Math.random()
    toasts.value.push({ id, text, kind, record })
    setTimeout(() => (toasts.value = toasts.value.filter((t) => t.id !== id)), 5000)
  }

  /** Führt eine Aktion aus und zeigt Fehler verständlich an. */
  async function attempt<T>(action: () => Promise<T>): Promise<T | undefined> {
    try {
      return await action()
    } catch (e) {
      if (!handleSessionError(e)) toast(e instanceof Error ? e.message : 'Unbekannter Fehler', 'error')
      return undefined
    }
  }

  function handleSessionError(e: unknown): boolean {
    if (!(e instanceof ApiError)) return false
    if (e.maintenance) {
      stop()
      phase.value = 'maintenance'
      return true
    }
    if (e.discordRequired) {
      stop()
      phase.value = 'discord'
      return true
    }
    if (e.status === 428 && viewedPlayer) {
      // Der zweite Faktor ist abgelaufen, die Verwaltung fragt ihn neu ab.
      stop()
      location.assign(`/admin/spieler/${viewedPlayer}`)
      return true
    }
    if (e.status === 401 && phase.value !== 'login') {
      stop()
      phase.value = 'login'
      return true
    }
    return false
  }

  /** Einstieg: prüft Server und Sitzung. */
  async function start() {
    clearTimeout(retryTimer)
    retryTimer = undefined
    const id = ++startId
    try {
      await checkVersion()
      const snapshot = await api.state()
      // Ein neuerer Versuch läuft schon, etwa über „Erneut versuchen“.
      if (id !== startId) return
      failed = 0
      enter(snapshot)
    } catch (e) {
      if (id !== startId || handleSessionError(e)) return
      crowded.value = e instanceof ApiError && e.status === 503
      phase.value = 'offline'
      retryStart()
    }
  }

  /** Versucht es nach einer wachsenden Pause wieder, solange die Seite zu sehen ist. */
  function retryStart() {
    clearTimeout(retryTimer)
    const pause = Math.min(RETRY_MAX_MS, RETRY_MS * 2 ** failed++)
    retryTimer = setTimeout(() => {
      if (document.hidden) retryStart()
      else if (phase.value === 'offline') void start()
    }, pause * (0.8 + Math.random() * 0.6))
  }

  function enter(snapshot: Snapshot) {
    applySnapshot(snapshot)
    phase.value = 'game'
    live?.stop()
    unwatch?.()
    unwatch = watchSleep(wake)
    if (viewedPlayer) {
      // Leseansicht: kein Live-Kanal eines fremden Kontos, stattdessen regelmäßig abfragen.
      connected.value = true
      clearInterval(resyncTimer)
      // Dauert eine Abfrage länger, darf die nächste sie nicht überholen, sonst käme nie eine Antwort an.
      let asking = false
      resyncTimer = setInterval(() => {
        if (asking || retryTimer) return
        asking = true
        void loadSnapshot().finally(() => (asking = false))
      }, VIEW_MS)
      return
    }
    live = connectLive<LiveEvent>(['/user/queue/state', '/topic/global'], {
      connected: () => {
        connected.value = true
        pending ??= []
        deviceQuestion.value = true
        // Der Server registriert das Abonnement asynchron. Kurz warten, damit keine Änderung verloren geht.
        setTimeout(() => void loadSnapshot(), 200)
        checkVersion().catch(() => undefined)
      },
      disconnected: () => {
        // Bei abgelaufener Sitzung oder Wartung schlägt auch die Abfrage fehl und führt zur passenden Ansicht.
        // Das gilt auch für jeden gescheiterten Neuaufbau, denn die Sitzung kann währenddessen ablaufen.
        // Steht schon ein Versuch aus oder ist die Seite verborgen, bleibt es bei der wachsenden Pause.
        if (connected.value || (!retryTimer && !document.hidden && Date.now() - lastLoad > OFFLINE_CHECK_MS)) void loadSnapshot()
        connected.value = false
      },
      event: receive,
    })
    clearInterval(resyncTimer)
    // Sicherheitsnetz gegen verlorene Nachrichten.
    resyncTimer = setInterval(() => connected.value && void loadSnapshot(), RESYNC_MS)
  }

  async function loadSnapshot() {
    if (phase.value !== 'game') return
    const id = ++loadId
    const asked = Date.now()
    lastLoad = asked
    clearTimeout(retryTimer)
    retryTimer = undefined
    pending ??= []
    try {
      const snapshot = await api.state()
      // Eine neuere Abfrage läuft schon. Sie übernimmt auch die gesammelten Ereignisse.
      if (id !== loadId) return
      failed = 0
      applySnapshot(snapshot, Date.now() - asked)
    } catch (e) {
      // Nach einem Ausfall sollen nicht alle Seiten im Gleichtakt fragen. Verborgene holen den Stand beim Zurückkehren.
      if (!handleSessionError(e) && id === loadId && !document.hidden) {
        const pause = Math.min(RETRY_MAX_MS, RETRY_MS * 2 ** failed++)
        retryTimer = setTimeout(() => void loadSnapshot(), pause * (0.8 + Math.random() * 0.6))
      }
    }
    if (id !== loadId) return
    const events = pending ?? []
    pending = null
    applying = true
    try {
      events.forEach(apply)
    } finally {
      applying = false
    }
  }

  /** @param took So lange hat die Antwort gedauert, in Millisekunden */
  function applySnapshot(s: Snapshot, took = 0) {
    if (!clockSet || took < CLOCK_MS) clockOffset.value = new Date(s.serverTime).getTime() - Date.now()
    clockSet = true
    now.value = serverNow()
    // Eine temporäre Sitzung hat begonnen oder ist abgelaufen, nichts vom anderen Spielstand darf stehen bleiben.
    if (me.value && me.value.id !== s.me.id) return location.reload()
    me.value = s.me
    buildingTypes.value = keep(buildingTypes.value, s.buildingTypes)
    vehicleTypes.value = keep(vehicleTypes.value, s.vehicleTypes)
    equipmentTypes.value = keep(equipmentTypes.value, s.equipmentTypes)
    vehicleRoles.value = keep(vehicleRoles.value, s.vehicleRoles)
    trainings.value = keep(trainings.value, s.trainings)
    aao.value = keep(aao.value, s.aao)
    world.value = complete(s.world)
    rememberUpdate(s.world.updateAt)
    renewWorld()
    buildings.value = keepMap(buildings.value, s.buildings)
    vehicles.value = keepMap(vehicles.value, keepFiner(vehicles.value, s.vehicles))
    missions.value = keepMap(missions.value, s.missions)
    const [open, coming] = [true, false].map((state) => s.stagingAreas.filter((a) => isOpen(a, serverNow()) === state))
    stagingAreas.value = new Map(open!.map((a) => [a.id, a]))
    comingAreas.value = new Map(coming!.map((a) => [a.id, a]))
    containers.value = keepMap(containers.value, s.containers)
    setNotes(s.notes, s.ignored)
    patrols.value = s.patrols
    traffic.value = s.traffic
    // Ein gerade beendetes Gespräch bleibt im offenen Fenster lesbar.
    if (s.crewCall || dialog.value?.kind !== 'crewCall') crewCall.value = s.crewCall
    radio.value = [...s.radio, ...s.allianceRadio].sort((a, b) => b.id - a.id)
    withdrawn.clear()
    alliance.value = s.alliance
    treasuryVersion = s.alliance?.version ?? 0
    allianceRequests.value = s.allianceRequests
    chat.value = s.chat
    inboxUnread.value = s.inboxUnread
    comrades.value = keepMap(comrades.value, keepFiner(comrades.value, s.allianceVehicles))
    memberBuildings.value = keepMap(memberBuildings.value, s.allianceBuildings)
    mapId++
    void loadDesigns()
    void loadSounds()
    if (!s.alliance && (placing.value?.kind === 'major' || placing.value?.kind === 'event' || (placing.value && 'alliance' in placing.value && placing.value.alliance))) placing.value = null
    if (dialog.value?.kind === 'mission' && !missions.value.has(dialog.value.id)) dialog.value = null
  }

  let worldId = 0
  let worldLoading = false
  /** Meldet neue Booster und die, mit denen andere den Verbund unterstützen. */
  function announce(before: Rewards) {
    if (secondRole) return
    const { boosters, active } = world.value.rewards
    // Im geöffneten Fenster sieht man es ohnehin.
    if (dialog.value?.kind !== 'rewards' && dialog.value?.kind !== 'boosters' && dialog.value?.kind !== 'quests') {
      const known = new Set(before.boosters.map((b) => b.id))
      const fresh = boosters.filter((b) => !known.has(b.id))
      const many = fresh.length > 1
      const where = world.value.rewards.boostersEnabled ? `. ${many ? 'Sie liegen' : 'Er liegt'} unter „Belohnungen“ → „Booster“` : ''
      if (fresh.length) toast(`${many ? `${fresh.length} neue Booster` : `Neuer Booster: ${giftName(fresh[0]!)}`} (${fresh[0]!.source})${where}`, 'success')
    }
    const running = new Set(before.active.map((b) => b.id))
    for (const b of active) {
      if (!running.has(b.id) && b.scope === 'ALLIANCE' && b.userId !== me.value?.id) toast(`${b.owner} setzt für den Verbund ein: ${giftText(b)}`, 'success')
    }
  }
  function setRewards(rewards: Rewards) {
    const before = world.value.rewards
    world.value = { ...world.value, rewards }
    announce(before)
  }
  const setDiscord = (discord?: DiscordOffer) => {
    world.value = { ...world.value, discord }
    renewWorld()
  }
  // Um Mitternacht gibt es die nächste tägliche Belohnung. Etwas versetzt, damit nicht alle zugleich fragen.
  watch(() => now.value >= new Date(world.value.rewards.daily.nextAt).getTime(), (over) => {
    if (over && !viewedPlayer) setTimeout(() => void loadWorld(), 2000 + Math.random() * 20_000)
  })

  /** Grenzwerte, Events und Ankündigungen haben sich geändert. */
  async function loadWorld() {
    const id = ++worldId
    worldLoading = true
    try {
      const result = await api.world()
      if (id === worldId) {
        const switched = result.features.allianceMap !== world.value.features.allianceMap
        const redesigned = result.features.graphicPacks !== world.value.features.graphicPacks
        const resounded = result.features.soundPacks !== world.value.features.soundPacks
        const rewards = world.value.rewards
        world.value = complete(result)
        if (rewards !== NO_REWARDS) announce(rewards)
        if (switched) void loadAllianceMap()
        if (redesigned) void loadDesigns()
        if (resounded) void loadSounds()
      }
    } catch (e) {
      handleSessionError(e)
    } finally {
      if (id === worldId) worldLoading = false
    }
  }
  /** Kam gerade etwas Neueres an, darf eine noch laufende Abfrage es nicht mit älterem Stand überschreiben. */
  function renewWorld() {
    if (worldLoading) void loadWorld()
  }

  let mapId = 0
  /** Mitglieder sind dazugekommen oder gegangen, oder das Team hat die gemeinsame Karte umgeschaltet. */
  async function loadAllianceMap() {
    const id = ++mapId
    const before = comrades.value
    const map = await api.allianceMap().catch((e) => void handleSessionError(e))
    if (!map || id !== mapId) return
    memberBuildings.value = keepMap(memberBuildings.value, map.buildings)
    // Während der Abfrage kann schon ein neuerer Stand angekommen sein.
    comrades.value = new Map(keepFiner(comrades.value, map.vehicles).map((v) => {
      const known = comrades.value.get(v.id) ?? before.get(v.id)
      return [v.id, known && known.version > v.version ? known : v]
    }))
  }

  let designId = 0
  /** Pause bis zum nächsten Versuch, wächst mit jedem Fehlschlag. */
  const DESIGN_PAUSE = 8_000
  let designPause = DESIGN_PAUSE
  /** Grafikpacks und die Gestaltung der Wachen, eigene und die der anderen Mitglieder. */
  async function loadDesigns() {
    if (viewedPlayer) return
    const id = ++designId
    const loaded = await api.designs().catch((e) => void handleSessionError(e))
    // Sonst bliebe bis zum nächsten Laden der Seite alles bei den mitgelieferten Grafiken.
    if (!loaded && id === designId && phase.value === 'game') {
      clearTimeout(designTimer)
      designTimer = setTimeout(loadDesigns, designPause * (1 + Math.random()))
      designPause = Math.min(designPause * 2, 300_000)
    }
    if (loaded) designPause = DESIGN_PAUSE
    if (loaded && id === designId && JSON.stringify(loaded) !== JSON.stringify(designs.value)) designs.value = loaded
  }

  let soundTimer: ReturnType<typeof setTimeout> | undefined
  let soundPause = DESIGN_PAUSE
  /** Töne des gewählten Soundpacks. Bis sie da sind, klingt alles wie üblich. */
  async function loadSounds() {
    if (viewedPlayer) return
    clearTimeout(soundTimer)
    const complete = await loadSamples().catch(() => false)
    if (complete) soundPause = DESIGN_PAUSE
    else if (phase.value === 'game') {
      clearTimeout(soundTimer)
      soundTimer = setTimeout(loadSounds, soundPause * (1 + Math.random()))
      soundPause = Math.min(soundPause * 2, 300_000)
    }
  }

  function markNewsRead() {
    newsSeen.value = world.value.newsAt ?? ''
    localStorage.setItem('newsSeen', newsSeen.value)
  }

  /** Geht die Meldung nicht durch, kommt das Pop-up beim nächsten Laden noch einmal. */
  function closePopup({ id, round }: Popup) {
    hiddenPopups.value = new Set(hiddenPopups.value).add(`${id}/${round}`)
    api.readPopup(id).catch(() => undefined)
  }

  /** Mit der Antwort gilt es auch als gelesen. */
  async function answerPopup({ id, round }: Popup, answer: PopupAnswer) {
    try {
      await api.answerPopup(id, answer)
      hiddenPopups.value = new Set(hiddenPopups.value).add(`${id}/${round}`)
      toast('Danke für deine Antwort!', 'success')
      return true
    } catch (e) {
      toast(e instanceof Error ? e.message : 'Die Antwort kam nicht an.', 'error')
      return false
    }
  }

  function hideBanner(id: number) {
    hiddenBanners.value = new Set(hiddenBanners.value).add(id)
  }

  function receive(event: LiveEvent) {
    lastEvent = Date.now()
    if (pending) pending.push(event)
    else {
      applying = true
      try {
        apply(event)
      } finally {
        applying = false
      }
    }
  }

  /** Der gemeinsame Raum einer globalen Lage hat gerade geöffnet oder ruft zum Sammeln auf, siehe StagingNotice und StagingCall. */
  function announceArea(area: StagingArea) {
    if (me.value?.social || me.value?.practice) return
    toast(`„${area.name}“ ist offen. Alarmiere jetzt Fahrzeuge dorthin.`, 'success')
    if (sound.value && !secondRole) playAlert()
    notifyHidden('staging', 'Der Bereitstellungsraum ist offen', area.name, () => (dialog.value = { kind: 'staging', id: area.id }))
  }

  function apply(event: LiveEvent) {
    switch (event.type) {
      case 'mission.created':
        if (!finished.has(event.data.id) && putNewer(missions, event.data)) {
          if (event.data.global) toast(`Globale Großschadenslage für alle: ${event.data.keyword}, ${event.data.address}`)
          // Während eines Events kommt jede Minute einer dazu, die Meldung steht beim Beginn.
          else if (event.data.special === 'ALLIANCE_EVENT') break
          else if (event.data.special) toast(`${event.data.special === 'EVENT' ? 'Event' : 'Sondereinsatz'}: ${[event.data.keyword, event.data.address].filter(Boolean).join(', ')}`)
          else if (event.data.major) toast(`Großlage für den Verbund: ${event.data.keyword}, ${event.data.address}`)
          // Ein Notruf klingelt, bis jemand abhebt, siehe ringing.ts.
          if (sound.value && !secondRole && !event.data.call) playAlert()
          const { id, call, keyword, address } = event.data
          notifyHidden('mission', call ? 'Ein Notruf wartet' : `Neuer Einsatz: ${keyword}`, address, () => (dialog.value = { kind: 'mission', id }))
        }
        break
      case 'mission.shared':
        withdrawn.delete(event.data.id)
        if (!finished.has(event.data.id) && putNewer(missions, event.data) && event.data.ownerId !== me.value?.id && reaches(event.data)) {
          toast(`${event.data.ownerName} gibt einen Einsatz frei: ${event.data.keyword}, ${event.data.address}`)
        }
        break
      case 'mission.withdrawn':
        if (missions.value.get(event.data.id)?.ownerId === me.value?.id) break
        withdrawn.add(event.data.id)
        missions.value.delete(event.data.id)
        triggerRef(missions)
        if (dialog.value?.kind === 'mission' && dialog.value.id === event.data.id) dialog.value = null
        break
      case 'mission.updated':
        if (!finished.has(event.data.id) && !withdrawn.has(event.data.id)) {
          const old = missions.value.get(event.data.id)
          const before = old?.keyword
          const concerned = isMajor(event.data) || !event.data.major && event.data.ownerId === me.value?.id
          // Das eigene Einstufen eines Notrufs ändert das Stichwort auch, ist aber keine Neuigkeit.
          const news = before !== event.data.keyword && event.data.call?.state !== 'CLASSIFIED'
          if (putNewer(missions, event.data) && concerned && before && news) {
            const what = old?.call ? 'Lage anders als gemeldet' : 'Lage verschärft'
            toast(`${what}: ${event.data.keyword}, ${event.data.address}`, 'error')
            if (sound.value && !secondRole) playAlert()
          }
        }
        break
      case 'mission.deleted':
        finished.add(event.data.id)
        if (missions.value.delete(event.data.id)) triggerRef(missions)
        if (dialog.value?.kind === 'mission' && dialog.value.id === event.data.id) dialog.value = null
        break
      case 'moderation.waiting':
        toast(`Für das Team: ${event.data.text}. Entscheiden kannst du im Admin-Bereich.`)
        break
      case 'admin.notice':
        notice.value = event.data.text
        if (sound.value && !secondRole) playAlert()
        break
      case 'inbox.updated':
        if (event.data.unread > inboxUnread.value) toast('Neue Nachricht im Postfach')
        inboxUnread.value = event.data.unread
        break
      case 'application.changed':
        applicationVersion.value++
        void loadWorld()
        break
      case 'device.question':
        deviceQuestion.value = true
        break
      case 'world.changed':
        // Nach einer Meldung an alle fragen nicht alle im selben Augenblick.
        worldTimer ??= setTimeout(() => {
          worldTimer = undefined
          void loadWorld()
        }, Math.random() * 3000)
        break
      case 'staging.updated':
        if (!isOpen(event.data, serverNow())) {
          comingAreas.value.set(event.data.id, event.data)
          triggerRef(comingAreas)
          break
        }
        if (comingAreas.value.delete(event.data.id)) triggerRef(comingAreas)
        // Ein globaler Raum öffnet sich für alle, auch mitten im Spiel. Zu einer geplanten Lage meldet sich `staging.announced`.
        if (!event.data.userId && (!event.data.startsAt || event.data.missionIds.length) && !stagingAreas.value.has(event.data.id)) announceArea(event.data)
        stagingAreas.value.set(event.data.id, event.data)
        triggerRef(stagingAreas)
        break
      case 'staging.announced':
        // Auch wenn der Raum schon lange offen ist.
        if (comingAreas.value.delete(event.data.id)) triggerRef(comingAreas)
        stagingAreas.value.set(event.data.id, event.data)
        triggerRef(stagingAreas)
        announceArea(event.data)
        break
      case 'containers.updated':
        containers.value = new Map(event.data.map((c) => [c.id, c]))
        if (dialog.value?.kind === 'container' && !containers.value.has(dialog.value.id)) dialog.value = null
        break
      case 'traffic.updated':
        traffic.value = event.data
        break
      case 'patrols.updated':
        patrols.value = event.data
        break
      case 'notes.updated':
        setNotes(event.data.notes, event.data.ignored)
        break
      case 'staging.vehicles':
        stagingMoved.value = event.data
        break
      case 'staging.removed':
        if (comingAreas.value.delete(event.data.id)) triggerRef(comingAreas)
        if (stagingAreas.value.delete(event.data.id)) triggerRef(stagingAreas)
        if (dialog.value?.kind === 'staging' && dialog.value.id === event.data.id) dialog.value = null
        break
      case 'globalSchool.updated':
      case 'globalSchool.removed': {
        const changed = event.data
        const others = world.value.globalSchools.filter((s) => s.id !== changed.id)
        world.value = { ...world.value, globalSchools: 'name' in changed ? [...others, changed].sort((a, b) => a.name.localeCompare(b.name, 'de') || a.id - b.id) : others }
        renewWorld()
        break
      }
      case 'events.updated':
        world.value = { ...world.value, events: event.data }
        renewWorld()
        break
      case 'rewards.updated':
        setRewards(event.data)
        renewWorld()
        break
      case 'quests.changed':
        useQuests().renew()
        break
      case 'board.changed':
        useBoard().renew()
        break
      case 'mission.board':
        useMissionBoards().changed(event.data)
        break
      case 'clinic.changed':
        useClinics().touched(event.data.id, event.data.trips)
        break
      case 'list.changed':
        ({ sites: useSites, market: useMarket, bank: useBank, blueprints: useBlueprints, plans: usePlans, funds: useFunds })[event.data.list]().renew()
        break
      case 'friends.changed':
        useFriends().renew()
        aaoShared.value++
        if (event.data.request) toast(`${event.data.request} möchte mit dir befreundet sein. Antworten kannst du unter „Gemeinschaft“ → „Freunde“.`)
        break
      case 'medals.earned': {
        const { names, credits } = event.data
        const title = names.length === 1 ? 'Neue Auszeichnung!' : `${names.length} neue Auszeichnungen!`
        cheer.value = { title, text: names.slice(0, 4).join(', ') + (names.length > 4 ? ` und ${names.length - 4} weitere` : ''), credits }
        break
      }
      case 'ticket.updated':
        if (event.data.unread > world.value.unreadTickets) toast('In einem Ticket gibt es etwas Neues')
        world.value = { ...world.value, unreadTickets: event.data.unread }
        renewWorld()
        ticketChange.value = { id: event.data.id, key: Date.now() }
        break
      case 'deck.command':
        deckCommand.value = event.data
        break
      case 'deck.changed':
        deckVersion.value++
        break
      case 'state.reset':
        void loadSnapshot()
        break
      case 'catalog.changed':
        catalogTimer ??= setTimeout(() => {
          catalogTimer = undefined
          void loadSnapshot()
        }, Math.random() * 5000)
        break
      case 'mission.finished': {
        const { id, success, credits, rewarded } = event.data
        // Beteiligte einer globalen Lage bekommen eine eigene Nachricht mit ihrem Anteil.
        if (rewarded?.includes(me.value?.id ?? 0)) break
        const mission = missions.value.get(id)
        finished.add(id)
        if (mission) {
          missions.value.delete(id)
          triggerRef(missions)
          if (success && mission.ownerId === me.value?.id && sound.value && !secondRole) playEffect('done')
          if (success && credits > 0) reward.value = { id, credits, lat: mission.lat, lon: mission.lon }
          if (success && credits > 0) toast(`${mission.keyword}: +${formatNumber(credits)} Credits`, 'success', viewedPlayer ? undefined : id)
          // Fremde Einsätze ohne eigene Beteiligung verschwinden still.
          else if (isMajor(mission) || mission.special !== 'ALLIANCE_EVENT' && mission.ownerId === me.value?.id) {
            toast(`${mission.keyword} ist ${success ? 'abgeschlossen' : 'beendet'}`, 'info', viewedPlayer || mission.ownerId !== me.value?.id ? undefined : id)
          }
          if (success && mission.ownerId === me.value?.id && me.value.settings.tutorial && !secondRole) {
            void setTutorial(false)
            if (me.value.practice) dialog.value = { kind: 'practice', finished: true }
            else if (me.value.settings.simple) cheer.value = { title: 'Dein erster Einsatz ist geschafft!', text: 'So läuft jeder Einsatz: alarmieren, abarbeiten, Credits bekommen. Oben steht jetzt immer dein nächstes Ziel.', credits }
            // Wer gerade etwas anderes offen hat, wird nicht unterbrochen.
            else if (!dialog.value || (dialog.value.kind === 'mission' && dialog.value.id === id)) dialog.value = { kind: 'tour', finished: true }
            else notice.value = 'Glückwunsch, dein erster Einsatz ist geschafft! Was noch alles geht, zeigen dir die Lektionen unter „Hilfe“, „Anleitung“.'
          }
        }
        if (dialog.value?.kind === 'mission' && dialog.value.id === id) dialog.value = null
        break
      }
      case 'vehicle.status':
      case 'vehicle.route':
        putNewer(vehicles, event.data)
        break
      case 'building.updated':
        buildings.value.set(event.data.id, event.data)
        triggerRef(buildings)
        break
      case 'sounds.changed':
        void loadSounds()
        break
      case 'graphics.changed':
        // Nach einer Meldung an alle fragen nicht alle im selben Augenblick.
        clearTimeout(designTimer)
        designTimer = setTimeout(loadDesigns, event.data.everyone ? Math.random() * 5000 : 100)
        break
      case 'alliance.vehicle':
        // Bei globalen Großlagen kommen hier auch die eigenen an.
        if (event.data.userId !== me.value?.id) putNewer(comrades, event.data)
        break
      case 'alliance.building':
        memberBuildings.value.set(event.data.id, event.data)
        triggerRef(memberBuildings)
        break
      case 'alliance.buildingRemoved':
        if (memberBuildings.value.delete(event.data.id)) triggerRef(memberBuildings)
        break
      case 'alliance.updated':
        if (event.data.id !== alliance.value?.id || event.data.version >= alliance.value.version) {
          const treasury = event.data.version < treasuryVersion ? alliance.value?.treasury : undefined
          const members = (a?: Alliance) => a?.members.map((m) => m.id).sort().join()
          const changed = members(alliance.value) !== members(event.data)
          const same = alliance.value?.id === event.data.id
          const running = same ? alliance.value?.event : undefined
          const started = same ? event.data.event : undefined
          if (started && started.id !== running?.id) {
            toast(`Verbandsevent „${started.name}“ hat begonnen. Bis ${formatClock(started.endsAt)} Uhr gibt es laufend Einsätze für euch alle.`, 'success')
            if (sound.value && !secondRole) playAlert()
          } else if (running && !started) toast(`Verbandsevent „${running.name}“ ist zu Ende. Offene Einsätze könnt ihr noch abarbeiten.`)
          alliance.value = treasury === undefined ? event.data : { ...event.data, treasury }
          if (changed) {
            void loadAllianceMap()
            void loadDesigns()
          }
        }
        break
      case 'alliance.treasury':
        if (alliance.value && event.data.version >= Math.max(treasuryVersion, alliance.value.version)) {
          treasuryVersion = event.data.version
          alliance.value = { ...alliance.value, treasury: event.data.treasury }
        }
        break
      case 'alliance.membership':
        // Mit dem Verbund ändern sich Einsätze, Gebäude, Chat und Funk auf einmal.
        void loadSnapshot()
        break
      case 'alliance.schools':
        schoolsVersion.value++
        break
      case 'alliance.requests': {
        const known = new Set(allianceRequests.value.map((r) => r.allianceId))
        const invitation = event.data.find((r) => r.kind === 'INVITATION' && !known.has(r.allianceId))
        if (invitation) toast(`Einladung in den Verbund ${invitation.name}`)
        allianceRequests.value = event.data
        break
      }
      case 'chat.message':
        chat.value = chat.value.filter((m) => m.id !== event.data.id)
        if (!event.data.deleted) {
          chat.value = [...chat.value, event.data].sort((a, b) => a.id - b.id).slice(-CHAT_LIMIT)
          if (!isMine(event.data) && !ignored.value.has(event.data.userId)) {
            if (chatSound.value && !secondRole) playChat()
            if (event.data.recipientId || mentions(splitMentions(event.data.text, alliance.value?.members.map((m) => m.name) ?? []), me.value?.name)) {
              notifyHidden('chat', `${event.data.author} schreibt dir`, event.data.text)
            }
          }
        }
        break
      case 'alliance.radio':
      case 'radio.message':
        if (event.data.handled) {
          radio.value = radio.value.filter((r) => r.id !== event.data.id)
        } else if (!radio.value.some((r) => r.id === event.data.id)) {
          const list = [event.data, ...radio.value].sort((a, b) => b.id - a.id)
          // Offene Sprechwünsche bleiben stehen, auch wenn viele neue Meldungen kommen.
          radio.value = list.filter((r, i) => i < RADIO_LIMIT || (r.status === 5 && mayAnswer(r)))
          if (isMine(event.data)) hearRadio(event.data)
        }
        break
      case 'crew.call':
        adoptCrewCall(event.data)
        break
      case 'credits.changed':
        // Zwei fast gleichzeitige Buchungen können in falscher Reihenfolge ankommen.
        if (me.value && event.data.transactionId > lastTransactionId) {
          lastTransactionId = event.data.transactionId
          me.value = { ...me.value, credits: event.data.credits, rankPoints: event.data.rankPoints }
        }
        break
      case 'rank.reached':
        promotion.value = event.data
        break
      case 'course.finished':
        toast(`Lehrgang ${event.data.training} beendet, Teilnehmer: ${event.data.participants}${event.data.followUp ? `. An der Schule geht es weiter mit: ${event.data.followUp}` : ''}`, 'success')
        if (event.data.problem) toast(`Nicht alle können zum Folgelehrgang bleiben: ${event.data.problem}. Sie fahren heim.`)
        break
      case 'construction.finished': {
        const { building, work } = event.data
        toast(work ? `${building}: ${work} ist fertig` : `${building} ist fertig gebaut`, 'success')
        break
      }
      case 'campaign.finished': {
        const { building, joined, noSpace } = event.data
        toast(`Personalwerbung für ${building} beendet, neu dabei: ${joined}${noSpace ? '. Für weitere war kein Platz' : ''}`, 'success')
        break
      }
      case 'aao.updated':
        aao.value = event.data
        break
      case 'aao.shared':
        aaoShared.value++
        break
      case 'me.updated':
        me.value = event.data
        break
      case 'maintenance':
        // Teammitglieder bleiben im Spiel. Für alle anderen antwortet der Server mit 503.
        if (event.data.enabled) void loadSnapshot()
        break
    }
  }

  /** Übernimmt einen Datensatz nur, wenn er nicht älter ist als der vorhandene. */
  function putNewer<T extends { id: number; version: number }>(target: { value: Map<number, T> }, item: T): boolean {
    const old = target.value.get(item.id)
    if (old && old.version > item.version) return false
    target.value.set(item.id, item)
    if (target.value === (vehicles.value as unknown)) renewVehicles()
    else if (target.value === (comrades.value as unknown)) renewComrades()
    // Ein neuer Einsatz ist sofort da, bei einer Großlage ändern sich bestehende aber viele Male je Sekunde.
    else if (old && target.value === (missions.value as unknown)) renewMissions()
    else triggerRef(target as Parameters<typeof triggerRef>[0])
    return true
  }
  /** In großen Verbünden melden sich oft viele Fahrzeuge und Einsätze zugleich. Gezeichnet wird dann nur einmal. */
  const pause = () => (isLean.value ? 500 : 120)
  const renewVehicles = bundled(() => triggerRef(vehicles), pause)
  const renewComrades = bundled(() => triggerRef(comrades), pause)
  const renewMissions = bundled(() => triggerRef(missions), pause)

  /** Beendet Verbindung und Abfragen. Eine noch laufende Abfrage wird durch die neue ID verworfen. */
  function stop() {
    silence()
    hangUp()
    callsHeard.clear()
    accepted.clear()
    heard.clear()
    loadId++
    pending = null
    lastTransactionId = 0
    clearInterval(resyncTimer)
    clearTimeout(designTimer)
    designId++
    designs.value = { players: [], packs: [] }
    live?.stop()
    live = undefined
    unwatch?.()
    unwatch = undefined
    clearTimeout(retryTimer)
    clearTimeout(worldTimer)
    clearTimeout(catalogTimer)
    retryTimer = worldTimer = catalogTimer = undefined
    connected.value = false
    dialog.value = null
    notice.value = ''
    promotion.value = undefined
    reward.value = undefined
    cheer.value = undefined
    placing.value = null
    selectedVehicleId.value = undefined
  }

  async function logout() {
    // Danach dürfte sich das Fenster beim Stream Deck nicht mehr abmelden.
    if (has('streamDeck')) await api.hideDeck(deckTab).catch(() => undefined)
    await attempt(() => api.logout())
    stop()
    phase.value = 'login'
  }

  async function setTempo(change: Partial<Tempo & { speed: number }>) {
    if (!me.value) return
    const profile = await attempt(() => api.setTempo({ ...me.value!.tempo, speed: me.value!.gameSpeed, ...change }))
    if (profile) me.value = profile
  }

  /** Hält neue Einsätze an. Danach geht es so häufig weiter wie vorher. */
  async function togglePause() {
    if (!me.value) return
    const running = me.value.gameSpeed
    const next = running ? 0 : resumeSpeed(localStorage.getItem('speed'), limits.value.maxSpeed)
    const profile = await attempt(() => api.setSpeed(next))
    if (!profile) return
    if (running) localStorage.setItem('speed', String(running))
    me.value = profile
  }

  const traffic = ref<Obstacle[]>([])
  const patrols = ref<Patrols>({ routes: [], running: [] })
  const notes = ref(new Map<string, string>())
  /** Spieler, von denen der Chat nichts zeigt. */
  const ignored = ref(new Map<number, string>())
  function setNotes(list: Note[], players: IgnoredPlayer[]) {
    notes.value = new Map(list.map((n) => [`${n.kind}${n.refId}`, n.text]))
    ignored.value = new Map(players.map((p) => [p.id, p.name]))
  }
  const noteOf = (kind: NoteKind, id: number) => notes.value.get(`${kind}${id}`) ?? ''
  const writeNote = (kind: NoteKind, id: number, text: string) => attempt(() => api.writeNote(kind, id, text).then(() => true))
  const ignorePlayer = (id: number, on: boolean) => attempt(() => api.ignorePlayer(id, on).then(() => true))
  /** Der Chat ohne die Nachrichten ignorierter Spieler. */
  const shownChat = computed(() => chat.value.filter((m) => !ignored.value.has(m.userId)))

  /** Das Menü „Ebenen“: Der Knopf sitzt in der Seitenleiste, die Karte zeigt es an. */
  const layerMenu = ref(false)
  /** Fahrzeuge auf der Karte größer als die Straße, leichter zu treffen. */
  const largeVehicles = ref(localStorage.getItem('largeVehicles') === 'on')
  watch(largeVehicles, (on) => localStorage.setItem('largeVehicles', on ? 'on' : 'off'))
  const darkMap = ref(localStorage.getItem('darkMap') === 'on')
  watch(darkMap, (on) => localStorage.setItem('darkMap', on ? 'on' : 'off'))
  /** 3D-Karte und ihr Gelände, wie die dunkle Karte nur auf diesem Gerät. */
  const deepMap = ref(localStorage.getItem('deepMap') === 'on')
  watch(deepMap, (on) => localStorage.setItem('deepMap', on ? 'on' : 'off'))
  const hills = ref(localStorage.getItem('hills') !== 'off')
  watch(hills, (on) => localStorage.setItem('hills', on ? 'on' : 'off'))

  function toggleSound() {
    sound.value = !sound.value
    localStorage.setItem('sound', sound.value ? 'on' : 'off')
    if (sound.value) playAlert()
    else ['alert', 'alarm', 'done'].forEach(hush)
  }

  function toggleVoice() {
    voice.value = !voice.value
    localStorage.setItem('voice', voice.value ? 'on' : 'off')
    if (!voice.value) silence()
  }

  /** Liest einen Funkspruch vor, soweit es dafür Aufnahmen gibt. */
  function say(text: string, { missionId, vehicleId, ...speaker }: Speaker & { missionId?: number; vehicleId?: number }, urgent = false) {
    if (!voice.value || !has('radioVoice') || viewedPlayer) return
    playSpeech(text, { missionId, vehicleId, ...speaker }, urgent)
  }
  function playSpeech(text: string, { missionId, vehicleId, ...speaker }: Speaker & { missionId?: number; vehicleId?: number }, urgent = false) {
    const mission = missionId ? missions.value.get(missionId) : undefined
    void speak(text, { ...speaker, mission, ambience: ambience.value, approach: () => mission && approaching(mission.id, vehicleId) }, urgent)
  }

  const phoneOn = () => phoneVoice.value && has('phoneVoice') && !viewedPlayer
  function togglePhoneVoice() {
    phoneVoice.value = !phoneVoice.value
    localStorage.setItem('phoneVoice', phoneVoice.value ? 'on' : 'off')
    if (phoneVoice.value) unlock()
    else {
      hangUp()
      if (crewCall.value) silenceCall(`crew:${crewCall.value.id}`)
    }
  }
  /** Im Klick aufrufen, der ein Gespräch eröffnet: Später dürfte die Seite nicht mehr von selbst sprechen. */
  const readyToTalk = () => void (phoneOn() && unlock())
  /** Bis zu welcher Zeile ein Notruf in dieser Sitzung schon zu hören war. */
  const callsHeard = new Map<number, number>()
  /** Der Spieler nimmt ab. Erst damit spricht der Anrufer, ein wieder geöffnetes Gespräch wiederholt sich nicht. */
  function pickUp(missionId: number) {
    callsHeard.set(missionId, 0)
    readyToTalk()
  }
  /** Spricht, was im offenen Gespräch neu dazugekommen ist. */
  function followCall(mission: Mission) {
    if (!mission.call?.answered) return
    const total = mission.call.answers.length + 1
    const from = callsHeard.get(mission.id) ?? total
    callsHeard.set(mission.id, total)
    if (from < total && phoneOn()) void tell(callLines(mission, has('realVoices')).filter((l) => l.at >= from))
  }
  const hearLine = (line: CallLine | undefined) => {
    if (line && phoneOn()) void tell([line], true)
  }
  /** Einen Satz des Anrufers noch einmal hören, 0 ist die Begrüßung. */
  const hearCaller = (mission: Mission, at: number) => {
    readyToTalk()
    hearLine(callLines(mission, has('realVoices')).find((l) => l.at === at && l.speaker !== 'CONTROL'))
  }
  /** Ein Satz der Besatzung im Einzelruf. Zu den festen Texten gibt es Aufnahmen aus dem Funk. */
  async function hearCrew(call: CrewCall, at: number) {
    if (has('phoneVoice') ? !phoneVoice.value : !voice.value || !has('radioVoice')) return
    const line = crewLine(call, at, has('realVoices'))
    await loadVoices()
    if (crewCall.value?.id !== call.id) return
    hangUp()
    // Auch wer Sprechwünsche stumm hat, hört am Telefon die Aufnahme und nicht die Stimme des Browsers.
    if (!viewedPlayer && canSpeak(line.text, false)) playSpeech(line.text, { missionId: call.missionId, vehicleId: call.vehicleId, key: line.key }, true)
    else hearLine(line)
  }

  /** Das nächste andere Fahrzeug, das mit Blaulicht auf diese Einsatzstelle zufährt. */
  function approaching(missionId: number, except?: number) {
    const next = [...vehicles.value.values(), ...comrades.value.values()]
      .filter((v) => v.missionId === missionId && v.id !== except && v.status === 3 && v.arriveAt && isEmergency(v))
      .map((v) => ({ vehicle: v, arrival: (new Date(v.arriveAt!).getTime() - now.value) / 1000 }))
      .filter((v) => v.arrival > 0)
      .sort((a, b) => a.arrival - b.arrival)[0]
    const type = next && vehicleType.value.get(next.vehicle.typeId)
    const horn = hornOf(type, next?.vehicle.airHorn)
    return next && (horn || type?.icon === 'helicopter') ? { horn, sample: hornSample(type, horn), arrival: next.arrival } : undefined
  }

  /** Angenommene Sprechwünsche, deren Lagemeldung noch unterwegs ist. */
  const accepted = new Map<number, number>()
  const heard = new Set<number>()
  const listenToControl = () => say('Hier Leitstelle, kommen.', { control: true })

  /** Gesprochen wird nur, was der Spieler angenommen hat. Ein neuer Sprechwunsch meldet sich bloß mit einem Ton. */
  function hearRadio(message: RadioMessage) {
    if (message.status === 5 && (message.request || vehicles.value.get(message.vehicleId)?.status !== 6)) {
      if (requestSound.value && !secondRole && !viewedPlayer) playCall()
      const vehicle = vehicles.value.get(message.vehicleId)
      if (vehicle) notifyHidden('radio', `Sprechwunsch: ${vehicle.callsign}`, message.text, message.missionId ? () => (dialog.value = { kind: 'mission', id: message.missionId! }) : undefined)
      return
    }
    const until = accepted.get(message.vehicleId)
    if (!until || message.control || message.status === 5) return
    accepted.delete(message.vehicleId)
    if (until > Date.now()) say(message.text, { missionId: message.missionId, vehicleId: message.vehicleId })
  }

  /** Antwortet auf eine angekündigte Lagemeldung mit „Kommen“. */
  async function answerReport(message: RadioMessage) {
    // Die Meldung kann vor der Antwort des Servers eintreffen.
    accepted.set(message.vehicleId, Date.now() + ANSWER_MS)
    listenToControl()
    if (!(await attempt(() => api.answerRadio(message.id).then(() => true)))) accepted.delete(message.vehicleId)
  }

  /** Eine alte Meldung noch einmal hören. */
  const canListen = (message: RadioMessage) =>
    voice.value && has('radioVoice') && !viewedPlayer && isMine(message) && canSpeak(message.text, message.control)
  const listen = (message: RadioMessage) => say(message.text, { missionId: message.missionId, vehicleId: message.vehicleId, control: message.control }, true)

  function toggleAmbience() {
    ambience.value = !ambience.value
    localStorage.setItem('ambience', ambience.value ? 'on' : 'off')
  }

  function toggleCoverHints() {
    coverHints.value = !coverHints.value
    localStorage.setItem('coverHints', coverHints.value ? 'on' : 'off')
  }

  function toggleCloseAfterAlarm() {
    closeAfterAlarm.value = !closeAfterAlarm.value
    localStorage.setItem('closeAfterAlarm', closeAfterAlarm.value ? 'on' : 'off')
  }

  function toggleRequestSound() {
    requestSound.value = !requestSound.value
    localStorage.setItem('requestSound', requestSound.value ? 'on' : 'off')
    if (requestSound.value) playCall()
  }

  function toggleChatSound() {
    chatSound.value = !chatSound.value
    localStorage.setItem('chatSound', chatSound.value ? 'on' : 'off')
    if (chatSound.value) playChat()
    else hush('chat')
  }

  /** Verbundsfunk an oder aus. Danach den Zustand laden, denn die Meldungen der anderen fehlen noch. */
  async function toggleAllianceRadio() {
    if (!me.value) return
    const allianceRadio = !me.value.settings.allianceRadio
    if (await changeSettings({ allianceRadio })) await loadSnapshot()
  }

  let lastSave: Promise<unknown> = Promise.resolve()
  /**
   * Speichert einzelne Einstellungen. Der Server erwartet immer alle, deshalb läuft eine Anfrage nach der anderen und
   * jede baut auf dem Ergebnis der vorigen auf. Die Anordnung der Fenster geht nur mit, wenn sie sich ändert.
   */
  function saveSettings(change: Partial<PlayerSettings>): Promise<Profile> {
    const result = lastSave.catch(() => undefined).then(async () => {
      const profile = await api.saveSettings({ ...me.value!.settings, layout: undefined, ...change })
      if (me.value?.id === profile.id) me.value = profile
      return profile
    })
    lastSave = result
    return result
  }

  /** Wie `saveSettings`, meldet Fehler aber selbst. */
  async function changeSettings(change: Partial<PlayerSettings>) {
    if (!me.value || viewedPlayer) return undefined
    return attempt(() => saveSettings(change))
  }

  /** Einführung für neue Spieler starten oder beenden, der Stand liegt auf dem Server. */
  async function setTutorial(running: boolean) {
    if (!me.value || viewedPlayer || me.value.settings.tutorial === running) return
    await changeSettings({ tutorial: running })
  }

  /** Beginnt in der Übungsstadt. Klappt das nicht, geht es wie sonst in der eigenen Stadt weiter. */
  async function beginPractice() {
    const profile = await attempt(() => api.beginPractice())
    if (profile) me.value = profile
    return !!profile
  }
  /** Beendet die Übung. Der Server löscht alles davon, danach geht es von vorn los. */
  async function endPractice() {
    const profile = await attempt(() => api.endPractice())
    if (!profile) return false
    me.value = profile
    placing.value = null
    selectedVehicleId.value = undefined
    await loadSnapshot()
    dialog.value = { kind: 'start' }
    return true
  }

  /** Angekündigte Lagemeldung eines eigenen Fahrzeugs. */
  const reportOf = (vehicleId: number) =>
    radio.value.find((r) => r.vehicleId === vehicleId && r.request && !r.handled && isMine(r))
  /** Angezeigter Status: Wer eine Lagemeldung ankündigt, drückt die 5, arbeitet aber weiter. */
  const statusOf = (vehicle: Vehicle) => (vehicle.status === 4 && reportOf(vehicle.id) ? 5 : vehicle.status)

  /** Öffnet den Sprechwunsch. Aus dem Einsatzfenster heraus geht es danach dorthin zurück. */
  function openTransport(vehicleId: number) {
    const request = radio.value.find((r) => r.vehicleId === vehicleId && r.status === 5 && !r.handled && !r.request && isMine(r))
    if (request && !heard.has(request.id)) {
      heard.add(request.id)
      listenToControl()
      say(request.text, { missionId: request.missionId, vehicleId })
    }
    dialog.value = {
      kind: 'transport',
      id: vehicleId,
      missionId: dialog.value?.kind === 'mission' ? dialog.value.id : undefined,
    }
  }

  function openPatient(missionId: number, personId: number) {
    dialog.value = { kind: 'patient', id: personId, missionId, back: dialog.value?.kind === 'mission' }
  }

  function closePatient() {
    if (dialog.value?.kind !== 'patient') return
    const { missionId, back } = dialog.value
    dialog.value = back && missions.value.has(missionId) ? { kind: 'mission', id: missionId } : null
  }

  /** Schließt die Fahrzeugdetails. Aus der Wache heraus geht es dorthin zurück. */
  function closeVehicle() {
    if (dialog.value?.kind !== 'vehicle') return
    const { from } = dialog.value
    dialog.value = from === undefined ? null : { kind: 'building', id: from }
  }

  /** Nach dem Kauf geht es zurück zur Wache. */
  function closeShop() {
    if (dialog.value?.kind === 'shop') dialog.value = { kind: 'building', id: dialog.value.id }
  }

  function closeTransport() {
    if (dialog.value?.kind !== 'transport') return
    const { missionId } = dialog.value
    dialog.value = missionId !== undefined && missions.value.has(missionId) ? { kind: 'mission', id: missionId } : null
  }

  /** Zentriert die Karte auf die aktuelle Position und zeigt die Route. */
  function locate(vehicle: Vehicle) {
    const position = vehicle.route && vehicle.departAt
      ? poseAt(vehicle.route, serverNow() - new Date(vehicle.departAt).getTime())
      : vehicle
    selectedVehicleId.value = vehicle.id
    focusOn(position.lat, position.lon)
  }

  /** Antwort und Live-Meldung können sich überholen, dann gewinnt der weitere Verlauf. */
  function adoptCrewCall(call: CrewCall) {
    const ended = (c: CrewCall) => c.state === 'DONE' || c.state === 'MISSED'
    const before = crewCall.value
    if (before?.id === call.id && (ended(before) || before.talk.length > call.talk.length
      || (before.state === 'ACTIVE' && call.state === 'RINGING'))) return
    if (before?.id === call.id) {
      const news = call.talk.length > before.talk.length || (!before.opening && !!call.opening)
      // Mit zwei Fenstern spricht nur das, in dem das Gespräch offen ist.
      if (news && (!secondRole || dialog.value?.kind === 'crewCall')) void hearCrew(call, call.talk.length)
    }
    crewCall.value = ended(call) && dialog.value?.kind !== 'crewCall' ? undefined : call
  }

  function focusOn(lat: number, lon: number, zoom = 15, pin?: string) {
    focus.value = { lat, lon, zoom, key: Date.now(), pin }
  }

  return {
    ownStations,
    phase, crowded, config, holiday, connected, updating, me, buildingTypes, vehicleTypes, equipmentTypes, buildings, vehicles, missions, stagingAreas, comingAreas, containers, stagingMoved, radio, crewCall, adoptCrewCall, toasts, dialog,
    funds, beginPractice, endPractice, placing, focus, mapCenter, selectedVehicleId, sound, now, maxMissions, stationLimit, byStation, vehiclesOf, vehicleType, equipmentType, typeOf, peopleAt, usedSlots, takenSlots, freeStorage, buildingType,
    serverNow, toast, attempt, expectLive, start, logout, setTempo, togglePause, toggleSound, loadSounds, focusOn, locate,
    setTutorial, saveSettings, changeSettings, unsaved, openTransport, closeTransport, answerReport, canListen, listen, ambience, toggleAmbience, closeAfterAlarm, toggleCloseAfterAlarm, coverHints, toggleCoverHints, openPatient, closePatient, closeShop, closeVehicle, apply, vehicleRoles, schoolsVersion, trainings, aao, aaoShared, limits,
    alliance, allianceRequests, majorTemplates, chat, inboxUnread, applicationVersion, deviceQuestion, promotion, reward, cheer, simple, notice, comrades, memberBuildings, comradeVehicles, looks, designs, loadDesigns, findVehicle, vehiclesAt, shownMissions, can, canBuild, isMine, withoutForeignMeetings, mayAnswer, memberName,
    outdated, checkVersion, chatSound, toggleChatSound, requestSound, toggleRequestSound, voice, toggleVoice, phoneVoice, togglePhoneVoice, readyToTalk, pickUp, followCall, hearCaller, hearCrew, toggleAllianceRadio, world, has, buildingPrice, extensionPrice, removeVehicle, removeBuilding, levelPrice, buildSeconds, vehiclePrice, newsUnread,
    setRewards, setDiscord, loadWorld, reportOf, statusOf, markNewsRead, ticketChange, deckCommand, deckVersion, mapZoom, banners, hideBanner, popup, closePopup, answerPopup, runningEvents, notes, noteOf, writeNote, ignored, ignorePlayer, shownChat, darkMap, deepMap, hills, largeVehicles, layerMenu, patrols, traffic,
  }
})
