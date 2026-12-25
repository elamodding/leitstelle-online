<script setup lang="ts">
import { computed } from 'vue'

/** Mehrfachauswahl. Gewählte Werte ohne passende Option bleiben sichtbar und erhalten. */
const props = defineProps<{ legend: string; options: { value: string; label: string }[] }>()
const model = defineModel<string[]>({ required: true })
const all = computed(() => [
  ...props.options,
  ...model.value.filter((v) => !props.options.some((o) => o.value === v)).map((v) => ({ value: v, label: v })),
])

function toggle(value: string) {
  model.value = model.value.includes(value) ? model.value.filter((v) => v !== value) : [...model.value, value]
}
</script>

<template>
  <fieldset>
    <legend>{{ legend }}</legend>
    <label v-for="option in all" :key="option.value" class="check">
      <input type="checkbox" :checked="model.includes(option.value)" @change="toggle(option.value)" /> {{ option.label }}
    </label>
    <span v-if="!all.length" class="muted">Keine Auswahl vorhanden.</span>
  </fieldset>
</template>

<style scoped>
fieldset { display: flex; flex-wrap: wrap; gap: 6px 14px; margin: 0; border: 1px solid var(--line); border-radius: var(--radius); }
legend { color: var(--text-muted); }
</style>
