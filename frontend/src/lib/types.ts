/** Datentypen der API. Gegenstück: die Java-Records im Backend. */
import type { MissionContent } from '@/admin/types'

export type Org = 'fire' | 'ems' | 'police' | 'thw' | 'water' | 'mountain' | 'sea' | 'bundeswehr' | 'federal-police' | 'customs' | 'eod' | 'towing'
/** Ein noch nicht eingestufter Notruf gehört zu keiner Organisation. */
export type MissionOrg = Org | 'call'

export interface Profile {
  id: number
  name: string
  role: string
  credits: number
  /** Verdiente Credits aus Einsätzen und Transporten, bestimmen den Rang. */
  rankPoints: number
  /** Häufigkeit neuer Einsätze, 0 = Pause, 1 = normal. */
  gameSpeed: number
  tempo: Tempo
  settings: PlayerSettings
  /** Übt in der Übungsstadt. Danach verschwindet alles, und es geht mit dem Guthaben von vorher los. */
  practice: boolean
  /** Social-Media-Account: zahlt nie, gehört keinem Verbund an, zählt in keiner Statistik. */
  social: boolean
  /** Temporäre Sitzung mit einer Kopie der Wachen dieses Accounts. */
  session?: { name: string; until: string }
}

/** Account, mit dessen Wachen eine temporäre Sitzung beginnen kann. */
export interface SocialSource {
  id: number
  name: string
  buildings: number
  vehicles: number
}

/** Vorgegebener Bauplatz der Übungsstadt. */
export interface PracticeSite {
  name: string
  lat: number
  lon: number
}

export interface Tempo {
  /** Höchstens so viele eigene Einsätze zugleich, dann kommen keine neuen mehr, 0 = nur die Grenze der Wachen. */
  maxOpen: number
  /** Keine neuen Einsätze, sobald man das Spiel verlässt. */
  pauseAway: boolean
}

/** Fenster rund um die Karte. */
export type WindowKey = 'missions' | 'stations' | 'radio' | 'chat'
export type Zone = 'left' | 'right' | 'bottom'
/** Frei liegendes Fenster. Lage und Größe sind Anteile der ganzen Fläche, damit sie auf jeden Bildschirm passen. */
export interface Floating {
  key: WindowKey
  x: number
  y: number
  width: number
  height: number
  collapsed: boolean
}
export interface Slot {
  key: WindowKey
  /** Anteil am Platz seiner Spalte oder Reihe. */
  size: number
  /** Nur die Titelzeile ist zu sehen. */
  collapsed: boolean
}
export interface Layout extends Record<Zone, Slot[]> {
  /** Frei liegende Fenster, das letzte liegt oben. */
  floating: Floating[]
  hidden: WindowKey[]
  /** Seite des Hauptmenüs. */
  menu: 'left' | 'right'
  leftWidth: number
  rightWidth: number
  bottomHeight: number
}

export interface PlayerSettings {
  /** Größte Fahrstrecke freier Bodenfahrzeuge im Einsatzfenster, 250 = alle im erlaubten Umkreis. */
  maxDistanceKm: number
  /** Verbundsfunk: Meldungen der anderen Mitglieder mithören. */
  allianceRadio: boolean
  /** Bundesland, dessen Funkrufnamen neue Fahrzeuge bekommen, leer = nach Lage der Wache. */
  callsignScheme: string
  /** Welche Einsätze als Notruf hereinkommen, den der Spieler selbst abfragt: keine, ein Teil oder alle. */
  calls: 'NONE' | 'SOME' | 'ALL'
  /** Jeder Einsatz meldet sich mit Sprechwunsch zur Lage, nicht nur Transporte. */
  situationReports: boolean
  /** Leichtverletzte bringt die Besatzung selbst ins nächste passende Krankenhaus. */
  autoTransport: boolean
  /** Nach größeren Bränden bleibt ein Löschfahrzeug als Brandwache. */
  fireWatch: boolean
  /** Wer im Verbund das Recht dazu hat, darf meine Sprechwünsche beantworten. */
  leaderRadio?: boolean
  /** Steht namentlich in der Liste, wer gerade spielt. */
  showOnline?: boolean
  /** Die Einführung für neue Spieler läuft. */
  tutorial: boolean
  /** Die Fragen zur Spielweise stehen noch aus. */
  setup: boolean
  /** Symbole, Banner und Fahrzeugbilder der anderen Verbundsmitglieder zeigen. */
  foreignDesigns: boolean
  /** Die Lektionen nach dem ersten Einsatz werden angeboten. */
  learning: boolean
  /** Einfache Ansicht: Zuerst ist nur zu sehen, was man für die ersten Einsätze braucht. */
  simple: boolean
  /** Schlüssel der erledigten Lektionen, mit „skip“ davor die übersprungenen Ziele. */
  lessons: string[]
  /** Eigene Anordnung der Fenster, ohne Angabe gilt die Vorgabe. */
  layout?: Layout | null
}

/** Gelände, das ein Gebäude in der Nähe braucht. */
export type Terrain = 'WATER' | 'MOUNTAIN' | 'COAST'

export interface BuildingType {
  id: number
  key: string
  name: string
  org: Org
  cost: number
  baseSlots: number
  icon: string
  capacity: {
    beds: number
    cells: number
    departments: string[]
    personnel: number
    /** Grundpersonal, im Baupreis enthalten. */
    staff: { count: number; trainings: string[] }[]
    classrooms: number
    seats: number
    /** Wer es bauen darf. */
    owner: 'PLAYER' | 'ALLIANCE' | 'BOTH'
    /** So viele eigene Gebäude braucht ein Spieler vorher. */
    minBuildings: number
    /** Darf trotzdem das allererste Gebäude sein. */
    firstStation: boolean
    /** Baukosten als allererstes Gebäude, sonst der übliche Preis. */
    firstCost?: number
    /** Ausrüstung, die mit dem ersten Fahrzeug des allerersten Gebäudes mitgekauft wird. */
    startEquipment: string[]
    /** Schlüssel eines Gebäudetyps, von dem man vorher eines haben muss. */
    needs?: string
    terrain?: Terrain
    /** Der Spieler wählt zwischen ehrenamtlicher und hauptamtlicher Besetzung. */
    volunteerOption: boolean
    /** Hauptamtliche kosten hier kein Gehalt. */
    freeStaff: boolean
    /** Fachbereiche, von denen der Spieler beim Bau einen wählt. */
    startAreas: { key: string; name: string; text?: string; extension?: string; vehicles: string[] }[]
    /** Bauzeit eines neuen Gebäudes. */
    buildMinutes: number
    levels?: BuildingLevels
    /** Aufschlag in Prozent auf die Vergütung für Patienten der Fachabteilungen. */
    bonus: number
    /** So viele darf ein Spieler davon haben, 0 = beliebig viele. */
    maxPerPlayer: number
    /** Leitstelle, in der Disponenten arbeiten. */
    controlCenter: boolean
  }
  extensions: BuildingExtension[]
  /** Nicht mehr aktive Typen bleiben bestehen, sind aber nicht mehr zu bauen. */
  active: boolean
}

/** Ausbaustufen einer Wache, jede bringt einen Stellplatz. Stufe n kostet und dauert n-mal so viel wie die erste. */
export interface BuildingLevels {
  max: number
  cost: number
  minutes: number
  /** Zusätzliche Personalplätze je Stufe. */
  personnel: number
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
  personnel: number
  classrooms: number
  minutes: number
  /** Schlüssel der Erweiterungen, die vorher fertig sein müssen. */
  requires: string[]
  /** So viele Betten müssen vorher da sein. */
  minBeds: number
  /** Aufschlag in Prozent auf die Vergütung für Patienten ihrer Fachabteilungen. */
  bonus: number
  /** Nur in jedem so vielten fertigen Gebäude dieses Typs möglich, 0 = in jedem. */
  perBuildings: number
  /** Schlüssel der Fahrzeuge und Ausrüstung, die es hier erst mit dieser Erweiterung gibt. */
  unlocks: string[]
  /** Zusätzliche Plätze nur für bestimmte Fahrzeuge und Ausrüstung. */
  bays: Bay[]
  /** Lagerplätze für Rollcontainer. */
  storage: number
  /** Für die Einsätze dieses Gebäudetyps zählt das Gebäude mit. */
  countsAs?: string
  /** Auf die Einsätze dieser Erweiterung kann sich die Wache beschränken. */
  specialization?: string
  /** So viele Personen fangen an, sobald die Erweiterung fertig ist. */
  staff: number
  /** So viele Leute der Wache haben dann mindestens diese Ausbildung. */
  trained: { key: string; count: number }[]
  /** Eine Schule bietet damit auch die Lehrgänge dieses Gebäudetyps an. */
  teaches?: string
  /** Macht die Wache zur Leitstelle mit Disponenten. */
  controlCenter?: boolean
  /** Art der Wache, nur beim Bau wählbar. */
  atBuild?: boolean
  /** Landeplatz für Hubschrauber mit Patienten. */
  helipad?: boolean
  /** Erweiterungen mit demselben Namen stehen im Ausbau als ein Block mit Stufen. */
  series?: string
  /** Um so viele Meter reicht das Einsatzgebiet weiter. */
  extraRadius?: number
  /** So viele Einsätze mehr zugleich. */
  extraMissions?: number
  /** Ihre Stellplätze nehmen auch Anhänger und Abrollbehälter auf. */
  flexible?: boolean
  /** So viele Fahrzeuge lassen sich hier zugleich umrüsten. */
  refitPlaces?: number
  /** Pflege, von der eigene Feuerwehreinsätze in der Umgebung etwas haben. */
  care?: 'HOSES' | 'BREATHING'
  /** Beitrag zum Klinikbetrieb. */
  clinic?: ClinicPart
  /** Ausstattung für Disponenten. */
  control?: Partial<ControlGear>
}

/** Bereiche einer Klinik. Auf der Normalstation (WARD) ist immer Platz. */
export type Station = 'EMERGENCY' | 'SHOCK' | 'IMAGING' | 'THEATRE' | 'CATH' | 'INTENSIVE' | 'STROKE' | 'DELIVERY' | 'THERAPY' | 'ENDOSCOPY' | 'DIALYSIS' | 'INFUSION' | 'BURN' | 'ISOLATION' | 'REHAB' | 'WARD'

/** Beitrag eines Gebäudes oder einer Erweiterung zum Klinikbetrieb. */
export interface ClinicPart {
  stations?: Partial<Record<Station, number>>
  /** Krankenwagen für Verlegungen. */
  ambulances?: number
  /** Um so viel Prozent geht jede Behandlung schneller. */
  speed?: number
  /** Um so viel Prozent kommen mehr Patienten von selbst. */
  walkIns?: number
  /** Um so viel Prozent bringen sie und Patienten in der Reha mehr Credits. */
  income?: number
}

/** Kliniken eines Spielers oder Verbunds, die unter einem Namen zusammenarbeiten. */
export interface ClinicGroup {
  id: number
  name: string
  /** Fehlt bei eigenen Kliniken. */
  allianceId?: number
  clinics: number[]
}

/** Verlegung zwischen zwei Kliniken. `back`: Der Krankenwagen fährt leer zurück. */
export interface ClinicTrip {
  id: number
  from: number
  fromName: string
  to: number
  toName: string
  patient?: string
  route: Route
  departAt: string
  arriveAt: string
  back: boolean
}

export interface ClinicOverview {
  id: number
  name: string
  alliance: boolean
  /** 0 bis 100. */
  rating: number
  beds: number
  occupied: number
  patients: number
  waiting: number
  /** Bereiche, vor denen es sich staut. */
  shortages: Station[]
  /** Einnahmen bis zur nächsten Abrechnung. */
  pending: number
  settleAt?: string
  trips: ClinicTrip[]
  closure?: ClinicClosure
  /** Darf ich sie ab- und anmelden? */
  mayClose: boolean
  /** Darf ich sie in eine Klinikgruppe aufnehmen? */
  mayManage: boolean
  /** Name der Klinikgruppe. */
  group?: string
}

export interface ClinicStep {
  station: string
  /** Bereich, der einspringt, weil die Klinik den richtigen nicht hat. */
  room?: string
  text: string
  start: string
  end: string
}

export interface ClinicPatient {
  id: number
  name: string
  /** In Jahren, fehlt bei Gefangenen und älteren Einträgen. */
  age?: number
  diagnosis: string
  severity: Severity
  department?: string
  origin: 'RESCUE' | 'WALK_IN' | 'REHAB'
  transferred: boolean
  /** Passende Fachabteilung vorhanden. */
  suitable: boolean
  arrivedAt: string
  endsAt: string
  /** Sekunden. */
  waited: number
  credits: number
  steps: ClinicStep[]
}

export interface ClinicDetail {
  overview: ClinicOverview
  ambulances: number
  speed: number
  walkIns: number
  income: number
  /** `places` fehlt, wo immer Platz ist. */
  rooms: { station: Station; label: string; places?: number }[]
  incoming: { id: number; name: string; age?: number; severity?: Severity; department?: string; vehicle?: string; arriveAt?: string; room?: string }[]
  patients: ClinicPatient[]
  discharged: ClinicPatient[]
  days: { day: string; rescue: number; walkIns: number; transfersIn: number; transfersOut: number; discharged: number; operations: number; births: number; waited: number; credits: number; rehab: number }[]
  diagnoses: { name: string; count: number }[]
  /** Fachabteilungen, die gefehlt haben. */
  missing: { name: string; count: number }[]
}

export type RefitKind = 'TANK' | 'PUMP' | 'LOAD' | 'SPEED'

/** Eine mögliche Umrüstung. */
export interface RefitOption {
  kind: RefitKind
  label: string
  /** Ab Werk, beim Tempo Prozent. */
  base: number
  /** Schon so viel Prozent mehr. */
  now: number
  max: number
  /** Prozent des Fahrzeugpreises für die ersten 10 Prozent mehr. */
  rate: number
}

