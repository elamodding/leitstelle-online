import type { EventTheme } from '@/lib/types'
import type { LoginKind, MeasureRequest, PlayerLevel, Suspicion } from './types'

export const LEVEL_LABEL: Record<PlayerLevel, string> = {
  BEGINNER: 'Einsteiger (bis 2 Wachen)', ADVANCED: 'Fortgeschritten (3 bis 9 Wachen)', EXPERT: 'Profis (ab 10 Wachen)',
}
export const THEME_LABEL: Record<EventTheme, string> = {
  NONE: 'Keine', WINTER: 'Winter', NEW_YEAR: 'Neujahr', CARNIVAL: 'Karneval', EASTER: 'Ostern', SUMMER: 'Sommer',
  AUTUMN: 'Herbst', HALLOWEEN: 'Halloween', STORM: 'Unwetter',
}
export const MEASURE_LABEL: Record<MeasureRequest['measure'], string> = {
  NONE: 'Keine Maßnahme', WARN: 'Verwarnen', MUTE: 'Stummschalten', BAN: 'Sperren',
}
export const SUSPICION_LABEL: Record<Suspicion['kind'], string> = {
  FAST: 'Alarmiert auffällig schnell', REGULAR: 'Alarmiert auffällig gleichmäßig', SERIES: 'Anfragen im Takt',
  NONSTOP: 'Spielt ohne Pause', SHARED_IP: 'Gemeinsame Adresse im Verbund', DONATIONS: 'Auffällige Spenden',
}
export const LOGIN_LABEL: Record<LoginKind, string> = {
  REGISTER: 'Registrierung', LOGIN: 'Anmeldung', FAILED: 'Fehlversuch', ADMIN: 'Admin-Bereich',
}
/** Zeitgesteuerte Aufgaben des Servers. */
export const JOB_LABEL: Record<string, string> = {
  'mission.generate': 'Neue Einsätze erzeugen', 'mission.expire': 'Einsätze verfallen lassen', 'mission.finish': 'Einsätze abschließen',
  'mission.escalate': 'Einsätze eskalieren', 'mission.reinforce': 'Kräfte nachfordern', 'vehicle.arrive': 'Fahrzeuge treffen ein',
  'vehicle.return': 'Fahrzeuge kehren zurück', 'person.treated': 'Behandlung abschließen', 'person.handover': 'Übergabe am Zielort',
  'person.leave': 'Belegte Plätze freigeben', 'course.finish': 'Lehrgänge abschließen', 'deployment.start': 'Admin-Einsätze starten',
  'deployment.item': 'Admin-Einsätze verteilen', 'admin.bulk': 'Massenaktionen und Nachrichten', 'world.refresh': 'Events und Ankündigungen umschalten',
  'system.maintenance': 'Wartung beginnen', 'building.construction': 'Bauarbeiten abschließen', 'station.duty': 'Dienste der Ehrenamtlichen',
  'campaign.step': 'Personalwerbung', 'staff.salary': 'Gehälter abbuchen', 'mission.situation': 'Lagemeldungen',
  'vehicle.next': 'Fahrzeuge fahren weiter',
}
