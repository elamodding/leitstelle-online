<script setup lang="ts">
import { computed, ref } from 'vue'
import { useAdmin } from '../../store'
import NumberField from './NumberField.vue'

/** Fähigkeiten außer den Funktionen: Name und Zahl, z. B. water 2000. */
const FIXED = new Set(['roles', 'air', 'speedKmh', 'callsign', 'starter'])
const data = defineModel<{ roles?: string[]; [key: string]: unknown }>({ required: true })
const admin = useAdmin()
const name = ref('')
const keys = computed(() => Object.keys(data.value).filter((k) => !FIXED.has(k)))
const known = computed(() => [...new Set((admin.choices?.vehicleTypes ?? [])
  .flatMap((t) => Object.keys(t.capabilities)).filter((k) => !FIXED.has(k)))])

function setAirborne(airborne: boolean) {
  if (airborne) Object.assign(data.value, { air: true, speedKmh: 220 })
  else {
    delete data.value.air
    delete data.value.speedKmh
  }
}

function setStarter(on: boolean) {
  if (on) data.value.starter = true
  else delete data.value.starter
}

const amount = (key: string) => data.value[key] as number | undefined

function setCallsign(group: string) {
  if (group) data.value.callsign = group
  else delete data.value.callsign
}

function add() {
  const key = name.value.trim()
  if (!key || FIXED.has(key) || key in data.value) return
  data.value[key] = 1
  name.value = ''
}
</script>

<template>
  <h3>Fähigkeiten</h3>
  <div class="actions">
    <label class="check"><input type="checkbox" :checked="data.air === true" @change="setAirborne(($event.target as HTMLInputElement).checked)" /> Luftfahrzeug, fliegt in gerader Linie</label>
    <label class="check"><input type="checkbox" :checked="data.starter === true" @change="setStarter(($event.target as HTMLInputElement).checked)" /> Als erstes Fahrzeug beim Bau wählbar</label>
    <NumberField v-if="data.air" :model-value="amount('speedKmh')" label="Fluggeschwindigkeit in km/h" :min="50" @update:model-value="data.speedKmh = $event" />
    <label class="field">Funkrufname nach Muster für
      <select class="input" :value="data.callsign ?? ''" @change="setCallsign(($event.target as HTMLSelectElement).value)">
        <option value="">die Organisation</option>
        <option value="seg">SEG und Betreuung</option>
        <option value="air">Rettungshubschrauber</option>
        <option value="police-air">Polizeihubschrauber</option>
      </select>
    </label>
  </div>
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