export interface RefitOverview {
  options: RefitOption[]
  /** Fahrzeugpreis, nach dem sich alles richtet. */
  price: number
  minutesPer10: number
  minMinutes: number
  maxMinutes: number
  running?: { targets: Partial<Record<RefitKind, number>>; startedAt: string; endsAt: string; workshop: string; driving: boolean; refund: number }
  places: number
  used: number
  /** Dann wird der nächste Arbeitsplatz frei. */
  freeAt?: string
  /** Warum gerade nichts geht. */
  reason?: string
}

export interface Bay {
  count: number
  types: string[]
}

/** Anhänger, Abrollbehälter oder Rollcontainer. Verladen ergänzt es die Funktionen seines Fahrzeugs. */
export interface EquipmentType {
  id: number
  key: string
  name: string
  shortName: string
  kind: 'TRAILER' | 'CONTAINER' | 'MODULE'
  cost: number
  /** Lagerplätze und Ladefläche, nur bei Rollcontainern. */
  size: number
  /** Schlüssel der Fahrzeuge, bei Rollcontainern auch der Abrollbehälter, die es mitnehmen. */
  carriers: string[]
  capabilities: Capabilities
  minCrew: number
  requiredTrainings: { key: string; count: number }[]
  allowedBuildings: string[]
  active: boolean
}

export interface Equipment {
  id: number
  typeId: number
  /** Fahrzeug, auf das es verladen ist. */
  vehicleId?: number
  /** Steht an einer Einsatzstelle, selbst oder auf einem abgesetzten Abrollbehälter. */
  dropped: boolean
}

export interface Capabilities {
  roles?: string[]
  /** Ausrüstung: Diese Funktionen bleiben, wenn der Besatzung nur die Ausbildung fehlt. */
  untrainedRoles?: string[]
  /** Liter. */
  water?: number
  /** Liter pro Minute. */
  pump?: number
  /** Liter Schaummittel. */
  foam?: number
  /** Kilogramm Löschpulver. */
  powder?: number
  /** Kilogramm Kohlendioxid. */
  co2?: number
  /** So viel Prozent mehr bringt das Löschwasser aller Fahrzeuge vor Ort. */
  waterBonus?: number
  /** Ladefläche für Rollcontainer. */
  load?: number
  /** Anhänger: Schlüssel des Fahrzeugs, das auf ihm steht. Wer es schon hat, kann es umbauen. */
  carries?: string
  /** So viele Patienten oder Gefangene versorgt das Fahrzeug gleichzeitig. */
  persons?: number
  /** Plätze neben der Drohne. Gesetzt heißt: Der Spieler rückt wahlweise ohne sie und mit voller Besatzung aus. */
  droneSeats?: number
  /** So viele Patienten passen auf den Behandlungsplatz, den es aufbauen kann. */
  treatmentPlaces?: number
  speedKmh?: number
  /** Eigenes Höchsttempo auf der Straße in km/h. */
  topSpeed?: number
  /** Umgerüstet: so viel Prozent schneller. */
  tuned?: number
  category?: string
  /** Platz in der Kaufübersicht, kleine Zahlen zuerst. */
  order?: number
  [key: string]: unknown
}

/** Lehrgang. `school` ist der Schlüssel des Gebäudetyps, `cost` gilt je Teilnehmer. */
export interface Training {
  id: number
  key: string
  name: string
  org: Org
  durationMinutes: number
  cost: number
  school: string
  /** Weitere Schulen mit diesem Lehrgang. */
  alsoAt: string[]
  description: string
  /** Ausbildungen, die man vorher haben muss. */
  requires: string[]
  active: boolean
}

export interface VehicleRole {
  key: string
  label: string
  labelPlural: string
}

export interface VehicleType {
  id: number
  key: string
  name: string
  shortName: string
  org: Org
  icon: string
  minCrew: number
  maxCrew: number
  speedFactor: number
  capabilities: Capabilities
  cost: number
  allowedBuildings: string[]
  requiredTrainings: { key: string; count: number }[]
  active: boolean
}

export interface Building {
  id: number
  /** Besitzer, 0 bei Verbundsgebäuden. */
  userId: number
  /** Gesetzt bei Verbundsgebäuden. */
  allianceId?: number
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
  personnel: number
  personnelCapacity: number
  classrooms: number
  /** Höchstzahl der Teilnehmer je Lehrgang. */
  seats: number
  courses: Course[]
  /** So viele Lehrsäle dieser Schule darf der Verbund belegen. */
  sharedRooms: number
  /** Gebühr je Teilnehmer aus dem Verbund. */
  courseFee: number
  /** Freiwillige Feuerwehr oder ehrenamtliches THW: kein Gehalt, dafür fahren die Leute erst zur Wache. */
  volunteer: boolean
  /** Bis dahin ist kein Wechsel der Besetzung möglich. */
  staffingLockedUntil?: string
  campaign?: Campaign
  /** Gerade ist Dienst, es sind also schon Leute auf der Wache. */
  duty: boolean
  /** Laufende Anfahrt der Ehrenamtlichen zur Wache. */
  muster?: Muster
  /** Laufende Bauarbeiten. Ein neues Gebäude hat bis zum Ende seines Baus keine Ausstattung. */
  constructions: Construction[]
  /** Aufschlag in Prozent auf die Vergütung von Patienten, je Fachabteilung. */
  bonuses: Record<string, number>
  equipment: Equipment[]
  /** Erweiterung, die die Wache auf bestimmte Einsätze beschränkt. */
  specialization?: string
  /** Leitstelle, die der Spieler dieser Wache gegeben hat. Ohne Angabe ist die nächste zuständig. */
  centerId?: number
  /** Nur bei einer Leitstelle. */
  control?: { kind: ControlKind; dispatchers: Dispatcher[]; gear: ControlGear; rules: ControlRules }
}

/** Integrierte Leitstelle oder Integrierte Regionalleitstelle. */
export type ControlKind = 'ILS' | 'IRLS'

/** Was Erweiterungen einer Leitstelle bringen, alles zusammengezählt. Prozent als ganze Zahl. */
export interface ControlGear {
  desks: number
  perDay: number
  speed: number
  credits: number
  training: number
  turnout: number
  courses: boolean
}

/** AWAY = nur ohne den Spieler, ANSWER = sonst nur Sprechwünsche, ALWAYS = sonst auch Einsätze, die liegen bleiben. */
export type ControlMode = 'AWAY' | 'ANSWER' | 'ALWAYS'
export interface ControlRules {
  mode: ControlMode
  waitMinutes: number
  /** Leer = alle. */
  orgs: Org[]
  reserve: number
  /** 0 = beliebig weit. */
  maxKm: number
  minCredits: number
  newMissions: boolean
  /** Leere Wachen mit einem Fahrzeug aus der Nachbarschaft besetzen. */
  cover: boolean
}

export type Shift = 'ALWAYS' | 'EARLY' | 'LATE' | 'NIGHT'

/** Zwei Wochen einer Leitstelle, nur Tage mit Einsätzen. */
export interface CenterReport {
  id: number
  days: { day: string; missions: number; credits: number }[]
  orgs: Partial<Record<Org, number>>
}

export interface Dispatcher {
  id: number
  name: string
  hiredAt: string
  /** Ende der Ausbildung. */
  trainedAt: string
  /** An diesem Tag hat er `handled` Einsätze übernommen. */
  day?: string
  handled: number
  /** Einsätze insgesamt, daraus folgt die Stufe. */
  experience: number
  /** Fachgebiet, auch während der Lehrgang noch läuft. */
  focus?: Org
  focusUntil?: string
  shift: Shift
  lead: boolean
}

/** Automatisch disponierter Einsatz. */
export interface DispatchEntry {
  missionId: number
  keyword: string
  address: string
  dispatcher: string
  at: string
  state: string
  credits: number
  centerId?: number
}

export interface Construction {
  id: number
  kind: 'BUILDING' | 'LEVEL' | 'EXTENSION'
  /** Schlüssel der Erweiterung. */
  key?: string
  /** Schlüssel des mitbestellten ersten Fahrzeugs. */
  vehicle?: string
  startedAt: string
  endsAt: string
}

/** Folgen eines Abrisses. Bis `freeUntil` ist er kostenlos, und alle Ausgaben kommen zurück. */
/** `nextAt`: Vorher geht es nicht noch einmal. */
export interface Relocation {
  fee: number
  freeUntil: string
  nextAt?: string
}

/** Was es für ein Fahrzeug oder Ausrüstung noch gibt. Für Geschenktes gibt es nichts. */
export interface Resale {
  price: number
  paid: number
}

export interface Demolition {
  refund: number
  fee: number
  freeUntil: string
}

export interface Muster {
  alarmedAt: string
  /** Dann rücken die Fahrzeuge aus. */
  readyAt: string
  responders: { route: Route; departAt: string; arriveAt: string }[]
}

/** Laufende Personalwerbung. */
export interface Campaign {
  id: number
  kind: 'PAID' | 'PUBLIC'
  strength: number
  days: number
  /** Nur bei Öffentlichkeitsarbeit: Begründung der Bewertung, ohne `ratedBy` die geplante Aktion. */
  reason?: string
  ratedBy?: 'AI' | 'RULES'
  joined: number
  startedAt: string
  endsAt: string
}

/** Bewertung einer beschriebenen Aktion. Ohne `started` war sie nicht sinnvoll genug. */
export interface CampaignOutcome {
  started: boolean
  strength: number
  /** Fehlt, solange Rückfragen offen sind. */
  reason?: string
  ratedBy: 'AI' | 'RULES'
  /** Rückfragen, bevor es eine Bewertung gibt, sonst leer. */
  questions: string[]
  building: Building
}

export interface Course {
  id: number
  training: string
  /** Wer den Lehrgang angemeldet hat. */
  userId?: number
  participants: number
  /** Bis dahin können Teilnehmer dazukommen oder wieder absagen. */
  startsAt: string
  endsAt: string
  /** Offen für den ganzen Verbund. */
  shared: boolean
  /** Preis je Teilnehmer aus dem Verbund, die Gebühr der Schule eingerechnet. */
  price: number
}

/** Offener Lehrgang im Verbund. `price` gilt je Teilnehmer für den, der fragt. */
export interface OpenCourse extends Pick<Course, 'id' | 'training' | 'participants' | 'startsAt' | 'endsAt' | 'price'> {
  userId: number
  organiser: string
  schoolId: number
  typeId: number
  extensions: string[]
  /** Heutige Gebühr der Schule, sie gilt für einen Folgelehrgang. */
  fee: number
  school: string
  place: string
  seats: number
}

/** Schule eines anderen Mitglieds im Verbund, mit freigegebenen Lehrsälen oder offenen Lehrgängen. */
export interface School extends Pick<Building, 'id' | 'userId' | 'typeId' | 'name' | 'place' | 'classrooms' | 'seats' | 'sharedRooms' | 'courseFee' | 'courses' | 'extensions'> {
  owner: string
}

/** Lehrgang im Plan einer globalen Schule. Minuten des Tages nach deutscher Zeit, `id` fehlt bei einem neuen. */
export interface GlobalPlan {
  id?: number
  training: string
  seats: number
  price: number
  firstMinute: number
  everyMinutes: number
  durationMinutes: number
}

/** Termin eines globalen Lehrgangs. */
export interface GlobalSession extends Pick<Course, 'id' | 'training' | 'startsAt' | 'endsAt' | 'participants' | 'price'> {
  seats: number
}

/** Schule des Teams. Sie steht allen offen, solange sie `active` ist. */
export interface GlobalSchool {
  id: number
  typeId: number
  name: string
  place: string
  lat: number
  lon: number
  active: boolean
  plans: GlobalPlan[]
  courses: GlobalSession[]
}

/** Führungsdienst einer Wache mit Ehrenamtlichen, je Führungsausbildung einer. */
export interface Watch {
  training: string
  /** Fehlt, wenn gerade alle unterwegs oder im Lehrgang sind. */
  name?: string
  until: string
  next?: string
  vehicles: string[]
}

/** Dienst einer Wache mit Ehrenamtlichen. */
export interface Duty {
  from: string
  to: string
}

/** Person einer Wache. Während eines Lehrgangs sind `course` und `courseEndsAt` gesetzt. */
export interface Member {
  id: number
  buildingId: number
  name: string
  vehicleId?: number
  trainings: string[]
  course?: string
  courseEndsAt?: string
  courseId?: number
  /** Fahrzeug, das die Person zur Schule bringt und wieder heim. */
  tripVehicleId?: number
  /** Folgelehrgang, den sie danach gleich an der Schule besucht. Fehlt bei der Heimfahrt. */
  followUp?: string
  /** Beides fehlt, wenn die Laufbahn abgeschaltet ist. */
  age?: number
  rank?: string
  missions: number
}

/** `role`: beliebiges Fahrzeug mit dieser Funktion, `type`: genau dieser Fahrzeugtyp. */
export interface AaoKind {
  kind: 'role' | 'type'
  key: string
}

export interface AaoItem extends AaoKind {
  count: number
  /** Gleichwertige Fahrzeuge. */
  or?: AaoKind[]
  /** Nur Fahrzeuge dieser Wache. */
  buildingId?: number
}

export interface AaoPreset {
  id: number
  name: string
  /** Taste 1 bis 9 im Einsatzfenster. */
  hotkey?: number
  color: string
  items: AaoItem[]
  /** Gruppe im Einsatzfenster, leer für keine. */
  folder: string
  /** Teile des Stichworts, zu denen die Vorlage passt. */
  words: string[]
  orgs: Org[]
  /** Zieht ab, was schon ausgewählt, unterwegs oder vor Ort ist. */
  fillUp: boolean
  /** Alarmiert sofort, wenn alle Fahrzeuge frei sind. */
  direct: boolean
  /** Wer sie übernehmen darf. Fehlt beim Anlegen, wenn sie niemand sieht. */
  share?: AaoShare
  /** Sie folgt der Vorlage dieses Spielers. */
  source?: { id: number; owner: string }
}

