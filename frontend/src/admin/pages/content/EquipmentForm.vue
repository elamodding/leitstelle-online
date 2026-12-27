<script setup lang="ts">
import { computed } from 'vue'
import { KIND_NAMES } from '@/lib/equipment'
import type { EquipmentData } from '../../content'
import { useAdmin } from '../../store'
import CapabilityFields from './CapabilityFields.vue'
import CheckList from './CheckList.vue'
import KeyPicker from './KeyPicker.vue'
import NumberField from './NumberField.vue'
import TrainingNeeds from './TrainingNeeds.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<EquipmentData>({ required: true })
const admin = useAdmin()

const buildings = computed(() => (admin.choices?.buildingTypes ?? []).filter((b) => b.baseSlots > 0 || data.value.allowedBuildings.includes(b.key))
  .map((b) => ({ value: b.key, label: b.name })))
const roles = computed(() => (admin.choices?.roles ?? []).map((r) => ({ value: r.key, label: r.label })))
const carriers = computed(() => admin.offers.filter((o) => !o.kind || (data.value.kind === 'MODULE' && o.kind === 'CONTAINER')))
</script>

<template>
  <div class="fields">
    <label class="field">Name <input v-model="data.name" class="input" /></label>
    <label class="field">Kurzname <input v-model="data.shortName" class="input" /></label>
    <label class="field">Art
      <select v-model="data.kind" class="input" :disabled="locked"><option v-for="(label, key) in KIND_NAMES" :key="key" :value="key">{{ label }}</option></select>
    </label>
    <NumberField v-model="data.cost" label="Kosten in Credits" :min="0" />
    <NumberField v-if="data.kind === 'MODULE'" v-model="data.size" label="Größe in Lagerplätzen" :min="1" />
    <NumberField v-model="data.minCrew" label="Wirkt ab so vielen Kräften im Fahrzeug" :min="0" />
  </div>
  <CheckList v-model="data.allowedBuildings" legend="Erlaubte Gebäude" :options="buildings" />
  <KeyPicker :model-value="data.carriers" legend="Wird mitgenommen von" :options="carriers" @update:model-value="data.carriers = $event ?? []" />
  <CheckList :model-value="data.capabilities.roles ?? []" legend="Funktionen, die das Fahrzeug dazubekommt" :options="roles" @update:model-value="data.capabilities.roles = $event" />
  <CheckList v-if="data.requiredTrainings.length" :model-value="data.capabilities.untrainedRoles ?? []" legend="Diese Funktionen bleiben, wenn der Besatzung nur die Ausbildung fehlt" :options="roles.filter((r) => data.capabilities.roles?.includes(r.value))" @update:model-value="data.capabilities.untrainedRoles = $event" />
  <CapabilityFields v-model="data.capabilities" equipment />
  <TrainingNeeds v-model="data.requiredTrainings" :trainings="admin.choices?.trainings ?? []" />
</template>
