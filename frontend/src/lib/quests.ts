import { formatNumber } from './format'
import { LOOKS } from './holidays'
import { claimText, giftText } from './rewards'
import type { HolidayKey, Quest, QuestBonus, QuestMetric, QuestPeriod, QuestRound } from './types'

export const PERIOD_NAME: Record<QuestPeriod, string> = { DAY: 'Heute', WEEK: 'Diese Woche', MONTH: 'Dieser Monat', HOLIDAY: 'Feiertag' }
export const roundName = (r: QuestRound) => (r.holiday ? LOOKS[r.holiday].name : PERIOD_NAME[r.period])

/** Für die Auswahl im Admin-Panel. */
export const METRIC_NAME: Record<QuestMetric, string> = {
  MISSIONS: 'Einsätze abschließen',
  ARRIVALS: 'Fahrzeuge am Einsatzort',
  EARNED: 'Credits mit Einsätzen verdienen',
  BIG: 'Einsätze mit mindestens vier eigenen Fahrzeugen',
  PERSONS: 'Personen in Einsätzen versorgen',
  CALLS: 'Notrufe richtig einstufen',
  HELPED: 'Bei Einsätzen anderer helfen',
  SHARED: 'Freigegebene eigene Einsätze abschließen',
  MAJORS: 'Großlagen abschließen',
  DAYS: 'Tage mit einem Einsatz',
  RECRUITED: 'Leute durch Personalwerbung',
  TRAINED: 'Leute mit abgeschlossenem Lehrgang',
  VEHICLES: 'Fahrzeuge kaufen',
  BUILT: 'Bauarbeiten abschließen',
  DAILIES: 'Tägliche Missionen abholen',
  WEEKLIES: 'Wöchentliche Missionen abholen',
  CATCH: 'Figuren anklicken',
}

const ORG_MISSIONS: Record<string, [string, string]> = {
  fire: ['Einsatz der Feuerwehr', 'Einsätze der Feuerwehr'],
  ems: ['Einsatz im Rettungsdienst', 'Einsätze im Rettungsdienst'],
  police: ['Polizeieinsatz', 'Polizeieinsätze'],
  thw: ['Einsatz im Katastrophenschutz', 'Einsätze im Katastrophenschutz'],
  water: ['Einsatz der Wasserrettung', 'Einsätze der Wasserrettung'],
  mountain: ['Einsatz der Bergrettung', 'Einsätze der Bergrettung'],
  sea: ['Einsatz der Seenotrettung', 'Einsätze der Seenotrettung'],
}
const ORG_VEHICLES: Record<string, [string, string]> = {
  fire: ['Feuerwehrfahrzeug', 'Feuerwehrfahrzeuge'],
  ems: ['Rettungsfahrzeug', 'Rettungsfahrzeuge'],
  police: ['Polizeifahrzeug', 'Polizeifahrzeuge'],
  thw: ['Fahrzeug des Katastrophenschutzes', 'Fahrzeuge des Katastrophenschutzes'],
  water: ['Fahrzeug der Wasserrettung', 'Fahrzeuge der Wasserrettung'],
  mountain: ['Fahrzeug der Bergrettung', 'Fahrzeuge der Bergrettung'],
  sea: ['Fahrzeug der Seenotrettung', 'Fahrzeuge der Seenotrettung'],
}

/** „Schließe 3 Einsätze der Feuerwehr ab“ */
export function questText({ title, metric, org, target }: Quest, holiday?: HolidayKey): string {
  if (title) return title
  const n = formatNumber(target)
  const one = target === 1
  const mission = org ? ORG_MISSIONS[org]! : ['Einsatz', 'Einsätze'] as const
  const vehicle = org ? ORG_VEHICLES[org]! : ['Fahrzeug', 'Fahrzeuge'] as const
  switch (metric) {
    case 'MISSIONS': return one ? `Schließe einen ${mission[0]} ab` : `Schließe ${n} ${mission[1]} ab`
    case 'ARRIVALS': return one ? `Bring ein ${vehicle[0]} an einen Einsatzort` : `Bring ${n} ${vehicle[1]} an Einsatzorte`
    case 'EARNED': return `Verdiene ${n} Credits mit Einsätzen`
    case 'BIG': return one ? 'Schließe einen Einsatz mit mindestens vier eigenen Fahrzeugen ab' : `Schließe ${n} Einsätze mit mindestens vier eigenen Fahrzeugen ab`
    case 'PERSONS': return one ? 'Schließe einen Einsatz ab, bei dem jemand versorgt wird' : `Versorge bei deinen Einsätzen ${n} Personen`
    case 'CALLS': return one ? 'Stufe einen Notruf richtig ein und schließe den Einsatz ab' : `Stufe ${n} Notrufe richtig ein und schließe die Einsätze ab`
    case 'HELPED': return one ? 'Hilf bei einem Einsatz aus deinem Verbund' : `Hilf bei ${n} Einsätzen aus deinem Verbund`
    case 'SHARED': return one ? 'Gib einen Einsatz für den Verbund frei und schließe ihn ab' : `Gib ${n} Einsätze für den Verbund frei und schließe sie ab`
    case 'MAJORS': return one ? 'Hilf bei einer Großlage' : `Hilf bei ${n} Großlagen`
    case 'DAYS': return one ? 'Schließe heute einen Einsatz ab' : `Schließe an ${n} Tagen mindestens einen Einsatz ab`
    case 'RECRUITED': return one ? 'Gewinne eine neue Person durch Personalwerbung' : `Gewinne ${n} neue Leute durch Personalwerbung`
    case 'TRAINED': return one ? 'Bilde eine Person in einem Lehrgang aus' : `Bilde ${n} Leute in Lehrgängen aus`
    case 'VEHICLES': return one ? 'Kaufe ein Fahrzeug' : `Kaufe ${n} Fahrzeuge`
    case 'BUILT': return one ? 'Schließe eine Bauarbeit ab' : `Schließe ${n} Bauarbeiten ab`
    case 'DAILIES': return one ? 'Hol eine tägliche Mission ab' : `Hol ${n} tägliche Missionen ab`
    case 'CATCH': {
      const [figure, figures] = holiday ? LOOKS[holiday].figure : ['eine Figur', 'Figuren']
      return one ? `Klicke ${figure} an` : `Klicke ${n} ${figures} an`
    }
    case 'WEEKLIES': return one ? 'Hol eine wöchentliche Mission ab' : `Hol ${n} wöchentliche Missionen ab`
  }
}

/** „2.000 Credits, Booster „Doppelte Credits““ */
export const questReward = claimText
export const bonusText = ({ credits, random, boosters }: QuestBonus) =>
  [credits > 0 && `${formatNumber(credits)} Credits`, ...boosters.map(giftText), random && 'ein zufälliger Booster'].filter(Boolean).join(' · ')

export const isReady = (q: QuestRound['quests'][number]) => !q.claimed && q.progress >= q.quest.target
/** Fertige zuerst, abgeholte ans Ende. */
export const ordered = (round: QuestRound) => [...round.quests].sort((a, b) =>
  Number(isReady(b)) - Number(isReady(a)) || Number(a.claimed) - Number(b.claimed) || b.progress / b.quest.target - a.progress / a.quest.target)