/** `friends`: Verbund und Freunde. */
export type AaoShare = 'none' | 'alliance' | 'friends'

/** Vorlage eines anderen Spielers. */
export interface SharedAao extends Omit<AaoPreset, 'hotkey' | 'direct' | 'share' | 'source'> {
  ownerId: number
  owner: string
  friend: boolean
  followed: boolean
}

export type RestockWork = 'WATER' | 'HOSES' | 'BREATHING' | 'DISINFECTION' | 'SERVICE' | 'REPAIR'

/** Beendeter Einsatz in der Liste der Einsatzberichte. */
export interface MissionRecord {
  id: number
  org: Org
  keyword: string
  address: string
  success: boolean
  createdAt: string
  firstArrivalAt?: string
  finishedAt: string
  credits: number
}

export interface RecordUnit {
  vehicleId: number
  callsign: string
  typeId: number
  /** Besitzer, wenn es ein anderer Spieler ist. */
  owner?: string
  alarmedAt: string
  departedAt?: string
  arrivedAt?: string
  releasedAt?: string
  transported: boolean
}

export interface MissionRecordDetail {
  mission: MissionRecord
  /** Zählt für die Hilfsfrist, Großlagen nicht. */
  measured: boolean
  limitMinutes: number
  startedAt?: string
  patients: number
  prisoners: number
  units: RecordUnit[]
  reports: { id: number; author?: string; text: string; createdAt: string }[]
}

export interface VehicleMission {
  missionId: number
  keyword: string
  address: string
  alarmedAt: string
  state: 'OPEN' | 'DONE' | 'EXPIRED'
}

/** Polyline aus [lon, lat] mit Millisekunden seit Abfahrt je Punkt. */
export interface Route {
  distance: number
  timeMs: number
  points: [number, number][]
  times: number[]
  /** Stützpunkte mit einer Kreuzung. Vor 0.13.0 gestartete Fahrten haben keine. */
  junctions?: number[]
  /** Anfahren und Bremsen stecken schon in den Zeiten. */
  smooth?: boolean
  /** So viele Meter liegt die vereinfachte Strecke höchstens neben der echten, siehe `exactRoutes`. */
  deviation?: number
  /** Fahrt mit Blaulicht und Horn. */
  emergency?: boolean
}

/** Dienst an einem Wochentag in deutscher Ortszeit, Uhrzeiten wie „06:00“. */
export interface DutyDay {
  /** Tag, an dem der Dienst beginnt, 1 = Montag bis 7 = Sonntag. */
  day: number
  from: string
  to: string
}

/** Dienstzeiten nach Wochentagen geordnet, fehlende Tage sind dienstfrei. */
export interface DutyHours {
  days: DutyDay[]
}

/** Nur dieses Fahrzeug, alle desselben Typs auf der Wache oder alle desselben Typs. */
export type DutyScope = 'VEHICLE' | 'STATION' | 'ALL'

export interface Vehicle {
  id: number
  userId: number
  buildingId: number
  typeId: number
  callsign: string
  /** Einsatzfähige Besatzung, ohne Teilnehmer von Lehrgängen. */
  crew: number
  /** Wie viele Personen der Besatzung welche Ausbildung haben. */
  trainings: Record<string, number>
  outOfService: boolean
  status: number
  missionId?: number
  /** Folgeeinsätze in der Reihenfolge der Anfahrt. */
  nextMissionIds: number[]
  route?: Route
  departAt?: string
  arriveAt?: string
  /** So lange fehlt einer ehrenamtlichen Wache nach einem Alarm die Besatzung. */
  unavailableUntil?: string
  /** Typen der verladenen Ausrüstung. */
  equipment: number[]
  /** Fehlt bei Fahrzeugen, die rund um die Uhr im Dienst sind. */
  duty?: DutyHours
  offDuty: boolean
  /** Holt ohne eigenen Notarzt bei Alarm einen im Krankenhaus ab. */
  doctorPickup: boolean
  /** Dann steigt er dort zu. */
  doctorDue?: string
  /** Ein geliehener Notarzt ist an Bord. */
  doctorAboard: boolean
  /** Presslufthorn statt E-Horn, beim THW wählbar. */
  airHorn?: boolean
  /** Mit Drohne an Bord, nur bei Typen mit `droneSeats` von Bedeutung. */
  drone?: boolean
  /** Sofortbereitschaft bei der Bundeswehr. */
  standby?: boolean
  /** Fährt nur, wenn der Spieler es selbst auswählt. */
  reserve?: boolean
  /** Voralarm: Ab `readyAt` ist die Besatzung abfahrbereit, um `until` endet er von selbst. */
  prealert?: { readyAt: string; until: string }
  /** Fest gekoppeltes Fahrzeug, wird beim Auswählen mit ausgewählt. */
  partnerId?: number
  /** Umrüstungen aus dem Feuerwehrtechnischen Zentrum, Stufe je Art. */
  refits?: Partial<Record<RefitKind, number>>
  /** So lange wird es gerade umgerüstet. */
  refitUntil?: string
  /** Was es nach einem Einsatz auf der Wache nachholt. Ohne `until` ist es noch nicht zurück. */
  restock?: { work: RestockWork[]; until?: string }
  /** Gefahrene Meter, insgesamt und seit der letzten Wartung. */
  odometer?: number
  sinceService?: number
  /** Reserve, die gerade für dieses Fahrzeug einspringt. */
  standsInFor?: number
  /** Ab dann steht sein Behandlungsplatz an der Einsatzstelle. */
  postAt?: string
  /** Bringt Leute zu einem Lehrgang, wartet dort oder fährt sie heim, die ganze Zeit im Status 6. */
  schoolTrip?: boolean
  /** Bringt Personal auf diese Wache und fährt danach heim. */
  movingTo?: number
  /** Dieser Lehrgang, fehlt auf dem Heimweg. */
  courseId?: number
  /** Gehört zu diesem Bereitstellungsraum und kehrt nach Einsätzen dorthin zurück. */
  stagingId?: number
  lat: number
  lon: number
  version: number
}

/** Eigener Abrollbehälter, der an einer Einsatzstelle steht. `id` ist die der Ausrüstung. */
export interface DroppedContainer {
  id: number
  userId: number
  typeId: number
  buildingId: number
  /** Fehlt, sobald der Einsatz beendet ist. */
  missionId?: number
  lat: number
  lon: number
  address: string
  /** Typen der Rollcontainer darauf. */
  modules: number[]
  /** Typen, die ohne das Fahrzeug weiter eingesetzt werden. */
  usable: number[]
  droppedAt: string
  /** Fahrzeug, das ihn gerade abholt. */
  fetchedBy?: number
}

/** Hier stehen Fahrzeuge einsatzbereit, egal wie weit es zu ihrer Wache ist. */
export interface StagingArea {
  id: number
  /** Fehlt beim globalen Raum für alle. */
  userId?: number
  name: string
  address: string
  lat: number
  lon: number
  opensAt: string
  /** Beginn der nächsten geplanten globalen Lage, für die er da ist. */
  startsAt?: string
  /** Geplante Lagen, für die schon zum Sammeln aufgerufen ist. */
  calls?: { id: number; startsAt: string }[]
  /** Laufende globale Lagen, für die er da ist. */
  missionIds: number[]
  /** Ein globaler, der auch ohne Lage stehen bleibt. */
  keep: boolean
  /** Diese leere eigene Wache besetzen die Fahrzeuge dort. */
  coversId?: number
}

/** Eine leere Wache und das Fahrzeug, das sich am besten dorthin verlegen lässt. */
export interface StationGap {
  buildingId: number
  station: string
  since: string
  vehicleId: number
  callsign: string
  type: string
  fromId: number
  from: string
  /** Ungefähre Fahrzeit. */
  seconds: number
}

/** Ein Fahrzeug in einem Bereitstellungsraum, auch das eines anderen Spielers. */
export interface StagingGuest {
  id: number
  userId: number
  owner: string
  typeId: number
  callsign: string
  status: number
  /** Globale Lage, zu der es von dort ausgerückt ist. */
  missionId?: number
  keyword?: string
  arriveAt?: string
}

export interface RequirementStatus {
  category: string
  type: 'vehicle' | 'personnel' | 'training' | 'capability'
  /** Fahrzeugfunktion, Organisation, Lehrgang oder Fähigkeit, je nach `type`. */
  key: string
  label: string
  required: number
  present: number
}

/** Auftrag mit festem Beginn. */
export interface MissionPlan {
  id: number
  keyword: string
  description: string
  org: MissionOrg
  address: string
  lat: number
  lon: number
  buildingId?: number | null
  startsAt: string
  /** 0 bei einem Krankentransport. */
  minutes: number
  credits: number
  needs: RequirementStatus[]
  accepted: boolean
  /** Fahrzeuge der ersten Schicht und der Ablösung. */
  shifts: number[][]
  /** Fehlt bei kurzen Aufträgen. */
  reliefAt?: string | null
}

/** Geplanter Wechsel in einem laufenden Einsatz. */
export interface MissionRelief {
  id: number
  missionId: number
  dueAt: string
  leaving: number[]
  arriving: number[]
  coming: boolean
}

export interface PlanOverview {
  plans: MissionPlan[]
  reliefs: MissionRelief[]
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
  /** In Jahren, fehlt bei Gefangenen und älteren Einträgen. */
  age?: number
  department?: string
  needsDoctor: boolean
  /** Festgenommen: Eine Streife fährt mit ins Krankenhaus. */
  detained: boolean
  needsTransport: boolean
  /** Funktion des Fahrzeugs, das die Person braucht, z. B. RTW. */
  role: string
  state: 'WAITING' | 'TREATING' | 'READY' | 'TRANSPORT' | 'HANDOVER' | 'ADMITTED' | 'DONE'
  treatmentMs: number
  remainingMs: number
  treatedUntil?: string
  vehicleId?: number
  buildingId?: number
  /** Krankheitsbild. Fehlt vor der Sichtung, bei Gefangenen und bei Krankentransporten. */
  condition?: string
  /** Sichtungskategorie: 1 rot, 2 gelb, 3 grün. */
  severity?: Severity
  assessed: boolean
  /** Gewählte Maßnahmen, durch Komma getrennt. */
  measures?: string
  course?: CareCourse
  /** Zu- oder Abschlag auf die Vergütung in Prozent. */
  score: number
  /** Vom Spieler vorgezogen. */
  urgent: boolean
  worsened: number
  worsensAt?: string
  /** Vorab angemeldetes Ziel. */
  targetId?: number
  /** Liegt auf dem Behandlungsplatz dieses Fahrzeugs. */
  postId?: number
  /** Der Notarzt steigt erst auf dem Weg in die Klinik zu. */
  rendezvous?: boolean
}

export type Severity = 1 | 2 | 3
/** Zügig transportieren oder erst vor Ort stabilisieren. */
export type CareCourse = 'GO' | 'STAY'

/** Patientenakte. */
export interface PatientFile {
  person: Person
  findings?: string
  vitals?: { pulse: number; pressure: [number, number]; oxygen: number; pain: number }
  choices: { key: string; name: string }[]
  /** Passende Maßnahmen, erst nach der Entscheidung. */
  right: string[]
  bestCourse?: CareCourse
  decidable: boolean
  destinations: TransportDestination[]
  /** Preis für den Telenotarzt, fehlt, wenn er nicht helfen kann. */
  teleDoctor?: number
  mayHurry: boolean
  /** Vorschlag, dem Notarzt entgegenzufahren, fehlt, wenn das keine Zeit spart. */
  rendezvous?: RendezvousOffer
}

export interface RendezvousOffer {
  carrier: string
  doctor: string
  /** Sekunden, bis der Notarzt an der Einsatzstelle wäre. */
  doctorIn: number
  clinicId: number
  clinic: string
  /** Treffpunkt. Fehlt, wenn der Notarzt noch während der Versorgung eintrifft. */
  place?: string
  spot?: { lat: number; lon: number }
  meetIn?: number
  savedSeconds: number
}

/** Belegtes Bett oder belegte Zelle. */
export interface Inmate {
  id: number
  kind: PersonKind
  name: string
  /** In Jahren, fehlt bei Gefangenen und älteren Einträgen. */
  age?: number
  department?: string
  condition?: string
  severity?: Severity
  score: number
  arrived: boolean
  leavesAt?: string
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
  /** Mit Aufschlag der Fachabteilung oder Abzug, wenn sie fehlt. */
  credits: number
  /** Für einen rot eingestuften Patienten zu weit weg. */
  far: boolean
  /** Eigenes Gebäude, Verbundsgebäude oder das des Spielers, dem der Einsatz gehört. */
  owner: 'OWN' | 'ALLIANCE' | 'MISSION'
  /** Bereich, in dem der Patient angemeldet wird, etwa der Schockraum. */
  room?: { label: string; free: boolean }
  /** Die Klinik hat sich bis dahin abgemeldet. */
  closure?: ClinicClosure
}

export interface ClinicClosure {
  until: string
  reason: string
}

export interface TransportOptions {
  person: Person
  /** Alle im Fahrzeug, bei Großraumfahrzeugen mehrere. */
  persons: Person[]
  /** Rufname des Notarztfahrzeugs, das mitfährt. */
  escort?: string
  destinations: TransportDestination[]
  posts: TransportPost[]
  /** Krankenhäuser, die für einen Hubschrauber ausscheiden, weil ihnen der Landeplatz fehlt. */
  noPad: number
}

/** Behandlungsplatz an der Einsatzstelle, genannt nach seinem Fahrzeug. */
export interface TransportPost {
  vehicleId: number
  callsign: string
  free: number
  places: number
  credits: number
  own: boolean
}

export type CallQuestion =
  | 'LOCATION' | 'WHAT' | 'COUNT' | 'INJURIES' | 'AGE' | 'CONSCIOUSNESS' | 'BREATHING' | 'HISTORY' | 'MEDICATION' | 'CALLER' | 'CALLBACK'

