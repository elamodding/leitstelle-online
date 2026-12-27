import { formatFactor, formatNumber } from './format'
import type { Booster, BoosterKind, Gift, ProjectKind, RewardClaim, Rewards, SpecialReward } from './types'

export const KIND_NAME: Record<BoosterKind, string> = {
  SPEED: 'Fahrgeschwindigkeit', WORK: 'Einsatzgeschwindigkeit', CREDITS: 'Credits', BUILD: 'Baugeschwindigkeit',
  TRAINING: 'Lehrgangsgeschwindigkeit', STAFF: 'Personalgewinnung',
}
/** Kurz genug für die Leiste oben. */
export const KIND_SHORT: Record<BoosterKind, string> = { SPEED: 'Fahrt', WORK: 'Einsatz', CREDITS: 'Credits', BUILD: 'Bau', TRAINING: 'Lehrgang', STAFF: 'Personal' }
/** Was ein Booster genau bewirkt. */
export const KIND_EFFECT: Record<BoosterKind, string> = {
  SPEED: 'Fahrzeuge sind schneller am Ziel. Das gilt für alle, die schon unterwegs sind oder in dieser Zeit losfahren.',
  WORK: 'Einsätze werden schneller abgearbeitet, auch schon laufende. Gilt nicht für globale Großschadenslagen.',
  CREDITS: 'Mehr Credits für Einsätze, Transporte und versorgte Patienten.',
  BUILD: 'Bauarbeiten, die schon laufen oder in dieser Zeit beginnen, sind schneller fertig.',
  TRAINING: 'Lehrgänge, die in dieser Zeit beginnen, dauern kürzer.',
  STAFF: 'Personalwerbung und Öffentlichkeitsarbeit, die schon laufen oder in dieser Zeit beginnen, sind schneller fertig und bringen mehr Leute.',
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

/** Der stärkste laufende Booster zählt, sie vervielfachen sich nicht. Ein Verbandsprojekt kommt dazu. Gebäude des Verbunds profitieren nur von Verbandsboostern. */
export const factorOf = (rewards: Rewards, kind: BoosterKind, now: number, allianceOnly = false) =>
  (rewards.projects[kind as ProjectKind] ?? 1) * (!rewards.boostersEnabled ? 1 : Math.max(1, ...rewards.active
    .filter((b) => b.kind === kind && isRunning(b, now) && (!allianceOnly || b.scope === 'ALLIANCE')).map((b) => b.factor)))

export const isOpen = (special: SpecialReward, now: number) =>
  new Date(special.startAt).getTime() <= now && new Date(special.endAt).getTime() > now

/** So viele Belohnungen liegen zum Abholen bereit. */
export const readyRewards = (rewards: Rewards, now: number) =>
  Number(rewards.daily.enabled && !rewards.daily.claimed) + rewards.specials.filter((s) => !s.claimed && isOpen(s.reward, now)).length

/** Weiter im Voraus reiht der Server keine gleichen Booster ein. */
const MAX_AHEAD = 7 * 24 * 3_600_000

/**
 * Lässt sich dieser Booster jetzt einlösen? Wie der Server in `BoosterService.use`.
 *
 * @returns `after`: läuft schon ein gleicher, beginnt er erst dann. `blocked`: warum es gerade nicht geht.
 */
export function redeemState(rewards: Rewards, booster: Booster, now: number, member: boolean): { after?: string; blocked?: string } {
  if (booster.scope === 'ALLIANCE' && !member) return { blocked: 'Dafür brauchst du einen Verbund.' }
  const same = rewards.active.filter((b) => b.kind === booster.kind && new Date(b.endsAt!).getTime() > now)
  if (booster.scope === 'PLAYER' && same.some((b) => b.scope === 'ALLIANCE' && b.factor >= booster.factor && isRunning(b, now))) {
    return { blocked: 'Dein Verbund hat gerade schon einen gleichen laufen. Heb dir deinen für später auf.' }
  }
  const ends = same.filter((b) => b.scope === booster.scope).map((b) => b.endsAt!)
  if (!ends.length) return {}
  const after = ends.reduce((a, b) => (new Date(a) > new Date(b) ? a : b))
  return new Date(after).getTime() > now + MAX_AHEAD ? { blocked: 'Davon sind schon genug eingereiht.' } : { after }
}

/** Gleiche Booster als ein Eintrag mit Anzahl, eingesetzt wird davon der älteste. */
export function stacks(boosters: Booster[]): { first: Booster; count: number; sources: string[] }[] {
  const result = new Map<string, { first: Booster; count: number; sources: string[] }>()
  for (const b of boosters) {
    const key = [b.kind, b.scope, b.factor, b.minutes].join()
    const known = result.get(key)
    if (!known) result.set(key, { first: b, count: 1, sources: [b.source] })
    else {
      known.count++
      if (!known.sources.includes(b.source)) known.sources.push(b.source)
    }
  }
  return [...result.values()]
}

/** „2.000 Credits und Doppelte Credits, 1 Std.“ */
export const claimText = (claim: Pick<RewardClaim, 'credits' | 'boosters'>) =>
  [claim.credits > 0 && `${formatNumber(claim.credits)} Credits`, ...claim.boosters.map((g) => `Booster „${giftName(g)}“`)].filter(Boolean).join(', ')
