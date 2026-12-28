import { formatStamp } from './dates'
import type { PageKey } from './pages'
import type { AuditEntry } from './types'

export interface Change {
  key: string
  before?: string
  after?: string
}

const MAX_LENGTH = 160

/** Namen der häufigsten Felder. Was hier fehlt, steht im Audit-Log unter seinem Namen in den Daten. */
const FIELD: Record<string, string> = {
  name: 'Name', title: 'Titel', text: 'Text', description: 'Beschreibung', count: 'Anzahl', credits: 'Credits', reason: 'Grund', state: 'Status', labels: 'Etiketten', priority: 'Dringlichkeit', category: 'Art',
  parent: 'Sammelticket', color: 'Farbe', icon: 'Symbol', image: 'Bild', points: 'Punkte', reward: 'Belohnung', rewards: 'Belohnungen', role: 'Rang', at: 'Zeitpunkt', startAt: 'Beginn', endAt: 'Ende', until: 'Bis', untilAt: 'Bis', from: 'Von', to: 'Bis',
  days: 'Tage', hours: 'Stunden', hour: 'Stunde', minutes: 'Minuten', seconds: 'Sekunden', bytes: 'Bytes', size: 'Größe', server: 'Server', domains: 'Adressen', address: 'Adresse', shown: 'Sichtbar', open: 'Geöffnet', enabled: 'Eingeschaltet', active: 'Aktiv', on: 'An',
  lat: 'Breite', lon: 'Länge', place: 'Ort', position: 'Position', point: 'Punkt', staging: 'Bereitstellungsraum', stagingId: 'Bereitstellungsraum', audience: 'Empfänger', audienceId: 'Empfänger Nr.', template: 'Vorlage', bonus: 'Bonus', scale: 'Ausmaß', special: 'Besonderheit',
  asCall: 'Als Notruf', activeOnly: 'Nur aktive Spieler', notice: 'Hinweis', user: 'Spieler', userId: 'Spieler Nr.', player: 'Spieler', players: 'Spieler', author: 'Verfasser', sender: 'Absender', kind: 'Art', type: 'Art', typeId: 'Typ', link: 'Link', links: 'Links', file: 'Datei', id: 'Nummer',
  level: 'Stufe', levels: 'Stufen', stages: 'Stufen', goal: 'Ziel', target: 'Zielwert', received: 'Eingegangen', asOf: 'Stand vom', page: 'Seite', questions: 'Fragen', question: 'Frage', quests: 'Missionen', booster: 'Booster', boosters: 'Booster', plans: 'Lehrgänge', price: 'Preis', seats: 'Plätze',
  training: 'Ausbildung', trainings: 'Ausbildungen', department: 'Fachrichtung', needsDoctor: 'Braucht Notarzt', needsTransport: 'Braucht Transport', email: 'E-Mail', bannedUntil: 'Gesperrt bis', mutedUntil: 'Stumm bis', rankPoints: 'Rangpunkte', social: 'Social-Media-Account', notes: 'Notizen',
  roles: 'Rollen', rights: 'Rechte', permissions: 'Rechte', channel: 'Kanal', roleText: 'Text zur Rolle', leaveText: 'Text beim Verlassen', dmText: 'Text der Direktnachricht', ads: 'Werbung', welcome: 'Begrüßung', join: 'Beitritt', leave: 'Verlassen', rules: 'Regeln', filter: 'Filter', words: 'Wörter',
  tickets: 'Tickets', news: 'Neuigkeiten', events: 'Events', announce: 'Ankündigen', host: 'Server', port: 'Port', model: 'Modell', update: 'Update', version: 'Version', movedTo: 'Verschoben nach', decoration: 'Deko', falling: 'Animation', factor: 'Faktor', scope: 'Für', devices: 'Geräte',
  vehicles: 'Fahrzeuge', side: 'Seite', lights: 'Lichter', horns: 'Hörner', sounds: 'Töne', volume: 'Lautstärke', video: 'Video', theme: 'Thema', used: 'Verwendet', password: 'Passwort', read: 'Gelesen', action: 'Aktion', amount: 'Betrag', treasury: 'Kasse', taxPercent: 'Abgabe in %', tag: 'Kürzel',
  createdAt: 'Angelegt', updatedAt: 'Geändert', publishedAt: 'Veröffentlicht', imprint: 'Impressum', privacy: 'Datenschutz', imprintOpen: 'Impressum veröffentlicht', privacyOpen: 'Datenschutzerklärung veröffentlicht', changed: 'Geänderte Angaben', ways: 'Zahlungswege', url: 'Adresse', pinned: 'Angeheftet',
}
/** Feste Werte, die sonst in Großbuchstaben dastünden. */
const VALUE: Record<string, string> = {
  OPEN: 'offen', IN_PROGRESS: 'in Bearbeitung', WAITING: 'wartet auf den Spieler', DONE: 'erledigt', CLOSED: 'geschlossen', LOW: 'niedrig', NORMAL: 'normal', HIGH: 'hoch', URGENT: 'dringend',
  PLAYER: 'ein Spieler', ALLIANCE: 'ein Verbund', GLOBAL: 'alle Spieler', ADMIN: 'vom Team', AUTO: 'automatisch', INFO: 'Hinweis', CREDITS: 'Credits', MESSAGE: 'Nachricht', MISSIONS: 'Einsätze beenden', TRAINING: 'Ausbildung',
}
/** „goal.title“ → „Ziel › Titel“ */
export const fieldName = (key: string) => key.split('.').map((part) => FIELD[part] ?? part).join(' › ')

