import { isUnfinished } from './construction'
import type { Building, Mission, Vehicle } from './types'

export type TutorialStep = 'station' | 'build' | 'vehicle' | 'wait' | 'alarm' | 'work'

/** Nächster Schritt der Einführung. Er ergibt sich aus dem Spielstand, deshalb stimmt er auch nach einem Neuladen. */
export function tutorialStep(buildings: Building[], vehicles: Vehicle[], missions: Mission[]): TutorialStep {
  if (!buildings.some((b) => b.slots > 0)) return buildings.some(isUnfinished) ? 'build' : 'station'
  if (!vehicles.length) return 'vehicle'
  if (!missions.length) return 'wait'
  return missions.some((m) => m.vehicleIds.length || vehicles.some((v) => v.missionId === m.id)) ? 'work' : 'alarm'
}
