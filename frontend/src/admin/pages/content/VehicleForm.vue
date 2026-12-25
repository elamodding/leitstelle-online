<script setup lang="ts">
import { computed } from 'vue'
import type { VehicleData } from '../../content'
import { useAdmin } from '../../store'
import CapabilityFields from './CapabilityFields.vue'
import CheckList from './CheckList.vue'
import IconPicker from './IconPicker.vue'
import NumberField from './NumberField.vue'
import OrgSelect from './OrgSelect.vue'
import TrainingNeeds from './TrainingNeeds.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<VehicleData>({ required: true })
const admin = useAdmin()

/** Andere Organisationen nur, wo eine Erweiterung dieses Fahrzeug freischaltet. */
const buildings = computed(() => (admin.choices?.buildingTypes ?? [])
  .filter((b) => b.org === data.value.org || b.extensions.some((e) => e.unlocks.includes(data.value.key))).map((b) => ({ value: b.key, label: b.name })))
const trainings = computed(() => (admin.choices?.trainings ?? []).filter((t) => t.org === data.value.org))
const roles = computed(() => (admin.choices?.roles ?? []).map((r) => ({ value: r.key, label: r.label })))
</script>

<template>
  <div class="fields">
    <label class="field">Name <input v-model="data.name" class="input" /></label>
    <label class="field">Kurzname <input v-model="data.shortName" class="input" /></label>
    <OrgSelect v-model="data.org" :locked="locked" />
    <label class="field">Funkkennung <input v-model="data.radioCode" class="input" /><small>Mehrere mit Komma trennen, sie werden der Reihe nach vergeben.</small></label>
    <NumberField v-model="data.minCrew" label="Besatzung mindestens" :min="1" />
    <NumberField v-model="data.maxCrew" label="Besatzung höchstens" :min="1" />
    <NumberField v-model="data.speedFactor" label="Geschwindigkeitsfaktor" :min="0" step="any" />
    <NumberField v-model="data.cost" label="Kosten in Credits" :min="0" />
    <IconPicker v-model="data.icon" />
  </div>
  <CheckList v-model="data.allowedBuildings" legend="Erlaubte Gebäude" :options="buildings" />
  <CheckList :model-value="data.capabilities.roles ?? []" legend="Funktionen" :options="roles" @update:model-value="data.capabilities.roles = $event" />
  <CapabilityFields v-model="data.capabilities" />
  <TrainingNeeds v-model="data.requiredTrainings" :trainings="trainings" />
</template>