/** Felder des Einsatzprotokolls. */
export type ProtocolField = 'ADDRESS' | 'CALLBACK' | 'WHAT' | 'COUNT' | 'AGE' | 'CONDITION' | 'HISTORY' | 'MEDICATION' | 'NOTES'
export type Protocol = Partial<Record<ProtocolField, string>>

export interface EmergencyCall {
  /** RINGING: wird noch abgefragt. CLASSIFIED: eingestuft, aber vor Ort noch nicht bestätigt. */
  state: 'RINGING' | 'CLASSIFIED' | 'CONFIRMED'
  /** Vorher klingelt es nur, `opening` und `options` sind dann leer. */
  answered: boolean
  opening: string
  /** Bisheriges Gespräch. `said` sind eigene Worte, sonst war es eine der vorgegebenen Fragen. */
  answers: { topics: CallQuestion[]; said?: string | null; text: string }[]
  /** Stichworte zur Auswahl, nach der Einstufung leer. */
  options: { key: string; keyword: string; org: Org }[]
  /** Wer am Apparat ist. Fehlt, solange es klingelt. */
  speaker?: Speaker
}
/** Wer am Telefon spricht. */
export type Speaker = 'FEMALE' | 'MALE' | 'CHILD' | 'CREW'

export type WeatherKind = 'CLEAR' | 'CLOUDY' | 'RAIN' | 'STORM' | 'THUNDER' | 'SNOW' | 'ICE' | 'FOG' | 'HEAT'

export interface WeatherNow {
  kind: WeatherKind
  until: string
  /** Tempo am Boden und in der Luft, 1 = wie immer. */
  road: number
  air: number
}

/** Bahnsperrung, Suche oder ein Schritt der Bombenentschärfung. `remainingMs` gilt für Tempo 1. */
export interface MissionStage {
  kind: 'CLOSURE' | 'SEARCH' | 'CHASE' | 'SECURE' | 'EVACUATE' | 'DEFUSE'
  totalMs: number
  remainingMs: number
  speed: number
  /** Fehlt, solange der Abschnitt ruht oder schon vorbei ist. */
  endsAt?: string
}

export interface Mission {
  id: number
  version: number
  org: MissionOrg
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
  /** Tempo der laufenden Arbeit, `workRemainingMs` gilt für Tempo 1. */
  workSpeed: number
  createdAt: string
  vehiclesEnroute: number
  vehiclesOnSite: number
  personnelOnSite: Partial<Record<Org, number>>
  requirements: RequirementStatus[]
  withEnroute: RequirementStatus[]
  /** Je Anforderung (gleiche Reihenfolge) die Fahrzeugtypen, die etwas dazu beitragen. */
  helpfulTypes: number[][]
  /** Ebenso für verladene Ausrüstung. */
  helpfulEquipment: number[][]
  /** Patienten und Gefangene, auch bereits abtransportierte. */
  persons: Person[]
  /** Verlauf, neueste zuerst. */
  reports: MissionReport[]
  /** Besitzer, bei Großlagen wer sie gestartet hat. */
  ownerId: number
  ownerName: string
  /** Gesetzt, wenn der Einsatz für den Verbund freigegeben ist. */
  allianceId?: number
  /** Großlage, sie gehört dem ganzen Verbund oder allen Spielern. */
  major: boolean
  /** Großlage für alle Spieler, unabhängig vom Verbund. */
  global: boolean
  /** Spätestens dann endet eine globale Großlage. */
  expiresAt?: string
  /** Namen der Beteiligten einer globalen Großlage nach Nummer des Spielers. */
  helpers: Record<string, string>
  /** Vom Team erzeugt. */
  special?: 'ADMIN' | 'EVENT' | 'TEST' | 'ALLIANCE_EVENT' | 'CHECKPOINT' | 'EXERCISE'
  /** Notruf, solange die Lage nicht vor Ort bestätigt ist. */
  call?: EmergencyCall
  /** Einsatzprotokoll aus der Notrufabfrage, sonst leer. */
  protocol: Protocol
  /** Disponent, der ihn übernommen hat. Dann gibt es weniger Credits. */
  dispatcher?: string
  /** Abgesetzte Abrollbehälter aller Beteiligten. */
  containers: { id: number; userId: number; typeId: number }[]
  /** Ab dann ist die Amtshilfe der Bundeswehr genehmigt, fehlt ohne Antrag. */
  aidUntil?: string
  /** Abschnitte vor der eigentlichen Arbeit. */
  phases: MissionStage[]
  /** Absicherung: Sie dauert nach der Uhr, Booster kürzen sie nicht. */
  guard: boolean
  /** Weg des flüchtenden Wagens, solange er fährt. `lat` und `lon` zeigen dann, wo er zuletzt war. */
  flight?: { route: Route; departAt: string; arriveAt: string }
  /** Ob danach eine Brandwache bleibt, `DEFAULT` folgt den Einstellungen. Fehlt, wenn es hier keine gibt. */
  fireWatch?: 'DEFAULT' | 'ON' | 'OFF'
  /** Hilfe, die zusätzliche Credits bringt. */
  extras: { kind: 'TOW' | 'PSNV' | 'CARE' | 'BREATHING'; label: string; there: boolean; enroute: boolean; types: number[] }[]
  /** Zugeordnete Fahrzeuge aller Beteiligten. */
  vehicleIds: number[]
  /** Weiteralarmierte Fahrzeuge aller Beteiligten, sie kommen nach ihrem jetzigen Einsatz. */
  queued: { id: number; userId: number; typeId: number; callsign: string }[]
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
  userId: number
  callsign: string
  /** Hinter dem Sprechwunsch steckt eine Lagemeldung, kein Transport. */
  request?: 'SITUATION' | 'PROGRESS'
  /** Hier spricht das eigene Leitstellengebäude mit dem Fahrzeug. */
  control: boolean
}

/** Einzelruf einer Besatzung, die auf Verstärkung wartet. */
export interface CrewCall {
  id: number
  missionId: number
  vehicleId: number
  callsign: string
  keyword: string
  state: 'RINGING' | 'ACTIVE' | 'DONE' | 'MISSED'
  /** Leer, solange es klingelt. */
  opening: string
  talk: { said: string; reply: string }[]
  /** Vorschläge, nicht jeder stimmt. */
  options: string[]
  rating?: 'RIGHT' | 'VAGUE' | 'WRONG'
  bonus: number
  createdAt: string
}

export type Right = 'PROFILE' | 'NOTICE' | 'MEMBERS' | 'RANKS' | 'FINANCE' | 'SCHOOLS' | 'MAJOR' | 'EVENTS' | 'CHAT' | 'BOARD' | 'RADIO'

/** Rang im Verbund, jeder Verbund legt seine selbst fest. */
export interface Rank {
  id: number
  name: string
  color: string
  /** 0 ist die Leitung, größere Zahlen stehen darunter. */
  position: number
  kind: 'LEADER' | 'CUSTOM' | 'MEMBER'
  rights: Right[]
}

/** Ohne `id` ein neuer Rang. */
export type RankDraft = Pick<Rank, 'name' | 'color' | 'rights'> & { id?: number }

export interface AllianceLook {
  color: string
  motto: string
  /** Nummern der Bilder. */
  logo?: string
  banner?: string
}

export interface AllianceMember {
  id: number
  name: string
  /** Rang im Verbund. */
  rank: Rank
  joinedAt: string
  lastSeen: string
  /** Punkte für den Rang als Spieler. */
  rankPoints: number
  /** Rang im Team, fehlt bei Spielern. */
  staff?: string
}

/** Bewerbung oder Einladung aus Sicht des Verbunds. */
export interface AllianceRequest {
  userId: number
  name: string
  kind: 'APPLICATION' | 'INVITATION'
  message: string
  createdAt: string
}

/** Bewerbung oder Einladung aus Sicht des Spielers. */
export interface OwnRequest {
  allianceId: number
  name: string
  tag: string
  kind: 'APPLICATION' | 'INVITATION'
  createdAt: string
}

/** Der eigene Verbund. `rank` und `rights` gehören zum angemeldeten Spieler. */
export interface Alliance extends AllianceLook {
  id: number
  version: number
  name: string
  tag: string
  description: string
  rules: string
  notice: string
  treasury: number
  taxPercent: number
  createdAt: string
  rank: Rank
  rights: Right[]
  /** Von oben nach unten. */
  ranks: Rank[]
  /** Geht neuen Mitgliedern ins Postfach. */
  welcome: string
  applications: boolean
  members: AllianceMember[]
  /** Leer ohne das Recht MEMBERS. */
  requests: AllianceRequest[]
  /** Frühester Zeitpunkt für die nächste Großlage, fehlt ohne Wartezeit. */
  majorAvailableAt?: string
  /** Laufendes Verbandsevent. */
  event?: AllianceEvent
}

/** Verbandsevent, `radius` in Metern. */
export interface AllianceEvent {
  id: number
  name: string
  lat: number
  lon: number
  radius: number
  cost: number
  startedAt: string
  endsAt: string
  endedAt?: string
  starter?: string
  byTeam: boolean
}
export interface AllianceEventEntry {
  event: AllianceEvent
  counts: { missions: number; open: number; done: number; credits: number }
}
export interface AllianceEvents {
  running?: AllianceEventEntry
  /** Neueste zuerst. */
  past: AllianceEventEntry[]
  availableAt?: string
}

export type AllianceProfile = Pick<Alliance, 'name' | 'tag' | 'description' | 'rules' | 'color' | 'motto' | 'welcome' | 'applications'>
export type AllianceImageKind = 'LOGO' | 'BANNER'

/** Eintrag in der Verbundssuche. */
export interface AllianceSummary extends AllianceLook {
  id: number
  name: string
  tag: string
  description: string
  members: number
  taxPercent: number
  leader?: string
  /** Nimmt Bewerbungen an. */
  applications: boolean
}

/** Zahlen und Neuigkeiten für die Startseite des eigenen Verbunds. */
export interface AllianceOverviewData {
  /** Platz unter allen Verbünden nach den Rangpunkten ihrer Mitglieder. */
  place: number
  alliances: number
  points: number
  /** Beendete gemeinsame Einsätze ohne Großlagen. */
  missions: number
  majors: number
  stations: number
  vehicles: number
  /** Nummern der Mitglieder, die gerade spielen. */
  online: number[]
  /** Die letzten 14 Tage, zuletzt heute. */
  days: { day: string; missions: number; income: number }[]
  /** Letzte 30 Tage, höchstens fünf. */
  contributors: { userId: number; name: string; paid: number; missions: number }[]
  news: AllianceNews[]
}

export interface AllianceNews {
  kind: 'JOINED' | 'MAJOR' | 'BOOKING'
  at: string
  name?: string
  text?: string
  amount?: number
}

export interface TreasuryEntry {
  id: number
  member?: string
  amount: number
  reason: string
  createdAt: string
  /** Nur bei einer Abgabe: der Tag, für den die Zeile zählt. */
  taxDay?: string | null
}

export interface ChatMessage {
  id: number
  allianceId: number
  userId: number
  author: string
  /** Gesetzt beim Flüstern. */
  recipientId?: number
  recipient?: string
  missionId?: number
  text: string
  createdAt: string
  deleted: boolean
  /** Auf Discord geschrieben. */
  fromDiscord?: boolean
}

export interface MajorTemplate {
  key: string
  keyword: string
  description: string
  org: Org
  credits: number
  durationSeconds: number
  requirements: RequirementStatus[]
  /** Gebiet, in dem die Lage immer liegt. Ohne Angabe wählt der Spieler die Stelle. */
  site?: { name: string; lat: number; lon: number; km: number }
}

/** Gebäude eines anderen Mitglieds, nur für die Karte. */
export interface MemberBuilding {
  id: number
  userId: number
  typeId: number
  name: string
  lat: number
  lon: number
}

export interface Snapshot {
  serverTime: string
  me: Profile
  buildingTypes: BuildingType[]
  vehicleTypes: VehicleType[]
  equipmentTypes: EquipmentType[]
  vehicleRoles: VehicleRole[]
  trainings: Training[]
  aao: AaoPreset[]
  buildings: Building[]
  vehicles: Vehicle[]
  missions: Mission[]
  radio: RadioMessage[]
  world: World
  alliance?: Alliance
  allianceRequests: OwnRequest[]
  /** Fahrzeuge anderer Mitglieder, die unterwegs sind oder in Einsätzen des Verbunds. */
  allianceVehicles: Vehicle[]
  /** Fertige Gebäude der anderen Mitglieder. Leer, wenn das Team die gemeinsame Karte abgeschaltet hat. */
  allianceBuildings: MemberBuilding[]
  allianceRadio: RadioMessage[]
  /** Älteste zuerst. */
  chat: ChatMessage[]
  /** Ungelesene Nachrichten im Postfach. */
  inboxUnread: number
  crewCall?: CrewCall
  /** Eigene und offene globale. */
  stagingAreas: StagingArea[]
  containers: DroppedContainer[]
  notes: Note[]
  /** Spieler, deren Chat ausgeblendet ist. */
  ignored: IgnoredPlayer[]
  patrols: Patrols
  traffic: Obstacle[]
}

/** Stau oder Sperrung. Im Umkreis `radius` in Metern steht der Verkehr. */
export interface Obstacle {
  id: number
  kind: 'JAM' | 'CLOSURE'
  lat: number
  lon: number
  radius: number
  street: string
  /** Auf der Autobahn, der Stau reicht dann `radius` nach beiden Seiten. */
  motorway: boolean
  endsAt: string
}

export interface PatrolRoute {
  id: number
  name: string
  points: { lat: number; lon: number }[]
}
export interface Patrols {
  routes: PatrolRoute[]
  running: { vehicleId: number; routeId?: number; name: string }[]
}

