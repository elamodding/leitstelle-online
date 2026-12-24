<script setup lang="ts">
import { computed } from 'vue'
import type { BuildingData, ExtensionData } from '../../content'
import { useAdmin } from '../../store'
import KeyPicker from './KeyPicker.vue'

/** Fachbereiche, von denen ein Spieler beim Bau einen wählt. */
defineProps<{ extensions: ExtensionData[] }>()
const areas = defineModel<BuildingData['capacity']['startAreas']>()
const admin = useAdmin()
const vehicles = computed(() => (admin.choices?.vehicleTypes ?? []).filter((v) => v.capabilities.starter).map((v) => ({ value: v.key, label: v.name })))

const add = () => (areas.value = [...(areas.value ?? []), { key: '', name: '' }])
function remove(index: number) {
  const rest = (areas.value ?? []).filter((_, i) => i !== index)
  areas.value = rest.length ? rest : undefined
}
</script>

<template>
  <h3>Fachbereiche zum Start</h3>
  <p class="muted">Beim Bau wählt der Spieler einen davon und dazu ein Fahrzeug. Die Erweiterung ist im ersten Gebäude dieser Art schon gebaut. Zur Wahl stehen Fahrzeuge mit dem Haken „Als erstes Fahrzeug beim Bau wählbar“. Ohne Fachbereiche gibt es alle davon, die in dieses Gebäude passen.</p>
  <div v-for="(area, i) in areas" :key="i" class="actions">
    <label class="field">Schlüssel <input v-model="area.key" class="input" /></label>
    <label class="field">Name <input v-model="area.name" class="input" maxlength="80" /></label>
    <label class="field">Beschreibung <input class="input" maxlength="200" :value="area.text ?? ''" @change="area.text = ($event.target as HTMLInputElement).value.trim() || undefined" /></label>
    <label class="field">Erweiterung, die dabei ist
      <select v-model="area.extension" class="input">
        <option :value="undefined">keine</option>
        <option v-for="e in extensions" :key="e.key" :value="e.key">{{ e.name }}</option>
      </select>
    </label>
    <KeyPicker v-model="area.vehicles" legend="Fahrzeuge zur Wahl" :options="vehicles" />
    <button type="button" class="btn btn-small" @click="remove(i)">Entfernen</button>
  </div>
  <div class="actions"><button type="button" class="btn btn-small" @click="add">Fachbereich hinzufügen</button></div>
</template>
