<script setup lang="ts">
import { computed } from 'vue'
import { overnight, WEEKDAYS } from '@/lib/duty'
import type { DutyHours } from '@/lib/types'

/** Eingabe einer Dienstzeit. undefined heißt rund um die Uhr. */
const model = defineModel<DutyHours>()
const limited = computed({
  get: () => !!model.value,
  set: (on) => (model.value = on ? { from: '06:00', to: '16:45', days: [1, 2, 3, 4, 5, 6, 7] } : undefined),
})
function toggle(day: number) {
  const duty = model.value
  if (!duty) return
  const days = duty.days.includes(day) ? duty.days.filter((d) => d !== day) : [...duty.days, day].sort()
  model.value = { ...duty, days }
}
const time = (key: 'from' | 'to', event: Event) => {
  if (model.value) model.value = { ...model.value, [key]: (event.target as HTMLInputElement).value }
}
</script>

<template>
  <div class="duty">
    <label class="line"><input v-model="limited" type="checkbox" /> Nur zu festen Zeiten im Dienst</label>
    <template v-if="model">
      <label>Von <input class="input" type="time" required :value="model.from" @input="time('from', $event)" /></label>
      <label>Bis <input class="input" type="time" required :value="model.to" @input="time('to', $event)" /></label>
      <fieldset>
        <legend>{{ overnight(model) ? 'Beginnt am' : 'Tage' }}</legend>
        <label v-for="(name, i) in WEEKDAYS" :key="name" class="line"><input type="checkbox" :checked="model.days.includes(i + 1)" @change="toggle(i + 1)" /> {{ name }}</label>
      </fieldset>
    </template>
  </div>
</template>

<style scoped>
.duty { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 8px 14px; }
label { display: grid; gap: 4px; }
.line { display: inline-flex; align-items: center; gap: 6px; min-height: 28px; }
fieldset { display: flex; flex-wrap: wrap; gap: 4px 12px; margin: 0; padding: 0; border: 0; }
legend { padding: 0; }
.input { width: auto; }
</style>