/** Vorgemerkter Bauplatz, nur für seinen Spieler sichtbar. */
/** Eine Zeile der eingefügten Liste. `sure`: eindeutig erkannt, nicht nur über ein Kürzel wie „LF“. */
export interface ReadLine {
  text: string
  key?: string
  count: number
  sure: boolean
  /** Dienstzeiten aus der Liste, leer heißt rund um die Uhr. */
  duty?: DutyHours
  reserve?: boolean
  note?: string
  /** Funkrufnamen aus der Zeile, höchstens einer je Fahrzeug. */
  callsigns?: string[]
}
/** Was der Server aus der Beschreibung einer echten Wache gelesen hat. `staffing`: VOLUNTEER, PROFESSIONAL oder der Schlüssel einer Art der Wache. */
export interface StationReading {
  name: string
  type: string
  staffing: string
  /** Nur, wenn die eingefügte Seite eine Adresse enthält. */
  address?: string
  lines: ReadLine[]
}
export interface StationWish {
  type: string
  volunteer: boolean
  kind?: string
  items: { key: string; count: number; marks?: VehicleMark[] }[]
  extensions: string[]
  lat?: number
  lon?: number
}
/** Einstellung eines Fahrzeugs nach dem Kauf. Ohne `days` ist es rund um die Uhr im Dienst. */
export interface VehicleMark {
  days?: DutyDay[]
  reserve: boolean
  /** Ohne vergibt das Spiel einen Funkrufnamen. */
  callsign?: string
}
/** Ausgerechneter Bauplan. `first` ist sofort fällig, `works` und `goods` nach und nach. `minutes` ohne Booster. */
export interface StationDraft {
  level: number
  extensions: string[]
  items: { key: string; count: number }[]
  dropped: { key: string; count: number; reason: string }[]
  first: number
  works: number
  goods: number
  minutes: number
  trainings: { key: string; count: number }[]
  /** Was vorher noch zu tun ist. */
  notice?: string
  /** Funkrufnamen des THW, die es im Spiel schon gibt. Ihre Fahrzeuge bekommen einen anderen. */
  taken?: string[]
}
/** Laufender Bauplan einer Wache. */
export interface Blueprint {
  id: number
  buildingId: number
  paused: boolean
  /** So viele Credits rührt er nicht an. */
  keep: number
  level: number
  extensions: string[]
  items: { key: string; count: number; left: number }[]
  /** Warum es gerade nicht weitergeht. */
  note?: string
  /** Was der Rest noch kostet. */
  cost: number
  createdAt: string
}
export interface PlannedSite {
  id: number
  typeId: number
  name: string
  lat: number
  lon: number
  /** Fahrzeugliste einer echten Wache, die hier entstehen soll. */
  wish?: { keep: number; plan: StationWish }
}
export interface Offer {
  id: number
  vehicleId: number
  typeId: number
  callsign: string
  airHorn: boolean
  sellerId: number
  seller: string
  /** Nur dieses Mitglied darf zugreifen. */
  buyerId?: number
  buyer?: string
  kind: 'SALE' | 'LOAN'
  price: number
  days: number
  endsAt: string
}
export interface VehicleLoan {
  vehicleId: number
  typeId: number
  callsign: string
  ownerId: number
  owner: string
  homeId: number
  borrowerId: number
  borrower: string
  endsAt: string
  /** Der Verleih ist beendet, das Fahrzeug kommt zurück, sobald es steht. */
  recalled: boolean
}
export interface Market {
  offers: Offer[]
  loans: VehicleLoan[]
}
export interface PriceRange {
  min: number
  max: number
  reason?: string
}
export interface Credit {
  id: number
  amount: number
  interest: number
  days: number
  rate: number
  remaining: number
  arrears: number
  fees: number
  takenAt: string
  nextAt: string
  /** So viel kostet es, sofort alles zurückzuzahlen. */
  payoff: number
}
export interface Bank {
  credit?: Credit
  max: number
  reason?: string
  terms: { days: number; percent: number }[]
  lateFee: number
  paidBack: number
}

export type NoteKind = 'BUILDING' | 'VEHICLE' | 'MISSION'
export interface Note {
  kind: NoteKind
  refId: number
  text: string
}
export interface IgnoredPlayer {
  id: number
  name: string
}

export type PossibleFilter = 'READY' | 'NEAR' | 'ALL'
export interface PossibleMission {
  key: string
  keyword: string
  org: Org
  description: string
  credits: number
  durationSeconds: number
  patients: number
  prisoners: number
  needs: string[]
  /** Leer, wenn der Einsatz schon entstehen kann. */
  missing: string[]
  weather: WeatherKind[]
  /** Gibt es nur an diesem Feiertag, der gerade läuft. */
  holiday?: string
}
export interface PossiblePage {
  entries: PossibleMission[]
  total: number
  ready: number
  near: number
  all: number
}

/** Von einem Spieler gebauter Einsatz. */
export interface OwnMission {
  id: number
  data: MissionContent
  /** Was noch fehlt, vorher geht er weder in die Galerie noch in den Probelauf. */
  problem?: string
  published: boolean
  users: number
  submission?: 'PENDING' | 'REJECTED'
  reason?: string
  /** Darf ins Spiel für alle. */
  consent: boolean
  /** Das Team hat darum gebeten. */
  asked: boolean
  inGame: boolean
  updatedAt: string
  /** Vergütung der freigegebenen Fassung. Das Team kann sie geändert haben. */
  credits?: number
}
/** Fassung für andere: freigegeben oder eingereicht. */
export interface OwnMissionEntry {
  id: number
  data: MissionContent
  authorId: number
  author: string
  users: number
  adopted: boolean
  update: boolean
  consent: boolean
  /** Schlüssel der Vorlage, wenn der Einsatz im Spiel für alle steht. */
  key?: string
  updatedAt: string
  /** Vergütung der freigegebenen Fassung, die dieser Einsatz ersetzt. */
  credits?: number
  /** Was dem Betrachter dafür noch fehlt. */
  missing: string[]
}
export interface OwnMissionOverview {
  missions: OwnMission[]
  adopted: OwnMissionEntry[]
  maxOwn: number
  maxAdopted: number
  maxSeconds: number
  trialsLeft: number
  blocked: boolean
}
interface NamedKey {
  key: string
  name: string
}
/** Vom Spiel berechnete Vergütung eines eigenen Einsatzes. `reinforcements` steht in der Reihenfolge der Nachforderungen. */
export interface OwnMissionPay {
  credits: number
  parts: { label: string; credits: number }[]
  reinforcements: number[]
}

export interface OwnMissionChoices {
  buildings: (NamedKey & { org: Org; extensions: NamedKey[] })[]
  roles: NamedKey[]
  trainings: NamedKey[]
  departments: string[]
  capabilities: NamedKey[]
  templates: { key: string; keyword: string; org: Org }[]
}

export interface InboxMessage {
  id: number
  title: string
  text: string
  createdAt: string
  read: boolean
}

export type LightShape = 'ROUND' | 'BAR' | 'FLASH'

/** Leuchte auf einem Bild. Ort und Durchmesser im Verhältnis zum Bild, `pattern`: 16 Takte aus 0 und 1. */
export interface Light {
  x: number
  y: number
  size: number
  shape: LightShape
  color: string
  pattern: string
  /** Wann sie an ist: immer, beim Bremsen oder nachts. Fehlt es, nur mit Blaulicht. */
  when?: 'ALWAYS' | 'BRAKE' | 'NIGHT'
}

/** Nachbearbeitung eines Bildes. Alles ein Verhältnis zum Original, `turn` und `hue` in Grad. */
export interface Tune {
  stretch: number
  turn: number
  bright: number
  contrast: number
  saturation: number
  hue: number
}

export interface Picture {
  image: string
  /** Höhe im Verhältnis zur Breite, setzt der Server. */
  ratio: number
  /** Das Fahrzeug schaut auf dem Bild nach rechts. */
  right: boolean
  /** Größe auf der Karte, 1 = wie die mitgelieferten Fahrzeuge. */
  size: number
  /** Dauer eines Durchgangs durch das Blitzmuster in Millisekunden. */
  cycle: number
  lights: Light[]
  /** Bewegung im Flug, nur bei Hubschraubern. */
  motion?: Motion
  /** Fehlt, wenn das Bild so bleibt, wie es hochgeladen wurde. */
  tune?: Tune
}

export interface Motion {
  rotors: Rotor[]
  /** Weitere Bilder, die sich im Flug mit dem ersten abwechseln, und wie lange jedes steht. */
  frames: string[]
  frameMs: number
}

/** Lage und Durchmesser im Verhältnis zum Bild. Ohne `image` ein gezeichneter Rotor. */
export interface Rotor {
  image?: string
  x: number
  y: number
  size: number
  blades: number
  color: string
  turnMs: number
  /** Genau von der Seite gesehen: Die Blätter werden kürzer und länger. */
  flat: boolean
}

/** `side`: von der Seite, `top`: von oben mit der Front nach oben, dreht sich auf der Karte mit. */
export interface VehicleLook {
  side?: Picture
  top?: Picture
}

/** Anhänger oder Abrollbehälter. Die Abstände gelten in Bildpunkten der Karte bei einfacher Größe. */
export interface EquipmentLook extends VehicleLook {
  /** Von oben: so viel weiter hinten. */
  shift: number
  /** Von der Seite: so viel weiter hinten und so viel höher. */
  sideShift: number
  lift: number
  /** Von oben: so viel weiter rechts. */
  aside: number
}

/** Inhalt eines Grafikpacks, jeweils je Schlüssel des Fahrzeug-, Ausrüstungs- oder Gebäudetyps. */
export interface PackContent {
  vehicles: Record<string, VehicleLook>
  equipment: Record<string, EquipmentLook>
  icons: Record<string, string>
  banners: Record<string, string>
}

export type ImageKind = 'VEHICLE' | 'ICON' | 'BANNER'

export interface GraphicImage {
  id: string
  kind: ImageKind
  name: string
  width: number
  height: number
  bytes: number
  used: boolean
  /** Stand der Freigabe für alle Spieler. */
  share?: 'PENDING' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN' | null
  /** Selbst hochgeladen, lässt sich freigeben. */
  original: boolean
}

/** Treffer der Bildersuche. */
export interface FoundImage {
  id: string
  kind: ImageKind
  name: string
  width: number
  height: number
  authorId: number
  author: string
}

export interface OwnPack {
  id: number
  name: string
  description: string
  content: PackContent
  updatedAt: string
  submission?: 'PENDING' | 'REJECTED' | null
  /** Begründung einer Ablehnung. */
  reason?: string | null
  published: boolean
  /** So viele Spieler haben es übernommen. */
  users: number
  /** Dürfen es mit bearbeiten und verwenden. */
  members: PackMember[]
}

export interface PackMember {
  id: number
  name: string
}

/** Pack eines anderen Spielers, an dem man mitarbeitet. */
export interface SharedPack {
  id: number
  name: string
  description: string
  content: PackContent
  updatedAt: string
  authorId: number
  author: string
  published: boolean
  members: PackMember[]
  /** Alle Bilder, die sich in diesem Pack verwenden lassen. */
  images: GraphicImage[]
}

/** Gestaltung einer Wache, leere Felder heißen „wie im Konto“. */
export interface StationDesign {
  buildingId: number
  packId?: number | null
  icon?: string | null
  banner?: string | null
}

/** Ton in einem Soundpack, `volume` in Prozent. */
export interface PackSound { file: string; volume: number }
export interface SoundContent { sounds: Record<string, PackSound>; horns: Record<string, PackSound> }
export interface SoundFile { id: string; name: string; seconds: number; bytes: number; used: boolean; createdAt: string }

export interface OwnSoundPack {
  id: number
  name: string
  description: string
  content: SoundContent
  updatedAt: string
  submission?: 'PENDING' | 'REJECTED' | null
  reason?: string | null
  published: boolean
  users: number
  members: PackMember[]
}

/** Gehört einem anderen, man arbeitet mit. */
export interface SharedSoundPack {
  id: number
  name: string
  description: string
  content: SoundContent
  updatedAt: string
  authorId: number
  author: string
  members: PackMember[]
  files: SoundFile[]
}

export interface SoundsOverview {
  packs: OwnSoundPack[]
  shared: SharedSoundPack[]
  adopted: { id: number; name: string; author: string; content: SoundContent }[]
  files: SoundFile[]
  packId?: number | null
  blocked: boolean
}

export interface SoundGalleryEntry {
  id: number
  name: string
  description: string
  authorId: number
  author: string
  content: SoundContent
  users: number
  adopted: boolean
  /** Ersetzt eine schon freigegebene Fassung. */
  update: boolean
  updatedAt: string
  files: SoundFile[]
}

export interface GraphicsOverview {
  packs: OwnPack[]
  shared: SharedPack[]
  adopted: { id: number; name: string; author: string; content: PackContent }[]
  images: GraphicImage[]
  /** Pack für das ganze Konto. */
  packId?: number | null
  stations: StationDesign[]
  /** Das Team hat das Gestalten gesperrt. */
  blocked: boolean
}

export interface GalleryEntry {
  id: number
  name: string
  description: string
  authorId: number
  author: string
  content: PackContent
  users: number
  adopted: boolean
  /** Ersetzt eine schon freigegebene Fassung. */
  update: boolean
  updatedAt: string
}

/** Eigene Gestaltung und die der Verbundsmitglieder. */
export interface Designs {
  players: { userId: number; packId?: number | null; stations: StationDesign[] }[]
  packs: { id: number; content: PackContent }[]
}

