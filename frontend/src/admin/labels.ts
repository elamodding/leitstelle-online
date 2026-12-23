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
