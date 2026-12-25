<script setup lang="ts">
import { computed } from 'vue'
import type { TrainingData } from '../../content'
import { useAdmin } from '../../store'
import KeyPicker from './KeyPicker.vue'
import NumberField from './NumberField.vue'
import OrgSelect from './OrgSelect.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<TrainingData>({ required: true })
const admin = useAdmin()
const schools = computed(() => (admin.choices?.buildingTypes ?? [])
  .filter((b) => b.org === data.value.org && b.capacity.classrooms + b.extensions.reduce((n, e) => n + e.classrooms, 0) > 0))
const others = computed(() => (admin.choices?.trainings ?? []).filter((t) => t.name !== data.value.name).map((t) => ({ value: t.key, label: t.name })))
</script>

<template>
  <div class="fields">
    <label class="field">Name <input v-model="data.name" class="input" /></label>
    <OrgSelect v-model="data.org" :locked="locked" />
    <NumberField v-model="data.durationMinutes" label="Dauer in Minuten (30 bis 720)" :min="30" :max="720" />
    <NumberField v-model="data.cost" label="Kosten je Teilnehmer" :min="0" />
    <label class="field">Schule
      <select v-model="data.school" class="input">
        <option value="" disabled>Bitte wählen</option>
        <option v-for="school in schools" :key="school.key" :value="school.key">{{ school.name }}</option>
        <option v-if="data.school && !schools.some((s) => s.key === data.school)" :value="data.school">{{ data.school }}</option>
      </select>
    </label>
    <KeyPicker v-model="data.requires" class="full" legend="Vorher nötige Lehrgänge" :options="others" />
    <label class="field full">Beschreibung <textarea v-model="data.description" class="input" /></label>
  </div>
</template>
