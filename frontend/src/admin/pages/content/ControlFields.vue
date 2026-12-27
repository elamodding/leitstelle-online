<script setup lang="ts">
import type { ControlGear } from '@/lib/types'
import NumberField from './NumberField.vue'

/** Ausstattung einer Leitstelle. Ohne Angaben fehlt der ganze Abschnitt im Eintrag. */
const model = defineModel<Partial<ControlGear> | undefined>()

function set(change: Partial<ControlGear>) {
  const next = Object.fromEntries(Object.entries({ ...model.value, ...change }).filter(([, v]) => v)) as Partial<ControlGear>
  model.value = Object.keys(next).length ? next : undefined
}
</script>

<template>
  <fieldset class="fields full">
    <legend>Ausstattung der Leitstelle</legend>
    <NumberField :model-value="model?.desks" label="Mehr Arbeitsplätze" :min="0" :max="50" @update:model-value="set({ desks: $event })" />
    <NumberField :model-value="model?.perDay" label="Mehr Einsätze je Disponent und Tag" :min="0" :max="100" @update:model-value="set({ perDay: $event })" />
    <NumberField :model-value="model?.speed" label="Pause zwischen Einsätzen kürzer in Prozent" :min="0" :max="90" @update:model-value="set({ speed: $event })" />
    <NumberField :model-value="model?.credits" label="Mehr Anteil der Credits in Prozentpunkten" :min="0" :max="100" @update:model-value="set({ credits: $event })" />
    <NumberField :model-value="model?.training" label="Ausbildung kürzer in Prozent" :min="0" :max="90" @update:model-value="set({ training: $event })" />
    <NumberField :model-value="model?.turnout" label="Hauptamtliche rücken schneller aus in Prozent" :min="0" :max="50" @update:model-value="set({ turnout: $event })" />
    <label class="check full"><input type="checkbox" :checked="model?.courses" @change="set({ courses: ($event.target as HTMLInputElement).checked })" /> Fachlehrgänge für Disponenten</label>
  </fieldset>
</template>
