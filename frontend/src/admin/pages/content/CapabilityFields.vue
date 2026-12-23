<script setup lang="ts">
import { computed, ref } from 'vue'
import { useAdmin } from '../../store'
import NumberField from './NumberField.vue'

/** Fähigkeiten außer den Funktionen: Name und Zahl, z. B. water 2000. */
const data = defineModel<{ roles?: string[]; [key: string]: unknown }>({ required: true })
const admin = useAdmin()
const name = ref('')
const keys = computed(() => Object.keys(data.value).filter((k) => k !== 'roles'))
const known = computed(() => [...new Set((admin.choices?.vehicleTypes ?? [])
  .flatMap((t) => Object.keys(t.capabilities)).filter((k) => k !== 'roles'))])

const amount = (key: string) => data.value[key] as number | undefined

function add() {
  const key = name.value.trim()
  if (!key || key === 'roles' || key in data.value) return
  data.value[key] = 1
  name.value = ''
}
</script>

<template>
  <h3>Fähigkeiten</h3>
  <div v-for="key in keys" :key="key" class="actions">
    <NumberField :model-value="amount(key)" :label="key" step="any" @update:model-value="data[key] = $event" />
    <button type="button" class="btn btn-small" :aria-label="`${key} entfernen`" @click="delete data[key]">Entfernen</button>
  </div>
  <div class="actions">
    <label class="field">Neue Fähigkeit
      <input v-model="name" class="input" list="capability-keys" @keydown.enter.prevent="add" />
    </label>
    <datalist id="capability-keys"><option v-for="key in known" :key="key" :value="key" /></datalist>
    <button type="button" class="btn btn-small" :disabled="!name.trim()" @click="add">Hinzufügen</button>
  </div>
</template>
