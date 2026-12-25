import { formatFactor, formatNumber } from './format'
import type { Booster, BoosterKind, Gift, RewardClaim, Rewards, SpecialReward } from './types'

export const KIND_NAME: Record<BoosterKind, string> = {
  SPEED: 'Fahrgeschwindigkeit', WORK: 'Einsatzgeschwindigkeit', CREDITS: 'Credits', BUILD: 'Baugeschwindigkeit',
  TRAINING: 'Lehrgangsgeschwindigkeit',
}
/** Kurz genug für die Leiste oben. */
export const KIND_SHORT: Record<BoosterKind, string> = { SPEED: 'Fahrt', WORK: 'Einsatz', CREDITS: 'Credits', BUILD: 'Bau', TRAINING: 'Lehrgang' }
/** Was ein Booster genau bewirkt. */
export const KIND_EFFECT: Record<BoosterKind, string> = {
  SPEED: 'Fahrten, die in dieser Zeit beginnen, sind entsprechend schneller am Ziel.',
  WORK: 'Einsätze werden schneller abgearbeitet, auch schon laufende. Gilt nicht für globale Großschadenslagen.',
  CREDITS: 'Mehr Credits für Einsätze, Transporte und versorgte Patienten.',
  BUILD: 'Bauarbeiten, die in dieser Zeit beginnen, sind schneller fertig.',
  TRAINING: 'Lehrgänge, die in dieser Zeit beginnen, dauern kürzer.',
}
export const KINDS = Object.keys(KIND_NAME) as BoosterKind[]

/** „Doppelte Credits“ oder „1,5-fache Credits“ */
export const giftName = (gift: Gift) => `${gift.factor === 2 ? 'Doppelte' : `${formatFactor(gift.factor)}-fache`} ${KIND_NAME[gift.kind]}`
export const scopeName = (gift: Gift) => (gift.scope === 'ALLIANCE' ? 'Verbandsbooster' : 'Einzelspielerbooster')

/** 90 → „1 Std. 30 Min.“ */
export function minutesText(minutes: number): string {
  const [hours, rest] = [Math.floor(minutes / 60), minutes % 60]
  return [hours && `${hours} Std.`, rest && `${rest} Min.`].filter(Boolean).join(' ')
}

export const giftText = (gift: Gift) => `${giftName(gift)}, ${minutesText(gift.minutes)}${gift.scope === 'ALLIANCE' ? ', für den ganzen Verbund' : ''}`

export const isRunning = (booster: Booster, now: number) =>
  !!booster.startsAt && new Date(booster.startsAt).getTime() <= now && new Date(booster.endsAt!).getTime() > now

/** Der stärkste laufende Booster zählt, sie vervielfachen sich nicht. Gebäude des Verbunds profitieren nur von Verbandsboostern. */
export const factorOf = (rewards: Rewards, kind: BoosterKind, now: number, allianceOnly = false) =>
  !rewards.boostersEnabled ? 1 : Math.max(1, ...rewards.active
    .filter((b) => b.kind === kind && isRunning(b, now) && (!allianceOnly || b.scope === 'ALLIANCE')).map((b) => b.factor))

export const isOpen = (special: SpecialReward, now: number) =>
  new Date(special.startAt).getTime() <= now && new Date(special.endAt).getTime() > now

/** So viele Belohnungen liegen zum Abholen bereit. */
export const readyRewards = (rewards: Rewards, now: number) =>
  Number(rewards.daily.enabled && !rewards.daily.claimed) + rewards.specials.filter((s) => !s.claimed && isOpen(s.reward, now)).length

/** Gleiche Booster als ein Eintrag mit Anzahl, eingesetzt wird davon der älteste. */
export function stacks(boosters: Booster[]): { first: Booster; count: number }[] {
  const result = new Map<string, { first: Booster; count: number }>()
  for (const b of boosters) {
    const key = [b.kind, b.scope, b.factor, b.minutes].join()
    const known = result.get(key)
    if (known) known.count++
    else result.set(key, { first: b, count: 1 })
  }
  return [...result.values()]
}

/** „2.000 Credits und Doppelte Credits, 1 Std.“ */
export const claimText = (claim: Pick<RewardClaim, 'credits' | 'boosters'>) =>
  [claim.credits > 0 && `${formatNumber(claim.credits)} Credits`, ...claim.boosters.map((g) => `Booster „${giftName(g)}“`)].filter(Boolean).join(', ')