export interface Limits {
  /** Eigene Videos je Spieler, Größe eines Videos und gespeicherte YouTube-Videos. */
  videoFiles: number
  videoMegabytes: number
  videoLinks: number
  /** Bilder je Nachricht in einem Ticket. */
  ticketImages: number
  /** Klinikgruppen: höchste Zahl weiterer Häuser, die zählen, und je Haus Prozent mehr Patienten und Tempo. */
  clinicGroupMax: number
  clinicGroupWalkIns: number
  clinicGroupSpeed: number
  /** Längste Dauer einer Kontrollstelle. */
  checkpointMinutes: number
  /** Credits je Fahrzeug und Minute. */
  checkpointCredits: number
  exercisesPerDay: number
  /** Zuschlag in Prozent, wenn ein geplanter Auftrag vollständig besetzt beginnt. */
  planBonus: number
  /** Dasselbe für eine Ablösung ohne Lücke. */
  reliefBonus: number
  /** So weit muss der Notarzt für ein Rendezvous mindestens noch weg sein, 0 = ausgeschaltet. */
  rendezvousSeconds: number
  graphicPacks: number
  soundPacks: number
  soundFiles: number
  soundMegabytes: number
  soundSeconds: number
  graphicImages: number
  graphicMegabytes: number
  graphicLights: number
  graphicRotors: number
  graphicFrames: number
  /** Gleichzeitige Einsätze je Wache und die Zahl der Fahrzeuge, die einen mehr erlaubt (0 = nie). */
  missionsPerStation: number
  vehiclesPerExtra: number
  /** Gehalt je Hauptamtlichem, alle `salaryHours` Stunden. */
  salary: number
  salaryHours: number
  /** Bearbeitungsgebühr je Person beim Verlegen auf eine andere Wache. */
  staffMoveFee: number
  /** Preis der Werbung je Laufzeitschritt und Stärke. */
  campaignCost: number
  /** Geplante Aktion einer ehrenamtlichen Wache, je Laufzeitschritt und Stärke. */
  campaignPlanCost: number
  /** Stunden je Laufzeitschritt der Personalwerbung. */
  campaignHours: number
  /** Preis für einen Notarzt vom Krankenhaus. */
  doctorCost: number
  /** Bodenfahrzeuge lassen sich höchstens so weit alarmieren (Luftlinie), Luftfahrzeuge unbegrenzt. */
  maxRoadKm: number
  /** Dasselbe für globale Großlagen, 0 = unbegrenzt. */
  globalMaxRoadKm: number
  /** So lange zieht ein Wechsellader vor der Abfahrt seinen Abrollbehälter auf. */
  containerSeconds: number
  /** So lange wartet eine voralarmierte Besatzung höchstens, 0 = abgeschaltet. */
  prealertMinutes: number
  /** Neue Leute je Laufzeitschritt und Stärke im Mittel. */
  campaignMembers: number
  /** Ausrückzeit ehrenamtlicher Wachen in Sekunden. */
  turnoutMin: number
  turnoutMax: number
  /** Dasselbe, während die Leute im Dienst schon auf der Wache sind. */
  dutyMin: number
  dutyMax: number
  /** Dasselbe für hauptamtliche Kräfte. `other` gilt für alle übrigen Organisationen. */
  fireTurnoutMin: number
  fireTurnoutMax: number
  emsTurnoutMin: number
  emsTurnoutMax: number
  policeTurnoutMin: number
  policeTurnoutMax: number
  otherTurnoutMin: number
  otherTurnoutMax: number
  /** So viele Atemschutzgeräteträger braucht ein Fahrzeug der Freiwilligen zum Ausrücken. */
  minBreathing: number
  /** Minuten im Status 6, wenn sich keine Besatzung fand. */
  pauseMinutes: number
  /** Umkreis einer Wache in Metern, in dem ihre Einsätze liegen. */
  missionRadius: number
  /** Dasselbe für Wachen, deren Einsätze am Wasser, an der Küste oder in den Bergen liegen. */
  terrainRadius: number
  /** Stunden zwischen zwei Wechseln der Besetzung. */
  switchHours: number
  /** 0 = Bauten sind sofort fertig. */
  buildTimeFactor: number
  buildMaxHours: number
  /** Credits je angefangener Minute Restzeit. */
  skipPerMinute: number
  /** So viel schneller geht Abpumpen höchstens. */
  followUps: number
  pumpMaxFactor: number
  /** Ab so vielen Patienten lohnt sich ein Behandlungsplatz, bei Großlagen immer. */
  treatmentMinPatients: number
  /** So lange nach dem Bau erstattet ein Abriss alles. */
  refundHours: number
  /** Danach kostet er diesen Anteil des Baupreises je Ausbau. */
  demolitionPercent: number
  courseFactor: number
  /** 0 = Lehrsäle eigener Schulen lassen sich nicht für den Verbund freigeben. */
  courseSharing: number
  courseMaxFee: number
  /** So weit weg darf ein freigegebener Einsatz anderer liegen, 0 = egal. */
  allianceMissionKm: number
  /** Dasselbe für THW-Einsätze bei allen mit einem THW-Gebäude, 0 = ohne Grenze. */
  thwMissionKm: number
  /** So viele Minuten warten Schulen höchstens auf weitere Teilnehmer. */
  courseMaxWait: number
  /** Zuschlag, wenn ein Zugführer größere Einsätze vom Einsatzleitwagen aus führt, ab `leaderVehicles` Fahrzeugen vor Ort. */
  leaderBonus: number
  /** Zuschlag je willkommener Zusatzhilfe. */
  extraBonus: number
  breathingSpeed: number
  /** So viele Fahrzeuge einer Kaserne können in Sofortbereitschaft sein, mindestens die Hälfte. */
  /** Nach so vielen Kilometern geht ein Fahrzeug in die Werkstatt. */
  serviceKm: number
  standbyVehicles: number
  leaderVehicles: number
  foundingCost: number
  maxMembers: number
  /** So viele Mitglieder braucht ein Verbund für eine Großlage. */
  majorMinMembers: number
  /** Verbandsevents: Minuten, Sekunden, Anzahl, km, Mitglieder, Credits, Prozent, Minuten. */
  eventMaxMinutes: number
  eventInterval: number
  eventMaxOpen: number
  eventMaxKm: number
  eventMinMembers: number
  eventCostPerMinute: number
  eventBonus: number
  eventLeftover: number
  /** So viele Großlagen dürfen gleichzeitig laufen. */
  maxMajors: number
  /** Fester Anteil des Besitzers an einem freigegebenen Einsatz, 0 bis 1. */
  ownerShare: number
  /** Preisfaktoren, laufende Rabatte eingerechnet. */
  buildingFactor: number
  vehicleFactor: number
  /** So viele erste Wachen sind kostenlos. */
  freeStations: number
  /** Höchste wählbare Häufigkeit neuer Einsätze. */
  maxSpeed: number
  /** Mittlerer Abstand neuer Einsätze bei normaler Häufigkeit, ohne Nacht und Events. */
  missionSeconds: number
  /** Hilfsfrist. */
  responseMinutes: number
  /** Zuschlag für einen richtig eingestuften Notruf, 0,1 = 10 %. */
  callBonus: number
  /** Aufpreis für ein Presslufthorn beim THW. */
  airHornCost: number
  /** Eigene Bereitstellungsräume je Spieler. */
  stagingAreas: number
  plannedSites: number
  blueprints: number
  /** So viel Prozent bringt jede Stufe einer Umrüstung. */
  /** Höchsttempo mit Sonderrechten je Größenklasse in km/h. */
  speedCar: number
  speedVan: number
  speedTruck: number
  speedHeavy: number
  /** Längster Verleih eines Fahrzeugs in Tagen. */
  loanDays: number
  /** So lange vor einer globalen Lage steht ihr Bereitstellungsraum offen, 0 = erst mit dem Beginn. */
  globalStagingHours: number
  /** Arbeitsplätze einer Leitstelle. */
  dispatchers: number
  /** Einsätze je Disponent und Tag. */
  dispatchPerDay: number
  dispatchTrainingMinutes: number
  /** Anteil der Credits bei automatisch disponierten Einsätzen, 0 bis 1. */
  dispatchCredits: number
  dispatcherCost: number
  /** Minuten zwischen zwei Einsätzen einer Leitstelle. */
  dispatchInterval: number
  /** Ab so vielen Einsätzen gilt die Stufe. */
  dispatchLevel2: number
  dispatchLevel3: number
  dispatchLevel4: number
  dispatchLevel5: number
  dispatchLevelMissions: number
  dispatchLevelCredits: number
  dispatchLeadMissions: number
  dispatchFocusCredits: number
  dispatchFocusCost: number
  dispatchFocusMinutes: number
  /** So viele Minuten vorher steht ein geplantes Update oben im Spiel. */
  updateNoticeMinutes: number
  /** 1, wenn ein Update die offenen Einsätze beendet (außer Großlagen und globalen Lagen), sonst 0. */
  updateFinishes: number
}

/** Abschaltbare Funktionen. */
export type HolidayKey = 'NEW_YEAR' | 'CHRISTMAS' | 'EPIPHANY' | 'NICHOLAS' | 'EMERGENCY_DAY' | 'VALENTINE' | 'EASTER' | 'MAY' | 'FATHERS_DAY' | 'PENTECOST' | 'UNITY' | 'HALLOWEEN' | 'MARTIN' | 'CARNIVAL' | 'WINTER'
/** Abschnitt, in dem ein Feiertag die Gestaltung bestimmt. `catchSeconds`: so oft taucht eine Figur auf, 0 = nie. */
export interface HolidayPhase {
  key: HolidayKey
  startsAt: string
  endsAt: string
  decoration: boolean
  falling: boolean
  catchSeconds: number
  /** Ändert sich mit den Missionen des Teams */
  missions: number
}
export type QuestPeriod = 'DAY' | 'WEEK' | 'MONTH' | 'HOLIDAY'
export type QuestMetric = 'MISSIONS' | 'ARRIVALS' | 'EARNED' | 'BIG' | 'PERSONS' | 'CALLS' | 'HELPED' | 'SHARED' | 'MAJORS' | 'DAYS' | 'RECRUITED' | 'TRAINED' | 'VEHICLES' | 'BUILT' | 'DAILIES' | 'WEEKLIES' | 'CATCH'
export interface Quest {
  /** Eigener Text des Teams, sonst beschreibt sich das Ziel selbst. */
  title?: string
  metric: QuestMetric
  org?: Org
  target: number
  credits: number
  boosters: Gift[]
}
export interface QuestBonus {
  credits: number
  random: boolean
  boosters: Gift[]
}
export interface QuestRound {
  period: QuestPeriod
  /** Nur bei `HOLIDAY`. */
  holiday?: HolidayKey
  endsAt: string
  quests: { id: number; quest: Quest; progress: number; claimed: boolean }[]
  bonus: QuestBonus
  bonusPaid: boolean
}
export interface QuestOverview {
  enabled: boolean
  rounds: QuestRound[]
}
export interface QuestClaim {
  credits: number
  boosters: Gift[]
  quests: QuestOverview
}

export type ApplicationState = 'NEW' | 'REVIEW' | 'ACCEPTED' | 'REJECTED'
export interface ApplicationAnswer { question: string; answer: string }
export interface ApplicationPost { key: string; name: string; text: string; open: boolean }
export interface ApplicationQuestion { key: string; text: string; hint: string; required: boolean }
/** Bewerbung für das Team aus Sicht des Spielers. */
export interface ApplicationView {
  open: boolean
  intro: string
  /** 0 = keins. */
  minAge: number
  posts: ApplicationPost[]
  questions: ApplicationQuestion[]
  /** Warum es gerade nicht geht. Fehlt, wenn es geht. */
  blocked?: string
  own: { id: number; post: string; answers: ApplicationAnswer[]; state: ApplicationState; reply: string; createdAt: string; decidedAt?: string }[]
  keepDays: number
}

export type Feature = 'maintenance' | 'fireWatch' | 'preannounce' | 'teamApplications' | 'deviceData' | 'streamDeck' | 'map3d' | 'chat' | 'allianceBuildings' | 'allianceMap' | 'majorMissions' | 'allianceEvents' | 'globalMissions' | 'allianceAds' | 'tickets' | 'emergencyCalls' | 'graphicPacks' | 'graphicGallery' | 'imageSearch' | 'videoWindow' | 'playerVideos' | 'youtubeVideos' | 'runGame' | 'soundPacks' | 'phoneVoice' | 'realVoices' | 'soundGallery' | 'callTalk' | 'aiRating' | 'ticketAi' | 'dailyRewards' | 'boosters' | 'dispatchCenter' | 'practice' | 'radioVoice' | 'onlineList' | 'quests' | 'staging' | 'weather' | 'checkpoints' | 'exercises' | 'patrols' | 'traffic' | 'allianceBoard' | 'medals' | 'friends' | 'sitePlans' | 'blueprints' | 'vehicleTrade' | 'bank' | 'refits' | 'staffMoves' | 'ownMissions' | 'clinics' | 'treatmentPosts' | 'missionPlans' | 'missionBoards' | 'allianceFunds' | 'ticketRating' | 'stationCover'

export type BoosterKind = 'SPEED' | 'WORK' | 'CREDITS' | 'BUILD' | 'TRAINING' | 'STAFF'

/** Ein Booster, wie er verschenkt wird. */
export interface Gift {
  kind: BoosterKind
  scope: 'PLAYER' | 'ALLIANCE'
  factor: number
  minutes: number
}

export interface Booster extends Gift {
  id: number
  userId: number
  owner: string
  /** Woher er kommt, z. B. „Tägliche Belohnung, Tag 7“. */
  source: string
  createdAt: string
  allianceId?: number
  /** Fehlt, solange er nicht eingesetzt ist. */
  startsAt?: string
  endsAt?: string
}

export interface SpecialReward {
  id: number
  title: string
  text: string
  startAt: string
  endAt: string
  credits: number
  boosters: Gift[]
}

export interface Rewards {
  daily: {
    enabled: boolean
    /** Abgeholte Tage in Folge. */
    streak: number
    /** 1 bis 7: heute abgeholt oder als Nächstes dran. */
    day: number
    claimed: boolean
    nextAt: string
    /** Credits für jeden der sieben Tage. */
    credits: number[]
  }
  specials: { reward: SpecialReward; claimed: boolean }[]
  boostersEnabled: boolean
  /** Noch nicht eingesetzt. */
  boosters: Booster[]
  /** Laufend oder eingereiht, auch die des Verbunds. */
  active: Booster[]
  /** So viel schneller geht es dauerhaft durch Projekte des Verbunds. */
  projects: Partial<Record<ProjectKind, number>>
}

