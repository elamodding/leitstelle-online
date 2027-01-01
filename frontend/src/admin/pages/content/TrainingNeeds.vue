<script setup lang="ts">
import type { Training } from '@/lib/types'
import NumberField from './NumberField.vue'

/** Ausbildungen, die eine Besatzung haben muss, oder mit anderem Titel solche, die jemand mitbringt. */
const props = withDefaults(defineProps<{ trainings: Training[]; title?: string }>(), { title: 'Nötige Ausbildungen' })
const needs = defineModel<{ key: string; count?: number }[]>({ required: true })
const add = () => { needs.value = [...needs.value, { key: props.trainings[0]?.key ?? '', count: 1 }] }
</script>

<template>
  <h3>{{ title }}</h3>
  <div v-for="(need, i) in needs" :key="i" class="actions">
    <select v-model="need.key" class="input pick" aria-label="Ausbildung">
      <option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option>
      <option v-if="!trainings.some((t) => t.key === need.key)" :value="need.key">{{ need.key }}</option>
    </select>
    <NumberField v-model="need.count" label="Personen" :min="1" />
    <button type="button" class="btn btn-small" @click="needs.splice(i, 1)">Entfernen</button>
  </div>
  <div class="actions"><button type="button" class="btn btn-small" :disabled="!trainings.length" @click="add">Ausbildung hinzufügen</button></div>
</template>

<style scoped>
.pick { width: auto; }
</style>
