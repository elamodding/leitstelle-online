import { scaled } from './imaging'
import type { TicketCategory, TicketPriority, TicketState } from './types'

export const CATEGORY_LABEL: Record<TicketCategory, string> = {
  QUESTION: 'Frage', BUG: 'Fehler im Spiel', ACCOUNT: 'Mein Konto', PLAYER: 'Problem mit Mitspielern', IDEA: 'Vorschlag',
}
export const TICKET_STATE_LABEL: Record<TicketState, string> = {
  OPEN: 'Offen', IN_PROGRESS: 'In Bearbeitung', WAITING: 'Wartet auf Spieler', DONE: 'Erledigt',
}
export const PRIORITY_LABEL: Record<TicketPriority, string> = { URGENT: 'Dringend', HIGH: 'Hoch', NORMAL: 'Normal', LOW: 'Niedrig' }

/** So sagt es das Spiel dem Spieler selbst. */
export const playerState = (state: TicketState) => state === 'WAITING' ? 'Wartet auf deine Antwort' : TICKET_STATE_LABEL[state]

/** Größe, auf die der Server höchstens verkleinert. */
const SIDE = 1920

/** Verkleinert ein Bild vor dem Hochladen und macht ein JPEG daraus, denn Bildschirmfotos sind als PNG oft viel zu groß. */
export async function shrinkPicture(file: Blob): Promise<Blob> {
  const bitmap = await createImageBitmap(file)
  const canvas = scaled(bitmap, bitmap.width, bitmap.height, { width: SIDE, height: SIDE })
  bitmap.close()
  const context = canvas.getContext('2d')!
  // Durchsichtige Stellen würden im JPEG schwarz.
  context.globalCompositeOperation = 'destination-over'
  context.fillStyle = '#fff'
  context.fillRect(0, 0, canvas.width, canvas.height)
  return new Promise((resolve, reject) => canvas.toBlob((blob) => blob ? resolve(blob) : reject(new Error('Kein Bild')), 'image/jpeg', 0.9))
}

/** Setzt in eine Antwortvorlage ein, was zum Ticket gehört. */
export const fillTemplate = (text: string, ticket: { id: number; player: string; subject: string }) =>
  text.replace(/\{(spieler|nummer|betreff)\}/g, (_, key) => key === 'spieler' ? ticket.player : key === 'nummer' ? String(ticket.id) : ticket.subject)

/** Was der Browser über Gerät und Fenster verrät. Hilft dem Team, einen Fehler nachzustellen. */
export function techData(version: string | undefined, graphics: string): Record<string, string> {
  const data: Record<string, string | undefined> = {
    Spielversion: version,
    Browser: navigator.userAgent.slice(0, 200),
    Fenster: `${innerWidth} × ${innerHeight}`,
    Bildschirm: `${screen.width} × ${screen.height}, Faktor ${Math.round(devicePixelRatio * 100) / 100}`,
    Grafik: graphics,
    Bedienung: matchMedia('(pointer: coarse)').matches ? 'Finger' : 'Maus',
    Sprache: navigator.language,
    Prozessorkerne: navigator.hardwareConcurrency ? String(navigator.hardwareConcurrency) : undefined,
    Zeitzone: Intl.DateTimeFormat().resolvedOptions().timeZone,
  }
  return Object.fromEntries(Object.entries(data).filter((e): e is [string, string] => !!e[1]))
}