export interface RewardClaim {
  credits: number
  boosters: Gift[]
  rewards: Rewards
}

/** Werbung des Verbunds auf dem Discord-Server. */
export interface AllianceAd {
  id: number
  allianceId: number
  alliance: string
  tag: string
  members: number
  author?: string
  text: string
  days: number
  price: number
  /** Gebuchte Nachrichten. */
  total: number
  sent: number
  nextAt: string
  state: 'RUNNING' | 'DONE' | 'STOPPED'
  createdAt: string
}

export interface AdOffer {
  /** Der Bot läuft und der Kanal für Werbung steht. */
  available: boolean
  pricePerDay: number
  perDay: number
  maxDays: number
  ads: AllianceAd[]
}

export type EventTheme = 'NONE' | 'WINTER' | 'NEW_YEAR' | 'CARNIVAL' | 'EASTER' | 'SUMMER' | 'AUTUMN' | 'HALLOWEEN' | 'STORM'

export interface GameEvent {
  id: number
  name: string
  description: string
  theme: EventTheme
  startAt: string
  endAt: string
  /** Steht schon vor dem Beginn auf der News-Website. */
  announced: boolean
  creditsPercent: number
  discountPercent: number
  ratePercent: number
  templates: string[]
  templateFactor: number
  /** Fehlt, wenn das Event überall gilt. */
  area?: { lat: number; lon: number }[]
  /** Abgeschlossene Einsätze bis zur Belohnung, 0 = ohne Belohnung. */
  goal: number
  rewardCredits: number
}

export interface PlayerEvent {
  event: GameEvent
  running: boolean
  /** Eigene abgeschlossene Einsätze seit Beginn. */
  missions: number
  claimed: boolean
}

export interface Banner {
  id: number
  text: string
  level: 'INFO' | 'WARNING'
}

/** Alles, was das Team für die ganze Spielwelt einstellt. */
/** Rang eines Spielers, siehe `lib/ranks.ts`. */
export interface PlayerRank {
  id: number
  name: string
  icon: string
  /** `#RRGGBB` */
  color: string
  /** Ab so vielen Punkten. */
  points: number
  /** Einmalige Prämie in Credits. */
  reward: number
  /** Hat eine eigene Rolle auf Discord. */
  discord: boolean
}

export interface StaffRank {
  role: string
  name: string
  color: string
}

/** Wie Spieler auf eine Frage in einem Pop-up antworten. */
export type QuestionKind = 'STARS' | 'FACES' | 'SCALE' | 'YES_NO' | 'CHOICE' | 'MULTI' | 'TEXT'
export interface PopupQuestion {
  text: string
  kind: QuestionKind
  /** Nur bei CHOICE und MULTI. */
  options: string[]
  /** Dazu darf etwas geschrieben werden. */
  comment: boolean
}
/** `rating`: Sterne und Gesichter 1 bis 5, Skala 0 bis 10, Ja 1, Nein 0. `picks`: gewählte Antworten, ab 0 gezählt. */
export interface PopupAnswer {
  rating?: number
  picks: number[]
  text: string
}

export interface Popup {
  id: number
  /** Steigt, wenn das Team es allen noch einmal zeigt. */
  round: number
  title: string
  text: string
  level: 'INFO' | 'WARNING'
  /** Knopf mit Link, beides oder nichts. */
  button?: string | null
  link?: string | null
  question?: PopupQuestion
  /** Gruß zum Jahreswechsel. */
  wish?: boolean
}

/** Eigenes Video für das Fenster über der Karte. Mit `youtubeId` ist es ein Link, sonst eine hochgeladene Datei. */
export interface OwnVideo {
  id: string
  name: string
  youtubeId?: string | null
  portrait: boolean
  bytes: number
  createdAt: string
}
export interface OwnVideos {
  videos: OwnVideo[]
  /** So groß ist jeder Teil beim Hochladen. */
  partBytes: number
}

export interface World {
  limits: Limits
  features: Record<Feature, boolean>
  /** Textbausteine für Rückmeldungen. */
  snippets: string[]
  callsignSchemes: { key: string; name: string }[]
  majorTemplates: MajorTemplate[]
  events: PlayerEvent[]
  banners: Banner[]
  /** Nachrichten des Teams, die als Fenster aufgehen, nur ungelesene. */
  popups: Popup[]
  /** Geplanter Beginn einer Wartung. */
  maintenanceAt?: string
  /** Seit wann ein Update ansteht oder läuft. */
  updateAt?: string
  /** Termin eines geplanten Updates. */
  plannedUpdateAt?: string
  /** Letzte Veröffentlichung einer Neuigkeit. */
  newsAt?: string
  unreadTickets: number
  /** Vom niedrigsten zum höchsten. */
  ranks: PlayerRank[]
  /** Leer, wenn Teamränge nicht gezeigt werden sollen. */
  staffRanks: StaffRank[]
  rewards: Rewards
  practiceSites: PracticeSite[]
  /** Video für das Fenster über der Karte. */
  video?: string
  /** Schulen des Teams für alle Spieler. */
  globalSchools: GlobalSchool[]
  /** Laufende und bald beginnende Feiertage. */
  holidays: HolidayPhase[]
  /** Hat einen eigenen Creator-Code. */
  creator?: boolean
  /** Fehlt, wenn es auf Discord nichts zu holen gibt. */
  discord?: DiscordOffer
}

/** Belohnung rund um Creator-Codes. `points` zählen für den Rang. */
export interface CreatorReward {
  credits: number
  points: number
  boosters: Gift[]
}
/** `welcome` für jeden, der den Code eingibt, `stages` für den Creator. */
export interface CreatorPlan {
  welcome: CreatorReward
  stages: { count: number; reward: CreatorReward }[]
}
/** Eigener Code mit Stand und Stufen. */
export interface CreatorCode {
  code: string
  active: boolean
  registrations: number
  welcome: CreatorReward
  steps: { count: number; reward: CreatorReward; reachedAt?: string }[]
}

export interface Article {
  id: number
  /** Steht auch auf der News-Website, dort auf Wunsch ganz oben. */
  onSite: boolean
  pinned: boolean
  /** Stand des Titelbilds, fehlt ohne Bild. */
  imageAt?: string
  title: string
  text: string
  author: string
  publishedAt?: string
  updatedAt: string
}

export type TicketCategory = 'QUESTION' | 'BUG' | 'ACCOUNT' | 'PLAYER' | 'IDEA'
export type TicketState = 'OPEN' | 'IN_PROGRESS' | 'WAITING' | 'DONE'
export type TicketPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'

export interface TicketImage { id: string; width: number; height: number }

export interface Ticket {
  id: number
  userId: number
  player: string
  subject: string
  category: TicketCategory
  state: TicketState
  /** Ab hier bis `needsAnswer` nur für das Team. */
  priority?: TicketPriority
  labels?: string[]
  assigneeId?: number
  assignee?: string
  parentId?: number
  needsAnswer?: boolean
  rating?: number
  ratingText?: string
  closedAt?: string
  /** Ungelesene Antwort für den Spieler. */
  unread: boolean
  createdAt: string
  updatedAt: string
}

export interface TicketThread {
  ticket: Ticket
  messages: { id: number; kind: 'PLAYER' | 'STAFF' | 'NOTE' | 'AI' | 'SYSTEM'; authorId?: number; author: string; text: string; images: TicketImage[]; createdAt: string }[]
  /** Weitere Spieler, die mitlesen und antworten. */
  players: { id: number; name: string }[]
  /** Ob die KI auf die nächste Nachricht antwortet. */
  ai: boolean
  /** Angaben zum Gerät, die der Spieler mitgeschickt hat. */
  tech?: Record<string, string>
  /** Dann schließt sich ein wartendes Ticket von selbst. */
  closes?: string
  /** Verlauf und zugehörige Tickets, nur für das Team. */
  events?: { id: number; actor: string; text: string; createdAt: string }[]
  related?: Ticket[]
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
  /** Art des Orts, `street` für eine Straße oder `address` für ein Haus */
  kind: string
  postcode: string
  /** Ort einer Straße oder Adresse */
  city: string | null
  lat: number
  lon: number
}

export type LoginProvider = 'DISCORD' | 'GOOGLE'

/** Newsletter des eigenen Kontos. */
export interface NewsletterState {
  active: boolean
  /** Die E-Mail-Adresse ist bestätigt. */
  verified: boolean
  /** Das Spiel kann zurzeit E-Mails verschicken. */
  available: boolean
  /** Credits, die das Abonnieren diesem Konto noch bringt. */
  reward: number
  /** So viele Stunden muss man danach dabeibleiben, um sie zu behalten, 0 = ohne Bedingung. */
  keepHours: number
  /** So viele Credits kostet das Abbestellen gerade. */
  loss: number
  lossUntil?: string
}

/** Adresse, Passwort und Anbieter des eigenen Kontos. */
export interface EmailState {
  email?: string
  verified: boolean
  /** An diese Adresse ist ein Code unterwegs. */
  waiting?: string
  /** Das Spiel kann zurzeit E-Mails verschicken. */
  available: boolean
  /** Credits, die das Bestätigen diesem Konto noch bringt. */
  reward: number
  password: boolean
  logins: LoginProvider[]
}

/** Was nach dem Weg über einen Anbieter noch offen ist. */
export interface ExternalOutcome {
  error?: string
  /** Neues Konto, dem noch der Spielername fehlt. */
  pending?: { provider: LoginProvider; name: string; email?: string }
}

export interface PublicConfig {
  version: string
  registrationOpen: boolean
  /** Wege, auf denen ein Code für ein neues Passwort kommt. Leer: Das kann nur das Team. */
  passwordReset: ('DISCORD' | 'MAIL')[]
  /** Anbieter, mit denen man sich registrieren und anmelden kann. */
  logins: LoginProvider[]
  /** Discord fragt beim Anmelden auch, ob der Bot den Spieler zurückholen darf. */
  discordRestore: boolean
  /** Es gibt gültige Creator-Codes. */
  creatorCodes?: boolean
  /** Laufende und bald beginnende Feiertage. */
  holidays?: HolidayPhase[]
  maintenance: boolean
}

export type LiveEvent =
  | { type: 'deck.changed'; at: string; data: Record<string, never> }
  | { type: 'deck.command'; at: string; data: { tab: string; action: string; value: string } }
  | { type: 'sounds.changed'; at: string; data: Record<string, never> }
  | { type: 'graphics.changed'; at: string; data: { everyone: boolean } }
  | { type: 'construction.finished'; at: string; data: { buildingId: number; building: string; work?: string } }
  | { type: 'campaign.finished'; at: string; data: { buildingId: number; building: string; joined: number; noSpace: boolean } }
  | { type: 'mission.created' | 'mission.updated' | 'mission.shared'; at: string; data: Mission }
  | { type: 'mission.finished'; at: string; data: { id: number; success: boolean; credits: number; rewarded?: number[] } }
  | { type: 'mission.withdrawn'; at: string; data: { id: number } }
  | { type: 'alliance.updated'; at: string; data: Alliance }
  | { type: 'alliance.treasury'; at: string; data: { version: number; treasury: number } }
  | { type: 'alliance.membership'; at: string; data: Record<string, never> }
  | { type: 'alliance.schools'; at: string; data: Record<string, never> }
  | { type: 'alliance.requests'; at: string; data: OwnRequest[] }
  | { type: 'alliance.vehicle'; at: string; data: Vehicle }
  | { type: 'alliance.building'; at: string; data: MemberBuilding }
  | { type: 'alliance.buildingRemoved'; at: string; data: { id: number } }
  | { type: 'alliance.radio'; at: string; data: RadioMessage }
  | { type: 'chat.message'; at: string; data: ChatMessage }
  | { type: 'vehicle.status' | 'vehicle.route'; at: string; data: Vehicle }
  | { type: 'building.updated'; at: string; data: Building }
  | { type: 'radio.message'; at: string; data: RadioMessage }
  | { type: 'crew.call'; at: string; data: CrewCall }
  | { type: 'credits.changed'; at: string; data: { transactionId: number; credits: number; rankPoints: number; amount: number; reason: string } }
  | { type: 'rank.reached'; at: string; data: { rankId: number; reward: number } }
  | { type: 'course.finished'; at: string; data: { id: number; training: string; participants: number; followUp?: string; problem?: string } }
  | { type: 'aao.updated'; at: string; data: AaoPreset[] }
  | { type: 'aao.shared'; at: string; data: Record<string, never> }
  | { type: 'me.updated'; at: string; data: Profile }
  | { type: 'maintenance'; at: string; data: { enabled: boolean } }
  | { type: 'mission.deleted'; at: string; data: { id: number } }
  | { type: 'moderation.waiting'; at: string; data: { text: string } }
  | { type: 'admin.notice'; at: string; data: { text: string } }
  | { type: 'inbox.updated'; at: string; data: { unread: number } }
  | { type: 'staging.updated'; at: string; data: StagingArea }
  | { type: 'staging.announced'; at: string; data: StagingArea }
  | { type: 'staging.removed'; at: string; data: { id: number } }
  | { type: 'traffic.updated'; at: string; data: Obstacle[] }
  | { type: 'patrols.updated'; at: string; data: Patrols }
  | { type: 'notes.updated'; at: string; data: { notes: Note[]; ignored: IgnoredPlayer[] } }
  | { type: 'containers.updated'; at: string; data: DroppedContainer[] }
  | { type: 'staging.vehicles'; at: string; data: { id: number } }
  | { type: 'globalSchool.updated'; at: string; data: GlobalSchool }
  | { type: 'globalSchool.removed'; at: string; data: { id: number } }
  | { type: 'events.updated'; at: string; data: PlayerEvent[] }
  | { type: 'rewards.updated'; at: string; data: Rewards }
  | { type: 'quests.changed'; at: string; data: object }
  | { type: 'board.changed'; at: string; data: object }
  | { type: 'mission.board'; at: string; data: BoardSummary }
  | { type: 'clinic.changed'; at: string; data: { id: number; trips: boolean } }
  | { type: 'list.changed'; at: string; data: { list: 'sites' | 'market' | 'bank' | 'blueprints' | 'plans' | 'funds' } }
  | { type: 'friends.changed'; at: string; data: { request?: string } }
  | { type: 'medals.earned'; at: string; data: { names: string[]; credits: number } }
  | { type: 'ticket.updated'; at: string; data: { id: number; unread: number } }
  | { type: 'state.reset' | 'catalog.changed' | 'world.changed' | 'application.changed' | 'device.question'; at: string; data: Record<string, never> }