const STAMP = /^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?Z$/
/** Werte, wie man sie liest: Zeitpunkte als Datum, Ja und Nein, Listen und Felder ohne Klammern. */
function plain(value: unknown): string {
  if (value === null || value === undefined || value === '') return 'leer'
  if (typeof value === 'boolean') return value ? 'ja' : 'nein'
  if (Array.isArray(value)) return value.length ? value.map(plain).join(value.every(isRecord) ? ' | ' : ', ') : 'keine'
  if (isRecord(value)) return Object.entries(value).map(([key, inner]) => `${fieldName(key)}: ${plain(inner)}`).join(', ') || 'keine'
  return typeof value === 'string' ? (STAMP.test(value) ? formatStamp(value) : VALUE[value] ?? value) : String(value)
}

/** Kam ein Text neu dazu oder fiel weg, gibt es keine Stelle zum Vergleichen, dann darf er länger sein. */
const MAX_ALONE = 1000

function show(value: unknown, most = MAX_LENGTH): string | undefined {
  if (value === undefined || value === null) return undefined
  const text = plain(value)
  return text.length > most ? `${text.slice(0, most)} …` : text
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value)

/** Listen mit Einträgen vergleicht das Audit-Log Eintrag für Eintrag, sonst verschwände eine Änderung weit hinten in der Kürzung. */
const fieldsOf = (value: unknown): Record<string, unknown> | undefined =>
  isRecord(value) ? value : Array.isArray(value) && value.every(isRecord) ? Object.fromEntries(value.map((entry, i) => [i + 1, entry])) : undefined

/** Zwei lange Texte erst kurz vor der Stelle zeigen, an der sie sich unterscheiden. */
function showBoth(from: unknown, to: unknown): Pick<Change, 'before' | 'after'> {
  if (from === undefined || from === null || to === undefined || to === null) {
    const most = typeof (from ?? to) === 'string' ? MAX_ALONE : MAX_LENGTH
    return { before: show(from, most), after: show(to, most) }
  }
  if (typeof from !== 'string' || typeof to !== 'string' || Math.max(from.length, to.length) <= MAX_LENGTH) return { before: show(from), after: show(to) }
  let same = 0
  while (same < Math.min(from.length, to.length) && from[same] === to[same]) same++
  const start = same > 40 ? same - 40 : 0
  // Reicht die letzte Abweichung weiter, zählt sie mit: Sonst bliebe zum Beispiel eine geänderte IBAN unter dem ersten Unterschied verborgen.
  let tail = 0
  while (tail < Math.min(from.length, to.length) - same && from[from.length - 1 - tail] === to[to.length - 1 - tail]) tail++
  const part = (text: string) => show(`${start ? '… ' : ''}${text.slice(start)}`, Math.max(MAX_LENGTH, Math.min(MAX_ALONE, text.length - tail - start + 40)))
  return { before: part(from), after: part(to) }
}

/** Unterschiede zwischen Vorher und Nachher, Feld für Feld. Unveränderte Felder entfallen. */
export function changesOf(entry: Pick<AuditEntry, 'before' | 'after'>): Change[] {
  const { before, after } = entry
  if (!isRecord(before ?? {}) || !isRecord(after ?? {})) {
    return [{ key: 'Wert', before: show(before), after: show(after) }]
  }
  const old = (before ?? {}) as Record<string, unknown>
  const next = (after ?? {}) as Record<string, unknown>
  return [...new Set([...Object.keys(old), ...Object.keys(next)])].flatMap((key) => {
    const [from, to] = [old[key], next[key]]
    if (JSON.stringify(from) === JSON.stringify(to)) return []
    // Bei einem Objekt zählt nur, was sich darin unterscheidet. Kommt es neu dazu oder fällt es weg, stehen alle Felder da.
    const [left, right] = [fieldsOf(from ?? {}), fieldsOf(to ?? {})]
    const inner = left && right ? changesOf({ before: left, after: right }) : []
    return inner.length ? inner.map((c) => ({ ...c, key: `${key}.${c.key}` })) : [{ key, ...showBoth(from, to) }]
  })
}

/** Wozu ein Eintrag gehört, wie die Schlüssel in AuditService.Target. */
export const TARGET_LABEL: Record<string, string> = {
  player: 'Spieler', players: 'Alle Spieler', alliance: 'Verbünde', ticket: 'Tickets', mission: 'Einsätze', content: 'Spielinhalte', texts: 'Texte', callsigns: 'Funkrufnamen', icon: 'Symbole', video: 'Video-Fenster',
  settings: 'Einstellungen', ranks: 'Ränge', event: 'Events', holiday: 'Feiertage', reward: 'Belohnungen', quests: 'Missionen', medals: 'Auszeichnungen', milestones: 'Meilensteine', creator: 'Creator-Codes',
  announcement: 'Ankündigungen', popup: 'Pop-ups', news: 'Neuigkeiten', newsletter: 'Newsletter', forum: 'Forum', wiki: 'Wiki', donation: 'Spendenseite', legal: 'Impressum und Datenschutz', bulk: 'Massenaktionen', deployment: 'Großlagen', staging: 'Bereitstellungsräume', 'global-school': 'Globale Schulen',
  ip: 'IP-Sperren', role: 'Team und Rechte', system: 'System und Server',
}
const PAGE_OF: Record<string, PageKey> = { player: 'spieler', alliance: 'verbuende', ticket: 'tickets' }
/** Die Akte zum Eintrag, falls es eine gibt. */
export function targetPage(entry: AuditEntry): { page: PageKey; id: string } | undefined {
  const page = entry.targetType && PAGE_OF[entry.targetType]
  return page && entry.targetId ? { page, id: entry.targetId } : undefined
}
