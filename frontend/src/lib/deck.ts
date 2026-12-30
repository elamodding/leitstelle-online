import { shallowRef } from 'vue'

/** Dateiname des Plugins, den der Server zum Herunterladen anbietet. Er steht auch in `streamdeck/scripts/pack.mjs` und `build-release.sh`. */
export const PLUGIN_FILE = '/streamdeck/leitstelle-live.streamDeckPlugin'

export interface DeckDevice {
  id: number
  name: string
  createdAt: string
  lastUsedAt: string
}
export interface DeckState {
  available: boolean
  devices: DeckDevice[]
}
export interface DeckCode {
  code: string
  expiresAt: string
}
/** Was dieses Fenster gerade zeigt. Daraus zeichnet das Plugin seine Tasten. */
export interface DeckView {
  /** So viele Millisekunden ist das Fenster schon unbenutzt. */
  idle: number
  mission?: number
  keyword?: string
  selected: number
  missing: number
  open: number
  lacking: number
  muted: boolean
  volume: number
}

/** Das offene Einsatzfenster. Es trägt sich selbst ein, damit das Stream Deck dasselbe auslöst wie seine Knöpfe. */
export interface MissionDesk {
  readonly selected: number
  readonly missing: number
  suitable(): void
  preset(id: number): void
  alarm(next: boolean): void
  share(): void
  recall(): void
}
export const missionDesk = shallowRef<MissionDesk>()

/** Kennung dieses Fensters, nur für die Zuordnung der Tasten. */
export const deckTab = Array.from(crypto.getRandomValues(new Uint8Array(12)), (b) => b.toString(16).padStart(2, '0')).join('')

/** Vier und vier Zeichen lassen sich leichter abtippen. */
export const spellCode = (code: string) => code.replace(/(.{4})(?=.)/g, '$1 ')
