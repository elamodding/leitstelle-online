import type { EventTheme } from '@/lib/types'
import type { LoginKind, MeasureRequest, Suspicion } from './types'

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
  REGISTER: 'Registrierung', LOGIN: 'Anmeldung', FAILED: 'Fehlversuch', ADMIN: 'Admin-Bereich', RESET: 'Neues Passwort',
}
/** Zeitgesteuerte Aufgaben des Servers. */
export const JOB_LABEL: Record<string, string> = {
  'mission.generate': 'Neue Einsätze erzeugen', 'mission.expire': 'Einsätze verfallen lassen', 'mission.finish': 'Einsätze abschließen',
  'mission.booster': 'Booster auf Einsätze anwenden', 'mission.escalate': 'Einsätze eskalieren', 'mission.reinforce': 'Kräfte nachfordern', 'vehicle.arrive': 'Fahrzeuge treffen ein',
  'vehicle.return': 'Fahrzeuge kehren zurück', 'person.treated': 'Behandlung abschließen', 'person.handover': 'Übergabe am Zielort',
  'person.leave': 'Belegte Plätze freigeben', 'course.finish': 'Lehrgänge abschließen', 'deployment.start': 'Admin-Einsätze starten',
  'deployment.item': 'Admin-Einsätze verteilen', 'admin.bulk': 'Massenaktionen und Nachrichten', 'world.refresh': 'Events und Ankündigungen umschalten',
  'system.maintenance': 'Wartung beginnen', 'building.construction': 'Bauarbeiten abschließen', 'station.duty': 'Dienste der Ehrenamtlichen',
  'campaign.step': 'Personalwerbung', 'staff.salary': 'Gehälter abbuchen', 'mission.situation': 'Lagemeldungen',
  'vehicle.next': 'Fahrzeuge fahren weiter', 'vehicle.duty': 'Dienstzeiten wechseln', 'vehicle.doctor': 'Notarzt abholen', 'vehicle.escorted': 'Begleitung beenden',
  'vehicle.notReady': 'Fahrzeuge ohne genug Kräfte abmelden', 'vehicle.readyAgain': 'Fahrzeuge wieder anmelden', 'vehicle.crewReport': 'Rückmeldungen der Fahrzeuge',
  'mission.dispatch': 'Disponenten arbeiten', 'mission.crewcall': 'Einzelrufe', 'mission.crewcall.end': 'Einzelrufe beenden', 'mission.phase': 'Nächster Abschnitt im Einsatz', 'mission.chase': 'Verfolgungsfahrten',
  'mission.pace': 'Tempo der Einsätze anpassen', 'person.worsen': 'Zustand Wartender verschlechtern', 'person.depart': 'Transporte losschicken', 'course.open': 'Lehrgänge beginnen',
  'campaign.booster': 'Booster auf Werbung anwenden', 'construction.booster': 'Booster auf Bauten anwenden', 'checkpoint.find': 'Funde an Kontrollstellen',
  'patrol.sight': 'Beobachtungen auf Streife', 'radio.talk': 'Funkgespräche', 'alliance.date': 'An Termine erinnern', 'alliance.event': 'Verbandsevents',
  'staging.open': 'Bereitstellungsräume öffnen', 'staging.close': 'Bereitstellungsräume schließen',
  'staging.engage': 'Aus dem Bereitstellungsraum anrücken', 'staging.follow': 'Weitere Kräfte aus dem Bereitstellungsraum', 'mission.board': 'Lagetafel', 'mission.task': 'Aufgaben der Lagetafel ablaufen lassen',
  'plan.start': 'Geplante Einsätze starten', 'relief.start': 'Ablösungen losschicken', 'treatment.clear': 'Behandlungsplätze abbauen', 'refit.finish': 'Umrüstungen abschließen', 'vehicle.booster': 'Booster auf Fahrten anwenden',
  'alliance.goal': 'Wochenziele der Verbünde', 'alliance.grant': 'Ungenutzte Zuschüsse der Verbünde zurückholen',
}
