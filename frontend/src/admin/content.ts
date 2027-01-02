/** Reine Logik der Inhalts-Editoren, ohne DOM. */
import type { Bay, Capabilities, ClinicPart, ControlGear, EquipmentType, Org, Terrain } from '@/lib/types'
import { ORG_LABEL } from './content-labels'
import type { ContentData, ContentItem, ContentKind } from './types'

export const KINDS: { key: ContentKind; label: string; single: string }[] = [
  { key: 'mission-templates', label: 'Einsätze', single: 'Einsatz' },
  { key: 'vehicle-types', label: 'Fahrzeuge', single: 'Fahrzeug' },
  { key: 'equipment-types', label: 'Ausrüstung', single: 'Ausrüstung' },
  { key: 'building-types', label: 'Gebäude', single: 'Gebäude' },
  { key: 'trainings', label: 'Ausbildungen', single: 'Ausbildung' },
]

export { ORG_LABEL }
export const ORGS = Object.keys(ORG_LABEL) as Org[]

export interface VehicleData extends ContentData {
  name: string
  shortName: string
  org: Org
  minCrew?: number
  maxCrew?: number
  radioCode: string
  speedFactor?: number
  cost?: number
  allowedBuildings: string[]
  requiredTrainings: { key: string; count?: number }[]
  capabilities: Capabilities
  icon: string
}

export interface EquipmentData extends ContentData {
  name: string
  shortName: string
  kind: EquipmentType['kind']
  cost?: number
  size?: number
  carriers: string[]
  allowedBuildings: string[]
  minCrew?: number
  requiredTrainings: { key: string; count?: number }[]
  capabilities: Capabilities
}

export interface ExtensionData {
  key: string
  name: string
  cost?: number
  slots?: number
  beds?: number
  cells?: number
  personnel?: number
  classrooms?: number
  departments?: string[]
  minutes?: number
  minBeds?: number
  requires?: string[]
  bonus?: number
  perBuildings?: number
  unlocks?: string[]
  bays?: Bay[]
  storage?: number
  countsAs?: string
  teaches?: string
  controlCenter?: boolean
  atBuild?: boolean
  helipad?: boolean
  series?: string
  extraRadius?: number
  extraMissions?: number
  flexible?: boolean
  refitPlaces?: number
  care?: 'HOSES' | 'BREATHING'
  clinic?: ClinicPart
  control?: Partial<ControlGear>
  specialization?: string
  staff?: number
  trained?: { key: string; count?: number }[]
}

export interface BuildingData extends ContentData {
  name: string
  org: Org
  cost?: number
  baseSlots?: number
  icon: string
  capacity: {
    owner?: 'PLAYER' | 'ALLIANCE' | 'BOTH'
    minBuildings?: number
    firstStation?: boolean
    firstCost?: number
    startEquipment?: string[]
    needs?: string
    terrain?: Terrain
    clinic?: ClinicPart
    beds?: number
    helipad?: boolean
    cells?: number
    personnel?: number
    classrooms?: number
    seats?: number
    departments?: string[]
    bonus?: number
    volunteerOption?: boolean
    freeStaff?: boolean
    maxPerPlayer?: number
    controlCenter?: boolean
    startAreas?: { key: string; name: string; text?: string; extension?: string; vehicles?: string[] }[]
    buildMinutes?: number
    levels?: { max?: number; cost?: number; minutes?: number; personnel?: number }
    staff?: { count?: number; trainings: string[] }[]
  }
  extensions: ExtensionData[]
}

