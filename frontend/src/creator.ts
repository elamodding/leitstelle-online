import { formatNumber } from './lib/format'
import { giftText, KINDS } from './lib/rewards'
import type { CreatorCode, CreatorPlan, CreatorReward, Gift } from './lib/types'

const KEY = 'creatorCode'

/** `/?creator=NAME` merkt sich den Code, bis er bei der Registrierung gebraucht wird, auch über den Umweg zu Discord oder Google. */
export function rememberInvite(search: string, store: Pick<Storage, 'setItem'> = sessionStorage) {
  const code = new URLSearchParams(search).get('creator')?.trim()
  if (code) store.setItem(KEY, code.slice(0, 40))
  return !!code
}
export const invitedBy = () => sessionStorage.getItem(KEY) ?? ''
export const forgetInvite = () => sessionStorage.removeItem(KEY)
export const inviteLink = (code: string, origin: string) => `${origin.replace(/\/$/, '')}/?creator=${encodeURIComponent(code)}`

let looked = false
/** Nur beim ersten Aufruf nach dem Laden der Seite wahr, auch wenn man sich zwischendurch ab- und wieder anmeldet. */
export function firstLook() {
  const first = !looked
  looked = true
  return first
}

export const rewardParts = (r: CreatorReward) =>
  [r.credits ? `${formatNumber(r.credits)} Credits` : '', r.points ? `${formatNumber(r.points)} Rangpunkte` : '', ...r.boosters.map(giftText)].filter(Boolean)
export const rewardText = (r: CreatorReward) => rewardParts(r).join(' · ')
export const isEmpty = (r: CreatorReward) => !r.credits && !r.points && !r.boosters.length

export const peopleText = (count: number) => `${formatNumber(count)} ${count === 1 ? 'Registrierung' : 'Registrierungen'}`

/** Die nächste Stufe und wie weit es von der letzten bis dorthin schon ist. */
export function progress(code: CreatorCode) {
  const next = code.steps.find((s) => !s.reachedAt && s.count > code.registrations)
  if (!next) return undefined
  const from = Math.max(0, ...code.steps.filter((s) => s.count <= code.registrations).map((s) => s.count))
  return { next, missing: next.count - code.registrations, share: (code.registrations - from) / (next.count - from) }
}

/** Runde Zahl mit zwei Stellen, damit ausgewürfelte Beträge ordentlich aussehen. */
function round(value: number) {
  const step = 10 ** Math.max(0, Math.floor(Math.log10(value)) - 1)
  return Math.round(value / step) * step
}
const pick = <T>(list: readonly T[], random: () => number) => list[Math.floor(random() * list.length)]!
const HOURS = [1, 2, 3, 4, 6, 8, 12, 24, 48, 96]

/** Würfelt Belohnungen aus. Jede Stufe bringt mehr als die davor. */
export function randomPlan(counts: number[], random: () => number = Math.random): CreatorPlan {
  const booster = (hours: number): Gift => ({ kind: pick(KINDS, random), scope: 'PLAYER', factor: pick([1.5, 2, 2, 2.5], random), minutes: hours * 60 })
  let [credits, points] = [0, 0]
  const stages = [...counts].sort((a, b) => a - b).map((count, i) => {
    const around = () => 0.75 + random() * 0.5
    credits = Math.max(round(5000 * count ** 1.05 * around()), round(credits * 1.2 + 1000))
    points = Math.max(round(1000 * count ** 1.05 * around()), round(points * 1.2 + 200))
    const boosters = Array.from({ length: i < 2 ? 0 : Math.min(5, 1 + Math.floor((i - 2) / 3)) }, () => booster(HOURS[Math.min(i - 2, HOURS.length - 1)]!))
    return { count, reward: { credits: Math.min(credits, 100_000_000), points: Math.min(points, 100_000_000), boosters } }
  })
  return { welcome: { credits: round(5000 + random() * 15_000), points: round(200 + random() * 800), boosters: [booster(pick([1, 2], random))] }, stages }
}

/** Stufen, die nicht mehr Credits und Punkte bringen als die davor. Erlaubt, aber meist ein Versehen. */
export const weakStages = (plan: CreatorPlan) => {
  const sorted = [...plan.stages].sort((a, b) => a.count - b.count)
  return sorted.filter((s, i) => i > 0 && s.reward.credits <= sorted[i - 1]!.reward.credits && s.reward.points <= sorted[i - 1]!.reward.points).map((s) => s.count)
}
