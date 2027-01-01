import type { Building, BuildingExtension, BuildingType, ClinicPart, Construction, World } from './types'

/** So viele Bauarbeiten laufen in einem Gebäude höchstens gleichzeitig. */
export const PARALLEL_WORKS = 2

/** Das Gebäude selbst wird noch gebaut. */
export const isUnfinished = (building: Building) => building.constructions.some((c) => c.kind === 'BUILDING')

/** Leitstellengebäude oder Wache mit einer Leitstelle, auch wenn sie noch im Bau ist. */
export const isCenter = (building: Building, type?: BuildingType) => !!type && (type.capacity.controlCenter
  || type.extensions.some((e) => e.controlCenter && (building.extensions.includes(e.key) || building.constructions.some((c) => c.key === e.key))))

export function workName(construction: Construction, building: Building, type?: BuildingType): string {
  if (construction.kind === 'BUILDING') return 'Neubau'
  if (construction.kind === 'LEVEL') return `Ausbaustufe ${building.level + 1}`
  return type?.extensions.find((e) => e.key === construction.key)?.name ?? 'Erweiterung'
}

/** Restzeit in Sekunden, nie negativ. */
export const remaining = (construction: Construction, now: number) =>
  Math.max(0, Math.ceil((new Date(construction.endsAt).getTime() - now) / 1000))

export function progress(construction: Construction, now: number): number {
  const start = new Date(construction.startedAt).getTime()
  const total = new Date(construction.endsAt).getTime() - start
  return total > 0 ? Math.min(1, Math.max(0, (now - start) / total)) : 1
}

/** Preis fürs Überspringen. Berechnet wird jede angefangene Minute, abgerechnet nach der Uhr des Servers. */
export const skipPrice = (construction: Construction, now: number, perMinute: number) =>
  Math.ceil(remaining(construction, now) / 60) * perMinute

/**
 * Warum sich eine Erweiterung noch nicht bauen lässt.
 *
 * @param all alle Gebäude, die der Spieler sieht
 */
export function blocked(extension: BuildingExtension, building: Building, type: BuildingType, all: Iterable<Building> = []): string | undefined {
  if (building.allianceId && (extension.controlCenter || extension.slots || extension.bays.length || extension.countsAs)) return 'Nur in eigenen Gebäuden'
  if (extension.controlCenter) {
    if (building.volunteer) return 'Nur mit hauptamtlicher Besetzung'
  }
  const missing = extension.requires.filter((key) => !building.extensions.includes(key))
    .map((key) => type.extensions.find((e) => e.key === key)?.name ?? key)
  if (missing.length) return `Zuerst nötig: ${missing.join(' und ')}`
  if (building.beds < extension.minBeds) return `Erst ab ${extension.minBeds} Betten`
  if (extension.perBuildings) {
    const same = [...all].filter((b) => b.typeId === building.typeId && b.allianceId === building.allianceId)
    const finished = same.filter((b) => !isUnfinished(b)).length
    const used = same.filter((b) => b.extensions.includes(extension.key) || b.constructions.some((c) => c.key === extension.key)).length
    if (used >= Math.floor(finished / extension.perBuildings)) {
      return `Eines je ${extension.perBuildings} fertige Gebäude dieser Art. Du hast ${finished}, ausgebaut: ${used}`
    }
  }
  return undefined
}

/** Erweiterungen, die im Ausbau stehen. Was man nur beim Bau wählt, fehlt, solange die Wache es nicht hat, samt allem, was darauf aufbaut. */
export function offered(building: Building, type: BuildingType): BuildingExtension[] {
  const has = (key: string) => building.extensions.includes(key) || building.constructions.some((c) => c.key === key)
  const never = new Set(type.extensions.filter((e) => e.atBuild && !has(e.key)).map((e) => e.key))
  for (const e of type.extensions) if (!has(e.key) && e.requires.some((key) => never.has(key))) never.add(e.key)
  return type.extensions.filter((e) => !never.has(e.key))
}

/**
 * Umkreis in Metern, in dem die Einsätze einer Wache liegen, 0 ohne eigene Einsätze.
 *
 * @param building ein vorhandenes Gebäude mit seinen Erweiterungen, auch ein Krankenhaus mit Rettungswache
 */
export function missionRadius(type: BuildingType | undefined, building: Building | undefined, limits: Pick<World['limits'], 'missionRadius' | 'terrainRadius'>): number {
  if (!type || (!type.baseSlots && !(building?.slots && !building.allianceId))) return 0
  const extra = type.extensions.reduce((sum, e) => sum + (building?.extensions.includes(e.key) ? (e.extraRadius ?? 0) : 0), 0)
  return (type.capacity.terrain ? limits.terrainRadius : limits.missionRadius) + extra
}

export type ExtensionState = 'building' | 'open' | 'locked' | 'built'

