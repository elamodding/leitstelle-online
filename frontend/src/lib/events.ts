import { formatNumber } from './format'
import type { GameEvent, PlayerEvent } from './types'

export const canClaim = (e: PlayerEvent) => e.event.goal > 0 && !e.claimed && e.missions >= e.event.goal

/** Was ein Event bewirkt, in kurzen Sätzen. */
export function eventEffects(event: GameEvent): string[] {
  return [
    event.creditsPercent > 0 && `+${event.creditsPercent} % Credits für Einsätze`,
    event.discountPercent > 0 && `${event.discountPercent} % Rabatt auf Gebäude und Fahrzeuge`,
    event.ratePercent > 0 && `${event.ratePercent} % mehr Einsätze${event.area ? ' für Wachen im betroffenen Gebiet' : ''}`,
    event.templates.length > 0 && `Besondere Einsätze${event.area ? ' im betroffenen Gebiet' : ''}`,
    event.goal > 0 && `${formatNumber(event.rewardCredits)} Credits Belohnung für ${formatNumber(event.goal)} abgeschlossene Einsätze`,
  ].filter((text) => text !== false)
}
