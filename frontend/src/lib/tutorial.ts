import { isUnfinished } from './construction'
import type { Building, BuildingType, Mission, Org, Vehicle, VehicleType } from './types'

export type TutorialStep = 'station' | 'build' | 'vehicle' | 'wait' | 'alarm' | 'work' | 'scene' | 'transport'

/** Nächster Schritt der Einführung. Er ergibt sich aus dem Spielstand, deshalb stimmt er auch nach einem Neuladen. */
export function tutorialStep(buildings: Building[], vehicles: Vehicle[], missions: Mission[]): TutorialStep {
  if (!buildings.some((b) => b.slots > 0)) return buildings.some(isUnfinished) ? 'build' : 'station'
  if (!vehicles.length) return 'vehicle'
  // Ein Transport kann weiterlaufen, wenn der Einsatz schon aus der Liste ist.
  if (vehicles.some((v) => v.status === 5)) return 'transport'
  if (!missions.length) return 'wait'
  const sent = vehicles.filter((v) => missions.some((m) => v.missionId === m.id))
  if (sent.some((v) => v.status === 4)) return 'scene'
  return sent.length || missions.some((m) => m.vehicleIds.length) ? 'work' : 'alarm'
}

/** Die Abschnitte in der Anzeige der Einführung. */
export const TUTORIAL_PARTS = ['Wache bauen', 'Fertigstellen', 'Fahrzeug', 'Alarmieren', 'Einsatz abarbeiten']
export const TUTORIAL_PART: Record<TutorialStep, number> = {
  station: 0, build: 1, vehicle: 2, wait: 3, alarm: 3, work: 4, scene: 4, transport: 4,
}

export interface StartOption {
  org: Org
  /** Gebäudetyp der ersten Wache. */
  station: string
  title: string
  text: string
  points: string[]
  /** Hinweis, sobald das Fahrzeug an der Einsatzstelle ist. */
  scene: string
}

/** Womit ein neuer Spieler anfangen kann. Alles andere darf er jederzeit dazubauen. */
export const START_OPTIONS: StartOption[] = [
  {
    org: 'fire', station: 'feuerwache', title: 'Feuerwehr',
    text: 'Brände löschen, Türen öffnen, Keller auspumpen. Hier gibt es die meisten Fahrzeuge.',
    points: ['Freiwillige oder Berufsfeuerwehr', 'Erstes Löschfahrzeug frei wählbar', 'Wasser, Pumpen und Atemschutz zählen mit'],
    scene: 'Dein Fahrzeug ist da. Im Einsatzfenster siehst du, ob Personal, Wasser oder Ausrüstung fehlen und wie weit die Arbeit ist.',
  },
  {
    org: 'police', station: 'polizeirevier', title: 'Polizei',
    text: 'Streife fahren, Streit schlichten, Täter festnehmen. Kleine Teams, viele kurze Einsätze.',
    points: ['Start mit einem Funkstreifenwagen', 'Zwei Kräfte genügen für eine Streife', 'Festgenommene kommen in deine Zellen'],
    scene: 'Deine Streife ist da und klärt die Lage. Bei Festnahmen fragt sie danach über Funk nach einer Zelle.',
  },
  {
    org: 'thw', station: 'thw-ortsverband', title: 'THW',
    text: 'Abstützen, räumen, pumpen und Strom liefern. Viel Technik für besondere Lagen.',
    points: ['Du wählst einen Fachbereich zum Start', 'Dazu ein passendes Fahrzeug', 'Ehrenamtlich oder hauptamtlich besetzt'],
    scene: 'Dein Trupp ist da und arbeitet. Im Einsatzfenster siehst du, wie weit ihr seid und ob etwas fehlt.',
  },
  {
    org: 'ems', station: 'rettungswache', title: 'Rettungsdienst',
    text: 'Patienten versorgen und ins passende Krankenhaus bringen. Hier zählt jede Minute.',
    points: ['Start mit einem Rettungswagen', 'Vom Schwächeanfall bis zum schweren Unfall', 'Du wählst das Zielkrankenhaus'],
    scene: 'Dein Team versorgt den Patienten. Muss er ins Krankenhaus, meldet es sich gleich mit Status 5.',
  },
]

/** Nur was der Server auch als erstes Gebäude zulässt. */
export function availableStarts(types: BuildingType[]): { option: StartOption; type: BuildingType }[] {
  return START_OPTIONS.flatMap((option) => {
    const type = types.find((t) => t.key === option.station && t.active && !t.capacity.minBuildings && t.capacity.owner !== 'ALLIANCE')
    return type ? [{ option, type }] : []
  })
}

/** Fahrzeuge, die es beim Bau einer Wache ohne Fachbereiche gleich dazugibt, günstige zuerst. */
export function starterVehicles(station: BuildingType, vehicles: VehicleType[]): VehicleType[] {
  return vehicles.filter((v) => v.active && v.capabilities.starter && v.allowedBuildings.includes(station.key)
    && !station.extensions.some((e) => e.unlocks.includes(v.key))).sort((a, b) => a.cost - b.cost)
}

export interface AreaChoice {
  key: string
  name: string
  text?: string
  extension?: string
  vehicles: VehicleType[]
}

/** Fachbereiche mit ihren Fahrzeugen. Eine Erweiterung gibt es nur im ersten Gebäude dieser Art dazu. */
export function startAreas(station: BuildingType, vehicles: VehicleType[], first: boolean): AreaChoice[] {
  return station.capacity.startAreas
    .filter((a) => !a.extension || (first && station.extensions.some((e) => e.key === a.extension)))
    .map((a) => ({
      ...a,
      vehicles: a.vehicles.flatMap((key) => vehicles.filter((v) => v.key === key && v.active && v.capabilities.starter && v.allowedBuildings.includes(station.key))),
    }))
    .filter((a) => a.vehicles.length)
}
