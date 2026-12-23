<script setup lang="ts">
import { computed } from 'vue'
import type { VehicleData } from '../../content'
import { useAdmin } from '../../store'
import CapabilityFields from './CapabilityFields.vue'
import CheckList from './CheckList.vue'
import NumberField from './NumberField.vue'
import OrgSelect from './OrgSelect.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<VehicleData>({ required: true })
const admin = useAdmin()

const buildings = computed(() => (admin.choices?.buildingTypes ?? [])
  .filter((b) => b.org === data.value.org).map((b) => ({ value: b.key, label: b.name })))
const trainings = computed(() => (admin.choices?.trainings ?? []).filter((t) => t.org === data.value.org))
const roles = computed(() => (admin.choices?.roles ?? []).map((r) => ({ value: r.key, label: r.label })))

const addTraining = () => data.value.requiredTrainings.push({ key: trainings.value[0]?.key ?? '', count: 1 })
</script>

<template>
  <div class="fields">
    <label class="field">Name <input v-model="data.name" class="input" /></label>
    <label class="field">Kurzname <input v-model="data.shortName" class="input" /></label>
    <OrgSelect v-model="data.org" :locked="locked" />
    <label class="field">Funkkennung <input v-model="data.radioCode" class="input" /></label>
    <NumberField v-model="data.minCrew" label="Besatzung mindestens" :min="1" />
    <NumberField v-model="data.maxCrew" label="Besatzung höchstens" :min="1" />
    <NumberField v-model="data.speedFactor" label="Geschwindigkeitsfaktor" :min="0" step="any" />
    <NumberField v-model="data.cost" label="Kosten in Credits" :min="0" />
    <label class="field">Icon <input v-model="data.icon" class="input" /></label>
  </div>
  <CheckList v-model="data.allowedBuildings" legend="Erlaubte Gebäude" :options="buildings" />
  <CheckList :model-value="data.capabilities.roles ?? []" legend="Funktionen" :options="roles" @update:model-value="data.capabilities.roles = $event" />
  <CapabilityFields v-model="data.capabilities" />
  <h3>Nötige Ausbildungen</h3>
  <div v-for="(need, i) in data.requiredTrainings" :key="i" class="actions">
    <select v-model="need.key" class="input pick" aria-label="Ausbildung">
      <option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
      <option v-if="!trainings.some((t) => t.key === need.key)" :value="need.key">{{ need.key }}</option>
    </select>
    <NumberField v-model="need.count" label="Personen" :min="1" />
    <button type="button" class="btn btn-small" @click="data.requiredTrainings.splice(i, 1)">Entfernen</button>
  </div>
  <div class="actions"><button type="button" class="btn btn-small" :disabled="!trainings.length" @click="addTraining">Ausbildung hinzufügen</button></div>
</template>

<style scoped>
.pick { width: auto; }
</style>
