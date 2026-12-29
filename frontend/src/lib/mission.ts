import { isRinging } from './call'
import { formatNumber } from './format'
import { lacking } from './needs'
import { personsAtScene } from './persons'
import type { Mission, MissionStage, MissionOrg, PersonKind, RequirementStatus } from './types'

export type MissionPhase = 'open' | 'short' | 'enroute' | 'working'

/** Kennzeichnung der vom Team erzeugten Einsätze. */
export const SPECIAL_LABEL = { ADMIN: 'Admin-Einsatz', EVENT: 'Event', TEST: 'Testeinsatz', ALLIANCE_EVENT: 'Verbandsevent', CHECKPOINT: 'Selbst eingerichtet', EXERCISE: 'Übung', HIDDEN: 'Getarnt' }

/** Belegt der Einsatz einen Platz der Höchstzahl? Extras und laufende Absicherungen kommen obendrauf. Der Server rechnet genauso. */
export const takesPlace = (mission: Pick<Mission, 'major' | 'special' | 'guard' | 'workEndsAt'>) => !mission.major && !mission.special && !(mission.guard && mission.workEndsAt)

/** Einsätze eines Verbandsevents gehören wie Großlagen dem ganzen Verbund, sind aber gewöhnliche Einsätze. */
export const isMajor = (mission: { major: boolean; special?: string }) => mission.major && mission.special !== 'ALLIANCE_EVENT'

/**
 * Rot = nichts alarmiert, Orange = es fehlt noch etwas, Gelb = alles Nötige ist unterwegs oder vorgemerkt,
 * Grün = alles vor Ort. Bei Rot und Orange ist der Spieler gefragt.
 */
export function phaseOf(mission: Mission): MissionPhase {
  const alarmed = mission.vehiclesOnSite + mission.vehiclesEnroute + mission.queued.length > 0
  // Das letzte Fahrzeug kann schon mit einem Patienten unterwegs sein.
  const stage = currentStage(mission)
  const begun = !!mission.workEndsAt || (!stage && progressOf(mission, 0) > 0) || !!stage?.endsAt
  if (lacking(mission).length) return alarmed || begun ? 'short' : 'open'
  if (mission.workEndsAt || waitsForTransport(mission)) return 'working'
  if (mission.vehiclesOnSite > 0 && mission.requirements.every((r) => r.present >= r.required)) return 'working'
  return alarmed ? 'enroute' : 'open'
}

export const PHASE_LABEL: Record<MissionPhase, string> = {
  open: 'Niemand alarmiert', short: 'Verstärkung nötig', enroute: 'Alles unterwegs', working: 'Alles vor Ort',
}

/** Womit der Spieler am besten weitermacht: Notrufe, Unversorgtes, Lücken, dann alles, was von allein läuft. */
const urgency = (mission: Mission) => (isRinging(mission) ? 0 : { open: 1, short: 2, enroute: 3, working: 4 }[phaseOf(mission)])

export const STAGE_LABEL: Record<MissionStage['kind'], string> = {
  CLOSURE: 'Strecke sperren', SEARCH: 'Suche', CHASE: 'Verfolgung', SECURE: 'Sperrkreis', EVACUATE: 'Evakuierung', DEFUSE: 'Entschärfung',
}

/** Vor der Arbeit steht noch dieser Abschnitt an. */
export const currentStage = (mission: Mission) => mission.phases.find((p) => p.remainingMs > 0)

export function stageProgress(stage: MissionStage, now: number): number {
  const rest = stage.endsAt ? Math.min(stage.remainingMs, (new Date(stage.endsAt).getTime() - now) * stage.speed) : stage.remainingMs
  return Math.min(1, Math.max(0, 1 - rest / stage.totalMs))
}

/** Fortschritt der Abarbeitung von 0 bis 1. */
export function progressOf(mission: Mission, now: number): number {
  // Ein klingelnder Notruf hat noch keine Dauer.
  if (!mission.durationSeconds) return 0
  // Suche und Bombenentschärfung sind schon Teil der Dauer, das Sperren einer Strecke und die Verfolgung kommen dazu.
  const total = mission.durationSeconds * 1000 - mission.phases.filter((p) => p.kind !== 'CLOSURE' && p.kind !== 'CHASE').reduce((sum, p) => sum + p.totalMs, 0)
  const remaining = mission.workEndsAt
    ? Math.min(mission.workRemainingMs, (new Date(mission.workEndsAt).getTime() - now) * mission.workSpeed)
    : mission.workRemainingMs
  return Math.min(1, Math.max(0, 1 - remaining / total))
}

/** Die Arbeit ist getan, es warten nur noch Patienten oder Gefangene auf Versorgung oder Transport. */
export const waitsForTransport = (mission: Mission) =>
  mission.workRemainingMs === 0 && !mission.workEndsAt && !isRinging(mission)

const PREFIX: Record<string, string> = { Personal: 'Fehlendes', Fahrzeuge: 'Fehlende', Ausstattung: 'Fehlende', Ausbildungen: 'Fehlende' }

/** Fehlende Anforderungen je Kategorie, z. B. „Fehlende Fahrzeuge: 2 Löschfahrzeuge, 1 Drehleiter“. */
export function missingLines(requirements: RequirementStatus[]): string[] {
  const groups = new Map<string, string[]>()
  for (const r of requirements) {
    if (r.present < r.required) {
      const list = groups.get(r.category) ?? []
      list.push(`${formatNumber(r.required - r.present)} ${r.label}`)
      groups.set(r.category, list)
    }
  }
  return [...groups].map(([category, items]) => `${PREFIX[category] ?? 'Fehlt:'} ${category}: ${items.join(', ')}`)
}

