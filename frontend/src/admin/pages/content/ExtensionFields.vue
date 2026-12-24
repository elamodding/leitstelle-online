<script setup lang="ts">
import type { ExtensionData } from '../../content'
import ListField from './ListField.vue'
import NumberField from './NumberField.vue'

const extensions = defineModel<ExtensionData[]>({ required: true })
const add = () => extensions.value.push({ key: '', name: '', cost: 0 })
</script>

<template>
  <h3>Erweiterungen</h3>
  <p class="muted">Von Spielern schon gebaute Erweiterungen lassen sich nicht entfernen.</p>
  <fieldset v-for="(extension, i) in extensions" :key="i" class="fields">
    <legend>{{ extension.name || 'Neue Erweiterung' }}</legend>
    <label class="field">Schlüssel <input v-model="extension.key" class="input" /></label>
    <label class="field">Name <input v-model="extension.name" class="input" /></label>
    <NumberField v-model="extension.cost" label="Kosten" :min="0" />
    <NumberField v-model="extension.minutes" label="Bauzeit in Minuten" :min="0" />
    <NumberField v-model="extension.slots" label="Stellplätze" :min="0" />
    <NumberField v-model="extension.personnel" label="Personalplätze" :min="0" />
    <NumberField v-model="extension.beds" label="Betten" :min="0" />
    <NumberField v-model="extension.cells" label="Zellen" :min="0" />
    <NumberField v-model="extension.classrooms" label="Lehrsäle" :min="0" />
    <ListField v-model="extension.departments" label="Fachabteilungen" />
    <NumberField v-model="extension.bonus" label="Aufschlag für deren Patienten in Prozent" :min="0" />
    <NumberField v-model="extension.premium" label="Preis in Premiumwährung (leer: nur Credits)" :min="0" />
    <NumberField v-model="extension.perBuildings" label="Nur in jedem x-ten Gebäude dieser Art" :min="0" />
    <NumberField v-model="extension.minBeds" label="Ab so vielen Betten" :min="0" />
    <ListField v-model="extension.requires" label="Vorher nötige Erweiterungen (Schlüssel, stehen weiter oben)" />
    <div class="actions full"><button type="button" class="btn btn-small" @click="extensions.splice(i, 1)">Erweiterung entfernen</button></div>
  </fieldset>
  <div class="actions"><button type="button" class="btn btn-small" @click="add">Erweiterung hinzufügen</button></div>
</template>

<style scoped>
fieldset { margin: 0; border: 1px solid var(--line); border-radius: 4px; }
</style>
