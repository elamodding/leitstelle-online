import { isUnfinished } from './construction'
import type { Building, BuildingType, EquipmentType, Mission, Org, Vehicle, VehicleType } from './types'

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
  /** Hinweis, sobald das Fahrzeug an der Einsatzstelle ist. */
  scene: string
}

/** Womit ein neuer Spieler anfangen kann. Alles andere baut er später dazu. */
export const START_OPTIONS: StartOption[] = [
  {
    org: 'fire', station: 'feuerwache', title: 'Feuerwehr',
    text: 'Brände löschen, Türen öffnen, Keller auspumpen. Hier gibt es die meisten Fahrzeuge.',
    scene: 'Dein Fahrzeug ist da. Im Einsatzfenster siehst du, ob Personal, Wasser oder Ausrüstung fehlen und wie weit die Arbeit ist.',
  },
  {
    org: 'ems', station: 'rettungswache', title: 'Rettungsdienst',
    text: 'Patienten versorgen und ins passende Krankenhaus bringen. Hier zählt jede Minute.',
    scene: 'Dein Team versorgt den Patienten. Muss er ins Krankenhaus, meldet es sich gleich mit Status 5.',
  },
  {
    org: 'police', station: 'polizeirevier', title: 'Landespolizei',
    text: 'Streife fahren, Streit schlichten, Täter festnehmen. Kleine Teams, viele kurze Einsätze.',
    scene: 'Deine Streife ist da und klärt die Lage. Bei Festnahmen fragt sie danach über Funk nach einer Zelle.',
  },
  {
    org: 'federal-police', station: 'bundespolizeirevier', title: 'Bundespolizei',
    text: 'Bahnhöfe, Züge und Grenzen sichern. Später kommen Hubschrauber und die Bereitschaftspolizei dazu.',
    scene: 'Deine Streife ist da und klärt die Lage. Im Einsatzfenster siehst du, wie weit sie ist.',
  },
  {
    org: 'thw', station: 'thw-ortsverband', title: 'THW',
    text: 'Abstützen, räumen, pumpen und Strom liefern. Viel Technik für besondere Lagen.',
    scene: 'Dein Trupp ist da und arbeitet. Im Einsatzfenster siehst du, wie weit ihr seid und ob etwas fehlt.',
  },
  {
    org: 'water', station: 'wasserrettungswache', title: 'Wasserrettung',
    text: 'Menschen und Boote aus Seen und Flüssen retten. Dein erstes Fahrzeug bringt sein Boot gleich mit.',
    scene: 'Dein Trupp ist am Ufer und lässt das Boot ins Wasser. Im Einsatzfenster siehst du, wie weit er ist.',
  },
  {
    org: 'mountain', station: 'bergrettungswache', title: 'Bergrettung',
    text: 'Wanderer, Kletterer und Skifahrer aus schwierigem Gelände holen. Für alle, die es steil mögen.',
    scene: 'Deine Leute sind am Berg. Im Einsatzfenster siehst du, wie weit sie sind und ob etwas fehlt.',
  },
  {
    org: 'sea', station: 'seenotrettungsstation', title: 'Seenotrettung',
    text: 'Bei Wind und Wellen hinausfahren und Menschen in Seenot helfen. Das erste Rettungsboot gehört dazu.',
    scene: 'Dein Boot ist im Wasser. Im Einsatzfenster siehst du, wie weit die Rettung ist.',
  },
  {
    org: 'bundeswehr', station: 'kaserne', title: 'Bundeswehr',
    text: 'Eigene Übungen und Aufträge, dazu Amtshilfe bei großen Lagen. Deine Kaserne wächst Zug um Zug.',
    scene: 'Deine Soldaten sind da und arbeiten den Auftrag ab. Im Einsatzfenster siehst du, wie weit sie sind.',
  },
  {
    org: 'customs', station: 'zollamt', title: 'Zoll',
    text: 'Waren prüfen, Schmuggler stellen und Kontrollstellen einrichten. Funde bringen eine Prämie.',
    scene: 'Deine Streife ist da und kontrolliert. Im Einsatzfenster siehst du, wie weit sie ist.',
  },
  {
    org: 'eod', station: 'raeumdienst-stuetzpunkt', title: 'Räumdienst',
    text: 'Alte Bomben und Munition finden, entschärfen und abtransportieren. Ruhige Hände sind gefragt.',
    scene: 'Dein Räumtrupp ist da und sieht sich den Fund an. Im Einsatzfenster siehst du, wie weit er ist.',
  },
  {
    org: 'towing', station: 'betriebshof', title: 'Abschleppdienst',
    text: 'Pannen beheben, Unfallwagen bergen und Falschparker umsetzen. Günstiger Einstieg, viele kurze Aufträge.',
    scene: 'Dein Wagen ist da und kümmert sich um das Fahrzeug. Im Einsatzfenster siehst du, wie weit er ist.',
  },
]

/**
 * Nur was der Server auch als erstes Gebäude zulässt und wofür es ein erstes Fahrzeug samt Ausrüstung gibt.
 *
 * @param practice in der Übungsstadt Berlin gibt es Seen, aber weder Berge noch Meer
 */
export function availableStarts(types: BuildingType[], vehicles: VehicleType[], equipment: EquipmentType[], practice = false): { option: StartOption; type: BuildingType }[] {
  return START_OPTIONS.flatMap((option) => {
    const type = types.find((t) => t.key === option.station && t.active && (!t.capacity.minBuildings || t.capacity.firstStation) && t.capacity.owner !== 'ALLIANCE')
    const equipped = type && (type.capacity.startAreas.length || starterVehicles(type, vehicles).length)
      && startEquipment(type, equipment).length === type.capacity.startEquipment.length
    return type && equipped && !(practice && (type.capacity.terrain === 'MOUNTAIN' || type.capacity.terrain === 'COAST')) ? [{ option, type }] : []
  })
}

/** Ausrüstung, die zur allerersten Wache dazugehört. */
export const startEquipment = (station: BuildingType, equipment: EquipmentType[]) =>
  equipment.filter((e) => e.active && station.capacity.startEquipment.includes(e.key))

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
