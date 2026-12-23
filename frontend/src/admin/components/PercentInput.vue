<script setup lang="ts">
/** Anteil von 0 bis 1, angezeigt und eingegeben in Prozent. */
defineProps<{ label: string; min?: number }>()
const model = defineModel<number>({ required: true })

function update(event: Event) {
  const value = (event.target as HTMLInputElement).valueAsNumber
  if (!Number.isNaN(value)) model.value = Math.round(value * 10) / 1000
}
</script>

<template>
  <label class="field">{{ label }} in %
    <input class="input" type="number" :min="min ?? 0" max="100" step="any" required :value="Math.round(model * 1000) / 10" @change="update" />
  </label>
</template>