export interface Coverage {
  zoom: number
  /** Je Zelle drei Zahlen: Spalte, Zeile (Web-Mercator in dieser Zoomstufe) und Fahrzeit in Sekunden. */
  cells: number[]
}

export interface StatisticsDay {
  day: string
  inTime: number
  /** Zu spät oder gar nicht erreicht. */
  late: number
}

export interface RankedPlayer {
  rank: number
  userId: number
  name: string
  missions: number
  /** Punkte für den Rang als Spieler. */
  points: number
  staff?: string
}

export interface Statistics {
  days: number
  finished: number
  expired: number
  credits: number
  /** Zeiten in Sekunden. */
  response: { limitMinutes: number; inTime: number; late: number; missed: number; median?: number; p95?: number }
  perDay: StatisticsDay[]
  calls: { classified: number; correct: number }
  utilization: { org: Org; vehicles: number; share: number }[]
  ranking: RankedPlayer[]
  /** Fehlt ohne abgeschlossenen Einsatz. */
  own?: RankedPlayer
}

export interface ActivityTotals {
  finished: number
  expired: number
  /** Einnahmen aus Einsätzen und Transporten. */
  credits: number
}

export interface ActivityDay {
  day: string
  missions: number
  credits: number
}

/** Einsätze und Verdienst im Zeitraum und seit der Registrierung. */
export interface Activity {
  now: ActivityTotals
  /** Der gleich lange Zeitraum davor. */
  before: ActivityTotals
  perDay: ActivityDay[]
  /** Eingang nach Stunde des Tages, 24 Werte ab Mitternacht. */
  hours: number[]
  orgs: { name: Org; count: number }[]
  keywords: { name: string; count: number }[]
  vehicles: { name: string; count: number }[]
  money: { source: 'mission' | 'person' | 'reward' | 'build' | 'staff' | 'other'; income: number; expense: number }[]
  career: { since: string; totals: ActivityTotals; bestDay?: ActivityDay; longestStreak: number; buildings: number; vehicles: number; personnel: number }
}

/** Wer gerade spielt. */
export interface Online {
  count: number
  /** Möchten nicht namentlich erscheinen. */
  hidden: number
  list: { userId: number; name: string; points: number; staff?: string; alliance?: string; comrade: boolean }[]
  /** Verschiedene Spieler in den letzten 24 Stunden. */
  today: number
  players: number
  peak: { online: number; at: string }
  hours: { at: string; online?: number }[]
}

/** Leistung einer eigenen Wache im gewählten Zeitraum. */
export interface StationSummary {
  buildingId: number
  /** Offene Einsätze, die bei ihr entstanden sind, und wie viele es zugleich sein dürfen. */
  open: number
  limit: number
  generated: number
  expired: number
  driven: number
  credits: number
}

export interface StationDetail {
  summary: StationSummary
  generated: { name: string; count: number }[]
  driven: { name: string; count: number }[]
  vehicles: { name: string; count: number }[]
  possible: { keyword: string; org: string }[]
}

/** Verknüpfung des Spielkontos mit Discord. */
export interface DiscordAccount {
  available: boolean
  /** Ohne Verknüpfung geht es zurzeit nicht ins Spiel. */
  required: boolean
  /** Geht auch mit einem Klick über Discord. */
  login: boolean
  /** Link zum Server, leer ohne. */
  invite: string
  /** Credits, die das Verknüpfen noch bringt, 0 ohne. */
  reward: number
  /** Link in den Bereich des eigenen Verbunds, leer ohne. */
  alliance: string
  /** Name des verknüpften Discord-Kontos. */
  name?: string
  /** Nach so vielen Tagen ohne Spiel erinnert der Bot per Direktnachricht, 0 = nie. */
  awayDays: number
  /** Darf der Bot ihn auf einen neuen Server holen? `OFF`: danach fragt das Spiel nicht. */
  restore?: 'OFF' | 'ASK' | 'ALLOWED'
  /** Der Spieler will daran erinnert werden. */
  away: boolean
}

/** Was Discord dem Spieler gerade bringt. */
export interface DiscordOffer {
  /** Er kann sein Konto verknüpfen und hat es noch nicht getan. */
  open: boolean
  /** Credits, die das Verknüpfen noch bringt. */
  reward: number
  /** Link zum Server, leer ohne. */
  invite: string
  /** Der geltende Wochencode. Wie er lautet, steht nur auf Discord. */
  code?: { id: number; credits: number; redeemed: boolean; nextAt: string; /** Erst nach dem Verknüpfen einlösbar */ locked: boolean }
}

export interface DiscordCode { code: string; expiresAt: string }

export type DateAnswer = 'YES' | 'MAYBE' | 'NO'

/** Termin im Verbund. In den Listen stehen Namen. */
export interface AllianceDate {
  id: number
  title: string
  text: string
  startsAt: string
  endsAt: string
  minutes: number
  authorId?: number
  author?: string
  yes: string[]
  maybe: string[]
  no: string[]
  mine?: DateAnswer
}

export interface AlliancePoll {
  id: number
  question: string
  multiple: boolean
  endsAt: string
  open: boolean
  authorId?: number
  author?: string
  options: { text: string; votes: number; mine: boolean }[]
  voters: number
}

export interface ForumTopic {
  id: number
  title: string
  pinned: boolean
  closed: boolean
  author?: string
  posts: number
  postedAt: string
  lastAuthor?: string
  unread: boolean
}

export interface ForumPost {
  id: number
  authorId?: number
  author?: string
  text: string
  createdAt: string
  editedAt?: string
  mine: boolean
}

export interface ForumThread {
  topic: ForumTopic
  posts: ForumPost[]
}

export interface AllianceBoard {
  dates: AllianceDate[]
  polls: AlliancePoll[]
  topics: ForumTopic[]
  open: number
}

export type MedalMetric = 'MISSIONS' | 'HELPED' | 'MAJORS' | 'SHARED' | 'PERSONS' | 'CALLS' | 'BEST_DAY' | 'STREAK' | 'MEMBER_DAYS' | 'ALLIANCE_DAYS' | 'POINTS' | 'BUILDINGS' | 'VEHICLES' | 'STAFF' | 'ORGS' | 'DUTY_DAYS' | 'NIGHTS' | 'WEEKENDS' | 'HOLIDAYS' | 'GUARDS' | 'CHASES' | 'PATIENTS' | 'PRISONERS' | 'VARIETY' | 'EVENTS' | 'QUESTS' | 'TRAINED' | 'VETERAN' | 'FRIENDS' | 'MANUAL'
export type MedalShape = 'CROSS' | 'STAR' | 'SHIELD' | 'ROUND' | 'MALTESE' | 'PIN' | 'SUN' | 'CLASP'
export type MedalSymbol = 'PLUS' | 'FLAME' | 'PULSE' | 'BADGE' | 'GEAR' | 'WAVE' | 'PEAK' | 'ANCHOR' | 'EAGLE' | 'KEY' | 'BOLT' | 'HOOK' | 'TREE' | 'WIND' | 'SNOW' | 'ROAD' | 'RAIL' | 'HEART' | 'PAW' | 'LENS' | 'DROP' | 'ROPE' | 'TICKET' | 'PLANE' | 'BARN' | 'HOUSE' | 'MOON' | 'CALENDAR' | 'HAND' | 'STAR' | 'CROWN' | 'LAUREL' | 'BOOK' | 'PHONE' | 'BRICK'
export type MedalMetal = 'BRONZE' | 'SILVER' | 'GOLD' | 'PLATINUM'

export interface Medal {
  key: string
  name: string
  text: string
  metric: MedalMetric
  org?: Org
  target: number
  shape: MedalShape
  metal: MedalMetal
  ribbon: string
  credits: number
  /** Bild in der Mitte, ohne Angabe ein Kreuz. */
  symbol?: MedalSymbol
  /** Farbe der Streifen im Band, ohne Angabe Weiß. */
  stripe?: string
  /** Nur Einsätze, deren Stichwort eins dieser Wörter enthält. */
  words?: string
}

export interface EarnedMedal {
  medal: Medal
  earnedAt: string
}

export interface MedalProgress {
  medal: Medal
  earnedAt?: string
  value: number
}

/** Was andere von einem Spieler sehen. `online` fehlt, wenn er es nicht zeigt. */
export interface PlayerCard {
  id: number
  name: string
  points: number
  staff?: string
  since: string
  online?: boolean
  allianceId?: number
  alliance?: string
  allianceTag?: string
  missions: number
  buildings: number
  vehicles: number
  medals: EarnedMedal[]
}

export interface Friend {
  userId: number
  name: string
  points: number
  alliance?: string
  state: 'FRIEND' | 'INCOMING' | 'OUTGOING'
  online?: boolean
  lastSeen?: string
  since: string
}

/** Arten echter Wachen aus OpenStreetMap. */
export type RealStationGroup = 'fire' | 'ftz' | 'ems' | 'doctor' | 'air' | 'aid' | 'care' | 'control' | 'hospital' | 'police' | 'riot' | 'police-air' | 'police-water'
  | 'federal-police' | 'customs' | 'balm' | 'thw' | 'eod' | 'water' | 'mountain' | 'sea' | 'bundeswehr' | 'towing' | 'academy' | 'school'

export type BorderKind = 'STATE' | 'DISTRICT' | 'CITY' | 'SEAT' | 'TOWN'

/** Eine Linie zwischen zwei Gebieten kommt nur einmal vor, `kinds` nennt die Arten beiderseits, mit Leerzeichen getrennt. */
export interface Borders {
  regions: { kind: BorderKind; name: string; lat: number; lon: number }[]
  lines: { kinds: string; path: string }[]
}

/** Kurzfassung einer Lagetafel. `rate`: Anteil des Bedarfs, der gerade gedeckt ist. `tasks`: Aufgaben, die niemand hat. */
export interface BoardSummary {
  missionId: number
  rate: number
  tasks: number
}

export type BoardTheme = 'MARCH' | 'VENUE' | 'FIRE' | 'MEDICAL' | 'TECHNICAL' | 'WATER' | 'MOUNTAIN'
export type PuzzleKind = 'CORDON' | 'PIPES' | 'TRIAGE' | 'SEARCH'

/** Lagetafel eines langen Einsatzes. */
export interface MissionBoard {
  missionId: number
  theme: BoardTheme
  sections: { label: string; needed: number; vehicles: number[] }[]
  /** Bisher richtig besetzt, 0 bis 1, beim Laden. `boardQuality` rechnet weiter. */
  quality: number
  /** Richtig besetzte Zeit bis `since`, seitdem läuft sie mit `rate` weiter. */
  coveredMs: number
  rate: number
  since: string
  startedAt: string
  nextShiftAt: string
  news?: { section: number; text: string }
  bonusPercent: number
  tasks: BoardTask[]
  taskCredits: number
  /** So viele gelöste Aufgaben bringen heute noch Credits. */
  tasksLeft: number
}

export interface BoardTask {
  id: number
  kind: PuzzleKind
  label: string
  done: boolean
  by?: string
  mine: boolean
  until?: string
}

export interface Puzzle {
  id: number
  kind: PuzzleKind
  label: string
  /** Absperren: 0 Straße, 1 Haus, 2 Gefahr, 3 zu nah. Leitung: offene Seiten je Stück. */
  cells: number[]
  width: number
  limit: number
  people: { name: string; finding: string; walks: boolean; breaths: number; pulse: boolean; answers: boolean }[]
  probes: { cell: number; distance: number }[]
  attemptsLeft: number
  until: string
}

export interface PuzzleOutcome {
  solved: boolean
  over: boolean
  task?: Puzzle
  credits: number
}

/** Dieselben Namen wie bei den Boostern. */
export type ProjectKind = 'TRAINING' | 'BUILD' | 'STAFF' | 'WORK'
export interface AllianceProject {
  kind: ProjectKind
  label: string
  effect: string
  stage: number
  percent: number
  /** Schon für die nächste Stufe eingezahlt. */
  paid: number
  /** Preis der nächsten Stufe, fehlt wenn alle fertig sind. */
  price?: number
}
export type GrantState = 'OPEN' | 'APPROVED' | 'USED' | 'REJECTED' | 'EXPIRED' | 'WITHDRAWN'
export interface VehicleGrant {
  id: number
  userId: number
  name: string
  vehicleType: string
  vehicle: string
  amount: number
  reason: string
  state: GrantState
  decidedBy?: string
  createdAt: string
  validUntil?: string
}
export type GoalKind = 'MISSIONS' | 'HELP' | 'TASKS'
export interface WeeklyGoal {
  id: number
  kind: GoalKind
  label: string
  minimum: number
  pool: number
  places: number
  state: 'RUNNING' | 'DONE'
  startsAt: string
  endsAt: string
  /** `place` ist 0, solange der Mindestwert fehlt. */
  standings: { userId: number; name: string; count: number; place: number; amount: number }[]
}
/** Wofür die Verbundskasse Geld ausgeben kann. */
export interface AllianceFunds {
  projects: AllianceProject[]
  boosters: { available: boolean; kinds: BoosterKind[]; factor: number; pricePerHour: number; maxHours: number }
  grants: VehicleGrant[]
  grantPercent: number
  grantDays: number
  grantMinDays: number
  grantPerWeek: number
  starter: number
  starterMax: number
  startersPerDay: number
  goals: WeeklyGoal[]
  goalDays: number
  goalMinimum: number
  goalMaxPool: number
}