export const MISSION_SORTS = ['urgent', 'oldest', 'newest', 'distance', 'credits', 'shared'] as const
export type MissionSort = (typeof MISSION_SORTS)[number]

export type MissionScope = 'own' | 'alliance' | 'major'

/** Ein eigener, freigegebener Einsatz zählt zu beiden Gruppen. Großlagen gehören keinem Einzelnen. */
export function scopesOf(mission: Mission, me: number | undefined): MissionScope[] {
  if (mission.major) return [isMajor(mission) ? 'major' : 'alliance']
  const scopes: MissionScope[] = mission.ownerId === me ? ['own'] : []
  return mission.allianceId ? [...scopes, 'alliance'] : scopes
}

interface Point {
  lat: number
  lon: number
}

/** Luftlinie in Metern. Nur zum Sortieren, Fahrzeiten kommen immer aus dem Routing. */
export function airDistance(a: Point, b: Point): number {
  const rad = Math.PI / 180
  const x = (b.lon - a.lon) * rad * Math.cos(((a.lat + b.lat) / 2) * rad)
  return Math.hypot(x, (b.lat - a.lat) * rad) * 6_371_000
}

/** Grenze in km für einen freigegebenen Einsatz, 0 = keine. Das THW hilft bundesweit, wer eines hat, sieht dessen Einsätze also weiter. */
export function sharedReach(mission: { org: MissionOrg }, limits: { allianceMissionKm: number; thwMissionKm: number }, hasThw: boolean): number {
  const { allianceMissionKm: usual, thwMissionKm: thw } = limits
  return hasThw && mission.org === 'thw' ? usual && thw && Math.max(usual, thw) : usual
}

/**
 * Blendet freigegebene Einsätze anderer aus, die weiter als `km` von jeder eigenen Wache weg sind. Großlagen, eigene Einsätze und solche mit
 * eigenen Fahrzeugen bleiben, ohne Wache oder ohne Grenze alles.
 */
export function isInReach(mission: Mission, me: number | undefined, km: number, stations: Point[], involved: (id: number) => boolean): boolean {
  return !km || !stations.length || mission.major || mission.global || mission.ownerId === me || !mission.allianceId
    || stations.some((s) => airDistance(s, mission) <= km * 1000) || mission.queued.some((q) => q.userId === me) || involved(mission.id)
}

/** Filtert und sortiert die Einsatzliste. Ohne Statusfilter erscheinen alle Einsätze, `persons` zeigt nur solche mit Personen. */
export function arrangeMissions(
  missions: Mission[],
  options: { phases: Set<MissionPhase>; persons?: Set<PersonKind>; search: string; sort: MissionSort; stations: Point[]; scopes?: Set<MissionScope>; me?: number },
): Mission[] {
  const text = options.search.trim().toLowerCase()
  const shown = missions.filter(
    (m) =>
      (!options.scopes?.size || scopesOf(m, options.me).some((s) => options.scopes?.has(s))) &&
      (!options.phases.size || options.phases.has(phaseOf(m))) &&
      (!options.persons?.size || [...options.persons].some((kind) => personsAtScene(m, kind).length)) &&
      `${m.keyword} ${m.previousKeyword ?? ''} ${m.address}`.toLowerCase().includes(text),
  )
  const nearest = new Map(
    options.sort === 'distance'
      ? shown.map((m) => [m.id, Math.min(...options.stations.map((s) => airDistance(s, m)))])
      : [],
  )
  const rank = new Map(options.sort === 'urgent' ? shown.map((m) => [m.id, urgency(m)]) : [])
  const compare: Record<MissionSort, (a: Mission, b: Mission) => number> = {
    urgent: (a, b) => (rank.get(a.id) ?? 0) - (rank.get(b.id) ?? 0) || a.id - b.id,
    oldest: (a, b) => a.id - b.id,
    newest: (a, b) => b.id - a.id,
    distance: (a, b) => (nearest.get(a.id) ?? 0) - (nearest.get(b.id) ?? 0) || a.id - b.id,
    credits: (a, b) => b.credits - a.credits || a.id - b.id,
    shared: (a, b) => Number(!!b.allianceId) - Number(!!a.allianceId) || a.id - b.id,
  }
  return shown.sort(compare[options.sort])
}

/** Weg eines Einsatzes und der Abschnitt, in dem er steht. Der Transport erscheint nur, wenn jemand weggebracht werden muss. */
export function stepsOf(mission: Mission): { steps: string[]; now: number } {
  const stages = mission.phases.map((p) => STAGE_LABEL[p.kind])
  const work = 2 + stages.length
  const steps = ['Alarmieren', 'Anfahrt', ...stages, 'Arbeit', ...mission.persons.some((p) => p.needsTransport || p.kind === 'PRISONER') ? ['Transport'] : [], 'Fertig']
  if (waitsForTransport(mission)) return { steps, now: Math.min(work + 1, steps.length - 2) }
  if (mission.vehiclesOnSite || mission.workEndsAt) {
    const stage = currentStage(mission)
    return { steps, now: stage ? 2 + mission.phases.indexOf(stage) : work }
  }
  return { steps, now: mission.vehiclesEnroute || mission.queued.length ? 1 : 0 }
}
