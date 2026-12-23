<script setup lang="ts">
/** Zahlenfeld. Leer bedeutet: Das Feld fehlt im Eintrag. */
defineProps<{ label: string; min?: number; max?: number; step?: number | 'any' }>()
const model = defineModel<number | undefined>()

function input(event: Event) {
  const value = (event.target as HTMLInputElement).valueAsNumber
  model.value = Number.isNaN(value) ? undefined : value
}
</script>

<template>
  <label class="field">{{ label }} <input class="input" type="number" :value="model" :min="min" :max="max" :step="step ?? 1" @input="input" /></label>
</template>
