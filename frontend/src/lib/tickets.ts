import type { TicketCategory, TicketState } from './types'

export const CATEGORY_LABEL: Record<TicketCategory, string> = {
  QUESTION: 'Frage', BUG: 'Fehler im Spiel', ACCOUNT: 'Mein Konto', PLAYER: 'Problem mit Mitspielern', IDEA: 'Vorschlag',
}
export const TICKET_STATE_LABEL: Record<TicketState, string> = {
  OPEN: 'Offen', IN_PROGRESS: 'In Bearbeitung', DONE: 'Erledigt',
}
