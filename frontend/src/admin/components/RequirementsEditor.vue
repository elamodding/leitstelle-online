<script setup lang="ts">
import { useMissionChoices } from '@/lib/missionChoices'
import type { Org } from '@/lib/types'
import { ORG_LABEL } from '../content-labels'
import type { Requirement } from '../types'

/** Anforderungen eines Einsatzes. Ändert die übergebene Liste direkt. */
const model = defineModel<Requirement[]>({ required: true })
defineProps<{ title?: string }>()
const choices = useMissionChoices()

const TYPES: { key: Requirement['type']; label: string }[] = [
  { key: 'vehicle', label: 'Fahrzeug' },
  { key: 'personnel', label: 'Personal' },
  { key: 'capability', label: 'Ausstattung' },
  { key: 'training', label: 'Ausbildung' },
]
function capability(key: string, amount: number): Requirement {
  const known = choices.value.capabilities.find((c) => c.key === key)
  return { type: 'capability', key, label: known?.name ?? '', amount }
}
function create(type: Requirement['type']): Requirement {
  switch (type) {
    case 'vehicle': return { type, role: choices.value.roles[0]?.key ?? '', count: 1 }
    case 'personnel': return { type, org: 'fire', count: 6 }
    case 'capability': return capability(choices.value.capabilities[0]?.key ?? '', 1)
    case 'training': return { type, key: choices.value.trainings[0]?.key ?? '', count: 1 }
  }
}
/** Eine selbst eingegebene Bezeichnung bleibt beim Wechsel stehen, eine feste kommt mit. */
function pick(index: number, key: string) {
  const item = model.value[index]
  if (item?.type !== 'capability') return
  const next = capability(key, item.amount)
  model.value[index] = next.type === 'capability' && !next.label ? { ...next, label: item.label } : next
}
const orgs = Object.entries(ORG_LABEL) as [Org, string][]
</script>

<template>
  <fieldset class="list">
    <legend>{{ title ?? 'Anforderungen' }}</legend>
    <div v-for="(item, i) in model" :key="i" class="row">
      <select class="input" :value="item.type" aria-label="Art" @change="model[i] = create(($event.target as HTMLSelectElement).value as Requirement['type'])">
        <option v-for="type in TYPES" :key="type.key" :value="type.key">{{ type.label }}</option>
      </select>
      <select v-if="item.type === 'vehicle'" v-model="item.role" class="input" aria-label="Fahrzeug">
        <option v-for="role in choices.roles" :key="role.key" :value="role.key">{{ role.label }}</option>
      </select>
      <select v-else-if="item.type === 'personnel'" v-model="item.org" class="input" aria-label="Organisation">
        <option v-for="[key, label] in orgs" :key="key" :value="key">{{ label }}</option>
      </select>
      <select v-else-if="item.type === 'training'" v-model="item.key" class="input" aria-label="Ausbildung">
        <option v-for="training in choices.trainings" :key="training.key" :value="training.key">{{ training.name }}</option>
      </select>
      <template v-else>
        <select class="input" :value="item.key" aria-label="Ausstattung" @change="pick(i, ($event.target as HTMLSelectElement).value)">
          <option v-for="c in choices.capabilities" :key="c.key" :value="c.key">{{ c.name ?? c.key }}</option>
        </select>
        <input v-if="!choices.player" v-model.trim="item.label" class="input" placeholder="Bezeichnung, z. B. Liter Wasser" aria-label="Bezeichnung" required />
      </template>
      <input v-if="item.type === 'capability'" v-model.number="item.amount" class="input count" type="number" min="1" required aria-label="Menge" />
      <input v-else v-model.number="item.count" class="input count" type="number" min="1" required aria-label="Anzahl" />
      <button type="button" class="btn btn-small" aria-label="Anforderung entfernen" @click="model.splice(i, 1)">✕</button>
    </div>
    <p v-if="!model.length" class="muted">Keine Anforderungen.</p>
    <button type="button" class="btn btn-small add" @click="model.push(create('vehicle'))">Anforderung hinzufügen</button>
  </fieldset>
</template>

<style scoped>
.list { display: grid; gap: 6px; min-width: 0; margin: 0; padding: 8px 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 5px; font-weight: 600; }
.row { display: flex; flex-wrap: wrap; gap: 6px; }
.row .input { flex: 1 1 120px; width: auto; min-width: 0; padding: 5px 6px; }
.row .count { flex: 0 0 84px; }
@media (max-width: 560px) { .row .input { flex-basis: 84px; } .row .count { flex: 0 0 62px; } }
.add { justify-self: start; }
</style>
