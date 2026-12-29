import { useGame } from './game'
import { canFollow, type FollowOffer } from './lib/courses'
import type { Member, Training } from './lib/types'

/** Wer von diesen Leuten nach dem laufenden Lehrgang welchen Folgelehrgang besuchen kann. */
export function useFollow() {
  const game = useGame()
  const able = (running: Training, next: Training, people: Member[]) => people.filter((m) =>
    canFollow(m, running, next, game.buildingType.get(game.buildings.get(m.buildingId)?.typeId ?? 0), [...game.vehicleTypes, ...game.equipmentTypes], game.trainings))
  /** Gruppen für die Auswahl: zuerst, was auf dem laufenden Lehrgang aufbaut. */
  function groups(running: Training, offers: FollowOffer[], people: Member[]) {
    const fit = offers.filter((o) => able(running, o.training, people).length)
    return [
      { label: 'Baut darauf auf', offers: fit.filter((o) => o.training.requires.includes(running.key)) },
      { label: 'Weitere Lehrgänge an dieser Schule', offers: fit.filter((o) => !o.training.requires.includes(running.key)) },
    ].filter((g) => g.offers.length)
  }
  return { able, groups }
}