export interface TrainingData extends ContentData {
  name: string
  org: Org
  durationMinutes?: number
  cost?: number
  school: string
  /** Weitere Schulen, die den Lehrgang anbieten. */
  alsoAt?: string[]
  description: string
  /** Schlüssel der Lehrgänge, die man vorher braucht. */
  requires?: string[]
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

export const clone = <T>(value: T): T => JSON.parse(JSON.stringify(value)) as T

/** Gleicher Inhalt ergibt gleichen Text, unabhängig von der Reihenfolge der Felder. */
export function stable(value: unknown): string {
  return JSON.stringify(value, (_, v: unknown) =>
    isRecord(v) ? Object.fromEntries(Object.entries(v).sort(([a], [b]) => a.localeCompare(b))) : v) ?? ''
}

/** Zerlegt den Rest nach /admin/inhalte/ in Art und Schlüssel (`neu` für neue Einträge). */
export function parseRoute(id: string | undefined): { kind: ContentKind; entry?: string } {
  const [kind, entry] = (id ?? '').split('/')
  const known = KINDS.find((k) => k.key === kind)
  return known ? { kind: known.key, entry: entry || undefined } : { kind: 'mission-templates' }
}

export const titleOf = (data: ContentData): string => String(data.keyword ?? data.name ?? data.key)

export interface Filter {
  q: string
  org: '' | Org
  state: '' | 'active' | 'inactive'
}

export function filterItems(items: ContentItem[], filter: Filter): ContentItem[] {
  const q = filter.q.trim().toLowerCase()
  return items.filter((item) =>
    (!q || `${item.key} ${titleOf(item.data)}`.toLowerCase().includes(q))
    && (!filter.org || item.data.org === filter.org)
    && (!filter.state || item.active === (filter.state === 'active')))
}

export interface ImportRow {
  data: ContentData
  status: 'new' | 'changed' | 'same'
}

export function compareImport(items: ContentItem[], incoming: ContentData[]): ImportRow[] {
  const known = new Map(items.map((i) => [i.key, stable(i.data)]))
  return incoming.map((data) => {
    const old = known.get(data.key)
    return { data, status: old === undefined ? 'new' : old === stable(data) ? 'same' : 'changed' }
  })
}

function parseJson(text: string): { value: unknown } | { error: string } {
  try {
    return { value: JSON.parse(text) as unknown }
  } catch (e) {
    const message = e instanceof Error ? e.message : ''
    const at = /position (\d+)/.exec(message)
    const lines = at ? text.slice(0, Number(at[1])).split('\n') : undefined
    const place = lines ? ` in Zeile ${lines.length}, Spalte ${lines.at(-1)!.length + 1}` : ''
    return { error: `Ungültiges JSON${place}. Prüfe Kommas, Klammern und Anführungszeichen.` }
  }
}

/** Liest eine Exportdatei: eine Liste von Einträgen mit eindeutigem Schlüssel. */
export function parseImport(text: string): { items: ContentData[] } | { error: string } {
  const parsed = parseJson(text)
  if ('error' in parsed) return parsed
  const list = parsed.value
  if (!Array.isArray(list) || !list.length) return { error: 'Die Datei muss eine Liste mit Einträgen enthalten.' }
  if (!list.every((e) => isRecord(e) && typeof e.key === 'string' && e.key)) {
    return { error: 'Jeder Eintrag braucht einen Schlüssel („key“).' }
  }
  const items = list as ContentData[]
  const keys = items.map((i) => i.key)
  const double = keys.find((k, i) => keys.indexOf(k) !== i)
  return double ? { error: `Der Schlüssel ${double} kommt doppelt vor.` } : { items }
}

/** Felder, die die Formulare als Liste oder Objekt erwarten. */
const SHAPES: Record<ContentKind, { lists: string[]; objects: string[] }> = {
  'mission-templates': { lists: ['requirements', 'locationTypes', 'escalations', 'reinforcements'], objects: ['unlock', 'patients', 'prisoners', 'call'] },
  'vehicle-types': { lists: ['allowedBuildings', 'requiredTrainings'], objects: ['capabilities'] },
  'equipment-types': { lists: ['allowedBuildings', 'carriers', 'requiredTrainings'], objects: ['capabilities'] },
  'building-types': { lists: ['extensions'], objects: ['capacity'] },
  trainings: { lists: [], objects: [] },
}

/** Liest einen Eintrag aus der JSON-Ansicht. */
export function parseEntry(kind: ContentKind, text: string): { data: ContentData } | { error: string } {
  const parsed = parseJson(text)
  if ('error' in parsed) return parsed
  const value = parsed.value
  if (!isRecord(value)) return { error: 'Erwartet wird ein JSON-Objekt in geschweiften Klammern.' }
  if (typeof value.key !== 'string') return { error: 'Das Feld „key“ fehlt oder ist kein Text.' }
  const list = SHAPES[kind].lists.find((f) => f in value && !Array.isArray(value[f]))
  if (list) return { error: `Das Feld „${list}“ muss eine Liste sein.` }
  const object = SHAPES[kind].objects.find((f) => f in value && !isRecord(value[f]))
  if (object) return { error: `Das Feld „${object}“ muss ein Objekt sein.` }
  return { data: value as ContentData }
}

/** Kopie mit den Feldern, die die Formulare voraussetzen. Alle übrigen Felder bleiben unverändert. */
export function prepare(kind: ContentKind, source: ContentData): ContentData {
  const data = clone(source)
  const defaults: Record<ContentKind, Record<string, unknown>> = {
    'mission-templates': { requirements: [], locationTypes: ['ADDRESS'], unlock: {} },
    'vehicle-types': { allowedBuildings: [], requiredTrainings: [], capabilities: {} },
    'equipment-types': { allowedBuildings: [], carriers: [], requiredTrainings: [], capabilities: {} },
    'building-types': { capacity: {}, extensions: [] },
    trainings: {},
  }
  for (const [field, value] of Object.entries(defaults[kind])) data[field] ??= value
  return data
}

export function emptyData(kind: ContentKind): ContentData {
  const fields: Record<ContentKind, Record<string, unknown>> = {
    'mission-templates': { keyword: '', org: 'fire', description: '', durationSeconds: 120, credits: 500, weight: 10 },
    'vehicle-types': {
      name: '', shortName: '', org: 'fire', minCrew: 1, maxCrew: 2, radioCode: '', speedFactor: 1, cost: 10000, icon: 'truck',
    },
    'equipment-types': { name: '', shortName: '', kind: 'TRAILER', cost: 5000 },
    'building-types': { name: '', org: 'fire', cost: 50000, baseSlots: 2, icon: 'station-fire' },
    trainings: { name: '', org: 'fire', durationMinutes: 60, cost: 1000, school: '', description: '' },
  }
  return prepare(kind, { key: '', ...fields[kind] })
}

export function freeKey(base: string, taken: string[]): string {
  let key = `${base}-kopie`
  for (let n = 2; taken.includes(key); n++) key = `${base}-kopie-${n}`
  return key
}

/** Meldung zum Schlüssel eines neuen Eintrags. `neu` ist für die Adresse vergeben. */
export function keyProblem(key: string, taken: string[]): string | undefined {
  if (!/^[a-z0-9-]+$/.test(key)) return 'Erlaubt sind Kleinbuchstaben, Ziffern und Bindestriche.'
  if (key === 'neu') return '„neu“ ist als Schlüssel nicht möglich.'
  return taken.includes(key) ? 'Diesen Schlüssel gibt es schon.' : undefined
}
