<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { Building } from '@/lib/types'

/** Nur für Social-Media-Accounts: Personal mit frei gewählten Ausbildungen sofort auf die Wache holen oder ausgewählten Leuten eine geben. */
const props = defineProps<{ building: Building; selected: number[] }>()
const emit = defineEmits<{ changed: [] }>()
const game = useGame()
const busy = ref(false)
const count = ref(5)
const picked = ref<string[]>([])
const training = ref('')

const free = computed(() => Math.max(0, props.building.personnelCapacity - props.building.personnel))
const type = computed(() => game.buildingType.get(props.building.typeId))
/** Ausbildungen, die ein Fahrzeug dieser Wache oder ihr Grundpersonal braucht. */
const useful = computed(() => {
  const key = type.value?.key ?? ''
  const wanted = new Set([
    ...(type.value?.capacity.staff ?? []).flatMap((s) => s.trainings),
    ...[...game.vehicleType.values()].filter((v) => v.allowedBuildings.includes(key)).flatMap((v) => v.requiredTrainings.map((t) => t.key)),
    ...[...game.equipmentType.values()].filter((e) => e.allowedBuildings.includes(key)).flatMap((e) => e.requiredTrainings.map((t) => t.key)),
  ])
  return game.trainings.filter((t) => wanted.has(t.key))
})

async function run(action: () => Promise<unknown>) {
  busy.value = true
  const done = await game.attempt(async () => {
    await action()
    return true
  })
  busy.value = false
  if (done) emit('changed')
}
const grant = () => run(async () => {
  await api.grantPersonnel(props.building.id, count.value, picked.value)
  game.toast(`${count.value} ${count.value === 1 ? 'Person ist' : 'Personen sind'} da`)
})
const teach = () => run(async () => {
  const { count: taught } = await api.teachPersonnel(training.value, props.selected)
  game.toast(taught ? `${taught} ${taught === 1 ? 'Person hat' : 'Personen haben'} die Ausbildung jetzt` : 'Alle Ausgewählten haben diese Ausbildung schon')
})
</script>

<template>
  <section class="grant">
    <h4>Personal holen <span class="muted">Social-Media-Account</span></h4>
    <form @submit.prevent="grant">
      <label>Anzahl <input v-model.number="count" class="input" type="number" min="1" :max="Math.min(200, free)" required /></label>
      <fieldset v-if="useful.length">
        <legend>Ausbildungen, die alle davon haben</legend>
        <label v-for="t in useful" :key="t.key"><input v-model="picked" type="checkbox" :value="t.key" /> {{ t.name }}</label>
      </fieldset>
      <button class="btn btn-primary" :disabled="busy || !free">{{ free ? 'Auf die Wache holen' : 'Kein Platz mehr frei' }}</button>
    </form>
    <form v-if="useful.length" @submit.prevent="teach">
      <label>Ausgewählten geben
        <select v-model="training" class="input" required>
          <option value="" disabled>Ausbildung wählen</option>
          <option v-for="t in useful" :key="t.key" :value="t.key">{{ t.name }}</option>
        </select>
      </label>
      <button class="btn" :disabled="busy || !training || !selected.length">Ausbildung geben ({{ selected.length }})</button>
    </form>
  </section>
</template>

<style scoped>
.grant { display: grid; gap: 12px; margin: 0 10px 12px; padding: 12px; background: var(--surface-2); border-left: 3px solid var(--brand-red); }
h4 { margin: 0; font-size: 15px; }
h4 .muted { margin-left: 6px; font: 400 13px var(--font-body); }
form { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 10px; }
form > label { display: grid; gap: 4px; }
.input[type='number'] { width: 90px; }
fieldset { display: flex; flex: 1 1 100%; flex-wrap: wrap; gap: 4px 16px; margin: 0; padding: 0; border: 0; }
legend { padding: 0 0 4px; color: var(--text-muted); }
</style>