/** Eine Karte im Ausbau: eine einzelne Erweiterung oder mehrere Stufen derselben Reihe. */
export interface ExtensionBlock {
  key: string
  title: string
  stages: { extension: BuildingExtension; state: ExtensionState }[]
  state: ExtensionState
  /** Um diese Stufe geht es gerade: die im Bau, sonst die nächste, zuletzt die letzte gebaute. */
  current: BuildingExtension
  /** Die Stufe, die sich jetzt bauen lässt, auch während eine andere im Bau ist. */
  next?: BuildingExtension
  /** Die Stufe, die als erste wieder zurückgebaut wird. */
  last?: BuildingExtension
}

/** Fasst Stufen derselben Reihe zusammen. Der Block steht, wo seine erste Stufe steht. */
export function blocks(extensions: BuildingExtension[], stateOf: (extension: BuildingExtension) => ExtensionState): ExtensionBlock[] {
  const rows = new Map<string, BuildingExtension[]>()
  for (const e of extensions) {
    const key = e.series ? `series:${e.series}` : e.key
    rows.set(key, [...(rows.get(key) ?? []), e])
  }
  return [...rows].map(([key, list]) => {
    const stages = list.map((extension) => ({ extension, state: stateOf(extension) }))
    const first = (state: ExtensionState) => stages.find((s) => s.state === state)?.extension
    const last = stages.filter((s) => s.state === 'built').at(-1)?.extension
    const state = (['building', 'open', 'locked', 'built'] as const).find((s) => first(s))!
    return { key, title: list.length > 1 ? list[0]!.series! : list[0]!.name, stages, state, current: state === 'built' ? last! : first(state)!, next: first('open'), last }
  })
}

const NUMBERS = ['slots', 'beds', 'cells', 'personnel', 'staff', 'classrooms', 'storage', 'extraRadius', 'extraMissions', 'refitPlaces'] as const

/** Was mehrere Stufen zusammen an Zahlen bringen. Gleiche Plätze zählen als einer. */
export function together(stages: BuildingExtension[]): BuildingExtension | undefined {
  if (!stages.length) return undefined
  const sum = { ...stages[0]!, bays: [] as BuildingExtension['bays'], clinic: undefined as ClinicPart | undefined, bonus: 0 }
  for (const n of NUMBERS) sum[n] = stages.reduce((all, e) => all + (e[n] ?? 0), 0)
  for (const bay of stages.flatMap((e) => e.bays)) {
    const same = sum.bays.find((b) => b.types.join() === bay.types.join())
    if (same) same.count += bay.count
    else sum.bays.push({ ...bay })
  }
  const clinics = stages.flatMap((e) => e.clinic ?? [])
  if (clinics.length) {
    const places: NonNullable<ClinicPart['stations']> = {}
    for (const [key, n] of clinics.flatMap((c) => Object.entries(c.stations ?? {}) as [keyof typeof places, number][])) places[key] = (places[key] ?? 0) + n
    const all = (key: 'speed' | 'walkIns' | 'income' | 'ambulances') => clinics.reduce((n, c) => n + (c[key] ?? 0), 0)
    sum.clinic = { stations: places, speed: all('speed'), walkIns: all('walkIns'), income: all('income'), ambulances: all('ambulances') }
  }
  const controls = stages.flatMap((e) => e.control ?? [])
  const add = (key: 'desks' | 'perDay' | 'speed' | 'credits' | 'training' | 'turnout') => controls.reduce((all, c) => all + (c[key] ?? 0), 0)
  sum.control = controls.length ? { desks: add('desks'), perDay: add('perDay'), speed: add('speed'), credits: add('credits'), training: add('training'), turnout: add('turnout'), courses: controls.some((c) => c.courses) } : undefined
  return sum
}

export type StageArt = 'shelf' | 'cell' | 'bed' | 'class' | 'desk' | 'radius' | 'lift' | 'boat' | 'container' | 'trailer' | 'power' | 'garage' | 'house'

/** Welches Bild zu einer Stufe passt. */
export function stageArt(e: BuildingExtension): StageArt {
  const types = [...e.bays.flatMap((b) => b.types), ...e.unlocks]
  const some = (test: RegExp) => types.some((t) => test.test(t))
  if (e.extraRadius) return 'radius'
  if (e.storage) return 'shelf'
  if (e.cells) return 'cell'
  if (e.beds || e.clinic) return 'bed'
  if (e.classrooms) return 'class'
  if (e.control) return 'desk'
  if (e.refitPlaces) return 'lift'
  if (e.flexible) return 'garage'
  if (types.length && types.every((t) => /nea-/.test(t))) return 'power'
  if (some(/boot/)) return 'boat'
  if (some(/^ab-/)) return 'container'
  if (e.bays.length && (some(/^anh-/) || types.every((t) => /^thw-anh-/.test(t)))) return 'trailer'
  return e.slots || e.bays.length ? 'garage' : 'house'
}
