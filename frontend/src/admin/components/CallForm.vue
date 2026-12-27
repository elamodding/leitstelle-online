<script setup lang="ts">
import { computed } from 'vue'
import { useMissionChoices } from '@/lib/missionChoices'
import type { CallScript, MissionContent } from '../types'

/** Meldebild für die Notrufabfrage: Was der Anrufer antwortet und womit sich der Einsatz verwechseln lässt. */
const props = defineProps<{ mission: MissionContent }>()
const model = defineModel<CallScript>()
const choices = useMissionChoices()
const others = computed(() => choices.value.templates.filter((t) => !t.major && t.key !== props.mission.key))
const free = computed(() => others.value.filter((t) => !model.value?.similar?.includes(t.key)))
const keywordOf = (key: string) => others.value.find((t) => t.key === key)?.keyword ?? key

function toggle(on: boolean) {
  model.value = on ? { opening: '', caller: '', what: '', count: '', similar: [] } : undefined
}
function add(event: Event) {
  const select = event.target as HTMLSelectElement
  if (select.value && model.value) (model.value.similar ??= []).push(select.value)
  select.value = ''
}
</script>

<template>
  <fieldset>
    <legend>Notruf</legend>
    <label class="check"><input type="checkbox" :checked="!!model" @change="toggle(($event.target as HTMLInputElement).checked)" /> Kann als Notruf hereinkommen, den der Spieler abfragt</label>
    <div v-if="model" class="fields">
      <label class="field full">Erster Satz des Anrufers <input v-model.trim="model.opening" class="input" maxlength="300" required /></label>
      <label class="field full">Was ist passiert? <textarea v-model.trim="model.what" class="input" maxlength="500" required /></label>
      <label class="field full">Wie viele sind betroffen? <input v-model.trim="model.count" class="input" maxlength="300" required /><small>Die Zahl der Verletzten ergänzt das Spiel selbst.</small></label>
      <label class="field full">Welche Verletzungen gibt es? <input class="input" maxlength="300" :value="model.injuries" :required="!!mission.patients?.max" @input="model.injuries = ($event.target as HTMLInputElement).value.trim() || undefined" /><small>Pflicht bei Einsätzen mit Patienten.</small></label>
      <label class="field full">Wer ruft an? <input v-model.trim="model.caller" class="input" maxlength="300" required /></label>
      <div class="field full">Leicht zu verwechseln mit
        <div class="actions">
          <button v-for="(key, i) in model.similar" :key="key" type="button" class="btn btn-small" :aria-label="`${keywordOf(key)} entfernen`" @click="model.similar?.splice(i, 1)">{{ keywordOf(key) }} ✕</button>
          <select class="input" aria-label="Verwechslung hinzufügen" @change="add"><option value="">Hinzufügen …</option><option v-for="t in free" :key="t.key" :value="t.key">{{ t.keyword }}</option></select>
        </div>
      </div>
    </div>
  </fieldset>
</template>

<style scoped>
fieldset { min-width: 0; margin: 0; padding: 8px 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 5px; font-weight: 600; }
.fields { margin-top: 8px; }
</style>
