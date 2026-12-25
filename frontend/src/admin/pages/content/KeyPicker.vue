<script setup lang="ts">
import { computed } from 'vue'

/** Liste von Schlüsseln, ausgewählt über ihren Namen. Unbekannte Schlüssel bleiben sichtbar und erhalten. */
const props = defineProps<{ legend: string; options: { value: string; label: string }[] }>()
const model = defineModel<string[] | undefined>()
const labelOf = (key: string) => props.options.find((o) => o.value === key)?.label ?? key
const open = computed(() => props.options.filter((o) => !model.value?.includes(o.value)))

function add(event: Event) {
  const select = event.target as HTMLSelectElement
  if (select.value) model.value = [...(model.value ?? []), select.value]
  select.value = ''
}
function remove(key: string) {
  const rest = (model.value ?? []).filter((k) => k !== key)
  model.value = rest.length ? rest : undefined
}
</script>

<template>
  <fieldset>
    <legend>{{ legend }}</legend>
    <button v-for="key in model" :key="key" type="button" class="btn btn-small" :title="key" :aria-label="`${labelOf(key)} entfernen`" @click="remove(key)">{{ labelOf(key) }} ×</button>
    <select class="input" :aria-label="`${legend}: hinzufügen`" @change="add">
      <option value="">Hinzufügen …</option>
      <option v-for="o in open" :key="o.value" :value="o.value">{{ o.label }}</option>
    </select>
  </fieldset>
</template>

<style scoped>
fieldset { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; min-width: 0; margin: 0; border: 1px solid var(--line); border-radius: var(--radius); }
legend { color: var(--text-muted); }
.input { width: auto; max-width: 100%; }
</style>
