import { questText } from '@/lib/quests'
import type { Gift, HolidayKey } from '@/lib/types'
import type { QuestTrack } from './types'

const whole = (value: unknown, min: number, max: number) => typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max
const MAX_CREDITS = 100_000_000
const giftFits = (gift: Gift) => typeof gift.factor === 'number' && gift.factor >= 1.1 && gift.factor <= 10 && whole(gift.minutes, 1, 10_080)

/** Erster Fehler in den Missionen eines Zeitraums. Der Browser prüft nur Felder, die gerade zu sehen sind. */
export function trackProblem(track: QuestTrack, holiday?: HolidayKey): string | undefined {
  if (!whole(track.count, 1, 20)) return 'Jeder Spieler bekommt 1 bis 20 Missionen.'
  if (!whole(track.bonus.credits, 0, MAX_CREDITS)) return 'Beim Bonus fehlen die Credits, 0 ist erlaubt.'
  if (!track.bonus.boosters.every(giftFits)) return 'Bei einem Booster im Bonus fehlen Stärke oder Dauer.'
  for (const quest of track.quests) {
    if (!whole(quest.target, 1, 1_000_000_000)) return 'Bei einer Mission fehlt die Anzahl.'
    const name = `„${questText(quest, holiday)}“`
    if (!whole(quest.credits, 0, MAX_CREDITS)) return `Bei ${name} fehlen die Credits, 0 ist erlaubt.`
    if (!quest.boosters.every(giftFits)) return `Bei ${name} fehlen Stärke oder Dauer eines Boosters.`
    if (!quest.credits && !quest.boosters.length) return `${name} hat noch keine Belohnung.`
  }
}
