/** Lautstärken in Prozent, nur auf diesem Gerät. */
export type Channel = 'master' | 'missions' | 'ring' | 'call' | 'voice' | 'ambience' | 'phone' | 'horn' | 'chat' | 'effects'

export const CHANNELS: { key: Channel; label: string; hint?: string }[] = [
  { key: 'master', label: 'Gesamt', hint: 'Wirkt auf alles zusammen.' },
  { key: 'missions', label: 'Neue Einsätze' },
  { key: 'ring', label: 'Telefon bei Notrufen' },
  { key: 'call', label: 'Tonruf bei Sprechwünschen' },
  { key: 'voice', label: 'Stimmen im Funk' },
  { key: 'ambience', label: 'Hintergrund im Funk' },
  { key: 'phone', label: 'Stimmen am Telefon', hint: 'Anrufer beim Notruf und Besatzungen im Einzelruf.' },
  { key: 'horn', label: 'Martinshörner auf der Karte' },
  { key: 'chat', label: 'Chatnachrichten' },
  { key: 'effects', label: 'Alarmieren und Einsatzende', hint: 'Nur zu hören, wenn dein Soundpack dafür einen Ton hat.' },
]
export const MAX_VOLUME = 150

const clean = (value: unknown) => (typeof value === 'number' && Number.isFinite(value) ? Math.min(MAX_VOLUME, Math.max(0, Math.round(value))) : 100)

/** Unbekanntes und Kaputtes zählt als 100 %. */
export function readVolumes(text: string | null): Record<Channel, number> {
  let saved: Partial<Record<Channel, unknown>> = {}
  try {
    saved = (JSON.parse(text ?? '{}') as typeof saved | null) ?? {}
  } catch { /* dann bleibt alles auf 100 % */ }
  return Object.fromEntries(CHANNELS.map(({ key }) => [key, clean(saved[key])])) as Record<Channel, number>
}

/** Das Ohr hört nicht gleichmäßig: Halbe Lautstärke klingt erst bei einem Viertel der Leistung nach der Hälfte. */
export const gainOf = (percent: number) => (percent / 100) ** 2
