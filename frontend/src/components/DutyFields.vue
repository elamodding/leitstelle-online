<script setup lang="ts">
import { computed } from 'vue'
import { overnight, WEEKDAYS } from '@/lib/duty'
import type { DutyDay, DutyHours } from '@/lib/types'

/** Eingabe der Dienstzeiten, für jeden Wochentag eigene. undefined heißt rund um die Uhr. */
const model = defineModel<DutyHours>()
const USUAL = { from: '06:00', to: '16:45' }
const limited = computed({
  get: () => !!model.value,
  set: (on) => (model.value = on ? { days: WEEKDAYS.map((_, i) => ({ day: i + 1, ...USUAL })) } : undefined),
})
const rows = computed(() => WEEKDAYS.map((name, i) => ({ name, day: i + 1, duty: model.value?.days.find((d) => d.day === i + 1) })))
const first = computed(() => model.value?.days[0])

function put(days: DutyDay[]) {
  model.value = { days: days.sort((a, b) => a.day - b.day) }
}
function toggle(day: number) {
  const days = model.value?.days ?? []
  if (days.some((d) => d.day === day)) return put(days.filter((d) => d.day !== day))
  // Der nächste frühere Tag ist meist der passende Vorschlag.
  const like = days.filter((d) => d.day < day).pop() ?? days[0] ?? USUAL
  put([...days, { day, from: like.from, to: like.to }])
}
const time = (day: number, key: 'from' | 'to', event: Event) =>
  put((model.value?.days ?? []).map((d) => (d.day === day ? { ...d, [key]: (event.target as HTMLInputElement).value } : d)))
const copyFirst = () => first.value && put(model.value!.days.map((d) => ({ day: d.day, from: first.value!.from, to: first.value!.to })))
</script>

<template>
  <div class="duty">
    <label class="line"><input v-model="limited" type="checkbox" /> Nur zu festen Zeiten im Dienst</label>
    <template v-if="model">
      <div v-for="{ name, day, duty } in rows" :key="day" class="day">
        <label class="line name"><input type="checkbox" :checked="!!duty" @change="toggle(day)" /> {{ name }}</label>
        <template v-if="duty">
          <input class="input" type="time" required :value="duty.from" :aria-label="`${name}: Dienst von`" @input="time(day, 'from', $event)" />
          bis
          <input class="input" type="time" required :value="duty.to" :aria-label="`${name}: Dienst bis`" @input="time(day, 'to', $event)" />
          <small v-if="overnight(duty)" class="muted">{{ duty.from === duty.to ? '24 Stunden' : 'am nächsten Tag' }}</small>
        </template>
        <span v-else class="muted">dienstfrei</span>
      </div>
      <p v-if="!model.days.length" class="muted">Wähle mindestens einen Tag.</p>
      <button v-if="first && model.days.length > 1" type="button" class="btn btn-small" @click="copyFirst">{{ WEEKDAYS[first.day - 1] }} für alle gewählten Tage übernehmen</button>
    </template>
  </div>
</template>

<style scoped>
.duty { display: grid; justify-items: start; gap: 6px; }
.day { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; min-height: 36px; }
.line { display: inline-flex; align-items: center; gap: 6px; min-height: 28px; }
.name { width: 52px; }
.input { width: auto; }
p { margin: 0; }
</style>
