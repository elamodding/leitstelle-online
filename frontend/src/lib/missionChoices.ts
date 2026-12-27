import { inject, type InjectionKey, type Ref } from 'vue'
import type { Org } from './types'

interface Named {
  key: string
  name: string
}

/** Woraus die Formulare für Einsätze auswählen lassen. Der Admin-Bereich und der Baukasten der Spieler füllen das selbst. */
export interface MissionChoices {
  templates: { key: string; keyword: string; org?: Org; major?: boolean }[]
  roles: { key: string; label: string; labelPlural?: string }[]
  trainings: Named[]
  /** Bei Gebäuden ohne Stellplätze (`baseSlots` 0) entstehen keine Einsätze, ihre Erweiterungen können aber Bedingung sein. */
  buildings: (Named & { extensions: Named[]; baseSlots?: number })[]
  departments: string[]
  /** Ausstattung mit fester Bezeichnung. Ohne `name` gibt man sie selbst ein. */
  capabilities: { key: string; name?: string }[]
  /** Baukasten für Spieler: Vergütung und Großlagen bestimmt das Team. */
  player?: boolean
}

export const MISSION_CHOICES: InjectionKey<Ref<MissionChoices>> = Symbol('missionChoices')

export function useMissionChoices(): Ref<MissionChoices> {
  const choices = inject(MISSION_CHOICES)
  if (!choices) throw new Error('Auswahl für Einsätze fehlt')
  return choices
}
