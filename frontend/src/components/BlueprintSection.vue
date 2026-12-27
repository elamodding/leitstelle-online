<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { dependsOn, givesRoom } from '@/lib/takeover'
import type { Building } from '@/lib/types'
import { useBlueprints } from '@/lists'

/** Stand des Bauplans, mit dem diese Wache von selbst wächst. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const blueprints = useBlueprints()
const plan = computed(() => blueprints.data?.find((p) => p.buildingId === props.building.id))
const type = computed(() => game.buildingType.get(props.building.typeId))
const nameOf = (key: string) => [...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === key)?.shortName ?? key

const extensionName = (key: string) => type.value?.extensions.find((e) => e.key === key)?.name ?? key

const open = computed(() => {
  const p = plan.value
  if (!p) return []
  const busy = (key?: string) => props.building.constructions.some((c) => (key ? c.key === key : c.kind === 'LEVEL'))
  return [
    ...(props.building.level < p.level ? [{ key: 'level', name: `Ausbaustufe ${p.level}`, state: `jetzt ${props.building.level}`, busy: busy() }] : []),
    ...p.extensions.filter((e) => !props.building.extensions.includes(e)).map((e) => ({ key: e, name: extensionName(e), state: busy(e) ? 'im Bau' : '', busy: busy(e) })),
    ...p.items.filter((i) => i.left).map((i) => ({ key: i.key, name: nameOf(i.key), state: i.count > 1 ? `${i.count - i.left} von ${i.count} da` : '', busy: false })),
  ]
})
/** Wie viel vom Ganzen steht, jede Stufe, Erweiterung und jedes Fahrzeug zählt gleich. */
const progress = computed(() => {
  const p = plan.value
  if (!p) return { done: 0, total: 0 }
  const total = p.level + p.extensions.length + p.items.reduce((sum, i) => sum + i.count, 0)
  const left = Math.max(0, p.level - props.building.level) + p.extensions.filter((e) => !props.building.extensions.includes(e)).length + p.items.reduce((sum, i) => sum + i.left, 0)
  return { done: total - left, total }
})
const keep = ref(0)
watch(() => plan.value?.keep, (value) => (keep.value = value ?? 0), { immediate: true })
const working = ref(false)
/** Der Schritt, bei dem noch nachgefragt wird, weil mehr mit wegfällt. */
const asking = ref<{ key: string; also: string }>()
function skip(key: string) {
  const lost = plan.value && type.value ? dependsOn(key, plan.value, props.building, type.value) : []
  const names = lost.map((k) => type.value!.extensions.some((e) => e.key === k) ? extensionName(k) : nameOf(k)).join(', ')
  const also = [names && `Damit fällt auch weg: ${names}.`, plan.value && type.value && givesRoom(key, plan.value, type.value) && 'Danach fehlen vielleicht Stellplätze. Fahrzeuge ohne Platz lässt du dann auch weg.'].filter(Boolean).join(' ')
  if (also && asking.value?.key !== key) {
    asking.value = { key, also }
    return
  }
  asking.value = undefined
  act(() => api.skipBlueprintStep(plan.value!.id, key))
}
const state = computed(() => {
  if (!game.has('blueprints')) return 'Ruht, weil die Funktion gerade abgeschaltet ist.'
  return plan.value?.paused ? 'Angehalten. Laufende Bauarbeiten werden noch fertig.' : plan.value?.note || 'Läuft von selbst weiter, auch wenn du nicht spielst.'
})
const cancelling = ref(false)
async function act(action: Parameters<typeof blueprints.change>[0]) {
  working.value = true
  await blueprints.change(action)
  working.value = false
  cancelling.value = false
}
const save = (paused: boolean) => act(() => api.changeBlueprint(plan.value!.id, paused, Math.max(0, Math.round(keep.value || 0))))
</script>

<template>
  <section v-if="plan" class="plan">
    <h3>Bauplan <small>{{ progress.done }} von {{ progress.total }} fertig</small></h3>
    <div class="bar" role="progressbar" aria-label="Fortschritt des Bauplans" aria-valuemin="0" :aria-valuemax="progress.total" :aria-valuenow="progress.done"><span :style="{ width: `${(progress.done / Math.max(1, progress.total)) * 100}%` }" /></div>
    <p role="status">{{ state }} Der Rest kostet noch {{ formatNumber(plan.cost) }} Credits.</p>
    <details>
      <summary>Was noch fehlt</summary>
      <ul>
        <li v-for="o in open" :key="o.key"><span>{{ o.name }} <small class="muted">{{ o.state }}</small><small v-if="asking?.key === o.key" class="also" role="alert">{{ asking.also }}</small></span>
          <button v-if="!o.busy" class="btn btn-small btn-quiet" :disabled="working" :aria-label="`${o.name} weglassen`" @click="skip(o.key)" @blur="asking = undefined">{{ asking?.key === o.key ? 'Trotzdem weglassen' : 'Weglassen' }}</button></li>
      </ul>
      <form @submit.prevent="save(plan.paused)"><label>Diese Credits sollen immer übrig bleiben <input v-model.number="keep" class="input" type="number" min="0" step="1000" /></label><button class="btn btn-small" :disabled="working || keep === plan.keep">Speichern</button></form>
    </details>
    <div class="buttons">
      <button class="btn btn-small" :disabled="working" @click="save(!plan.paused)">{{ plan.paused ? 'Weiterbauen' : 'Anhalten' }}</button>
      <button class="btn btn-small" :disabled="working" @click="cancelling ? act(() => api.cancelBlueprint(plan!.id)) : (cancelling = true)" @blur="cancelling = false">{{ cancelling ? 'Wirklich abbrechen? Gebautes bleibt.' : 'Plan abbrechen' }}</button>
    </div>
  </section>
</template>

<style scoped>
.plan { display: grid; gap: 8px; margin: 0; padding: 14px 16px; border-bottom: 1px solid var(--line); }
h3 { margin: 0; font-size: 17px; }
h3 small { color: var(--text-muted); font: 400 13px var(--font-body); }
p { margin: 0; }
.bar { height: 6px; background: var(--surface-3); border-radius: 3px; overflow: hidden; }
.bar span { display: block; height: 100%; background: var(--accent); transition: width var(--calm) var(--ease); }
summary { cursor: pointer; font-weight: 600; }
ul { margin: 6px 0 10px; padding: 0; list-style: none; }
li { display: flex; justify-content: space-between; align-items: center; gap: 10px; min-height: 34px; border-bottom: 1px solid var(--line); }
li { overflow-wrap: anywhere; }
.also { display: block; }
form { display: flex; flex-wrap: wrap; align-items: end; gap: 8px; }
label { display: grid; gap: 4px; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
