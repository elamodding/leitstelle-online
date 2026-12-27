<script setup lang="ts">
import { computed } from 'vue'
import { useMissionChoices } from '@/lib/missionChoices'
import type { PersonGroup } from '../types'
import PercentInput from './PercentInput.vue'

/** Patienten oder Gefangene eines Einsatzes. Ohne Häkchen gibt es keine. */
const props = defineProps<{ kind: 'patients' | 'prisoners' }>()
const model = defineModel<PersonGroup>()
const choices = useMissionChoices()
const isPatients = computed(() => props.kind === 'patients')

function toggle(on: boolean) {
  const base = { min: 1, max: 1, probability: 1, treatmentSeconds: 120 }
  model.value = !on ? undefined : isPatients.value
    ? { ...base, departments: choices.value.departments.slice(0, 1), doctorProbability: 0.2, transportProbability: 0.8 } : base
}
</script>

<template>
  <fieldset class="persons">
    <legend><label class="check"><input type="checkbox" :checked="!!model" @change="toggle(($event.target as HTMLInputElement).checked)" /> {{ isPatients ? 'Patienten' : 'Gefangene' }}</label></legend>
    <div v-if="model" class="fields">
      <label class="field">Mindestens <input v-model.number="model.min" class="input" type="number" min="0" max="20" required /></label>
      <label class="field">Höchstens <input v-model.number="model.max" class="input" type="number" :min="Math.max(1, model.min)" max="20" required /></label>
      <PercentInput v-model="model.probability" label="Wahrscheinlichkeit" :min="1" />
      <label class="field">{{ isPatients ? 'Behandlung' : 'Festnahme' }} in Sekunden <input v-model.number="model.treatmentSeconds" class="input" type="number" min="10" required /></label>
      <template v-if="isPatients">
        <PercentInput :model-value="model.doctorProbability ?? 0" label="Braucht Notarzt" @update:model-value="model.doctorProbability = $event" />
        <PercentInput :model-value="model.transportProbability ?? 0" label="Braucht Transport" @update:model-value="model.transportProbability = $event" />
        <div v-if="choices.player" class="field full">Welche Fachabteilungen passen? Das Spiel wählt je Person eine davon.
          <div class="departments"><label v-for="d in choices.departments" :key="d" class="check"><input v-model="model.departments" type="checkbox" :value="d" /> {{ d }}</label></div>
        </div>
        <label v-else class="field full">Fachabteilungen (Mehrfachauswahl mit Strg)
          <select v-model="model.departments" class="input" multiple required size="5"><option v-for="d in choices.departments" :key="d">{{ d }}</option></select>
        </label>
      </template>
    </div>
  </fieldset>
</template>

<style scoped>
.departments { display: flex; flex-wrap: wrap; gap: 4px 14px; color: var(--text); }
.persons { min-width: 0; margin: 0; padding: 8px 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 5px; font-weight: 600; }
</style>
