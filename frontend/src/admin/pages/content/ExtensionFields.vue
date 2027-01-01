<script setup lang="ts">
import { computed } from 'vue'
import type { ExtensionData } from '../../content'
import { useAdmin } from '../../store'
import ClinicFields from './ClinicFields.vue'
import ControlFields from './ControlFields.vue'
import KeyPicker from './KeyPicker.vue'
import ListField from './ListField.vue'
import NumberField from './NumberField.vue'
import TrainingNeeds from './TrainingNeeds.vue'

/** @param beds Das Gebäude hat Betten, dann können Erweiterungen zum Klinikbetrieb beitragen.
 * @param center Das Gebäude ist eine Leitstelle, dann können sie Disponenten ausstatten. */
defineProps<{ beds?: boolean; center?: boolean }>()
const extensions = defineModel<ExtensionData[]>({ required: true })
const admin = useAdmin()
const sameList = computed(() => extensions.value.map((e) => ({ value: e.key, label: e.name || e.key })))
const series = computed(() => [...new Set(extensions.value.flatMap((e) => e.series ?? []))])
const schools = computed(() => (admin.choices?.buildingTypes ?? []).filter((b) => b.capacity.classrooms > 0))
const addBay = (extension: ExtensionData) => (extension.bays ??= []).push({ count: 1, types: [] })
function removeBay(extension: ExtensionData, index: number) {
  extension.bays?.splice(index, 1)
  if (!extension.bays?.length) delete extension.bays
}
const add = () => extensions.value.push({ key: '', name: '', cost: 0 })
</script>

<template>
  <h3>Erweiterungen</h3>
  <p class="muted">Von Spielern schon gebaute Erweiterungen lassen sich nicht entfernen.</p>
  <fieldset v-for="(extension, i) in extensions" :key="i" class="fields">
    <legend>{{ extension.name || 'Neue Erweiterung' }}</legend>
    <label class="field">Schlüssel <input v-model="extension.key" class="input" /></label>
    <label class="field">Name <input v-model="extension.name" class="input" /></label>
    <label class="field">Block im Ausbau
      <input :value="extension.series" class="input" maxlength="60" list="extension-series" placeholder="steht einzeln" @input="extension.series = ($event.target as HTMLInputElement).value.trim() || undefined" />
      <small>Erweiterungen mit demselben Blocknamen sind die Stufen eines Blocks, in der Reihenfolge dieser Liste.</small>
    </label>
    <NumberField v-model="extension.cost" label="Kosten" :min="0" />
    <NumberField v-model="extension.minutes" label="Bauzeit in Minuten" :min="0" />
    <NumberField v-model="extension.slots" label="Stellplätze" :min="0" />
    <NumberField v-model="extension.personnel" label="Personalplätze" :min="0" />
    <NumberField v-model="extension.staff" label="Personen, die damit anfangen" :min="0" />
    <NumberField v-model="extension.beds" label="Betten" :min="0" />
    <NumberField v-model="extension.cells" label="Zellen" :min="0" />
    <NumberField v-model="extension.classrooms" label="Lehrsäle" :min="0" />
    <ListField v-model="extension.departments" label="Fachabteilungen" />
    <NumberField v-model="extension.bonus" label="Aufschlag für deren Patienten in Prozent" :min="0" />
    <NumberField v-model="extension.perBuildings" label="Nur in jedem x-ten Gebäude dieser Art" :min="0" />
    <NumberField v-model="extension.minBeds" label="Ab so vielen Betten" :min="0" />
    <NumberField v-model="extension.storage" label="Lagerplätze für Rollcontainer" :min="0" />
    <NumberField v-model="extension.extraRadius" label="Größerer Einsatzradius in Metern" :min="0" />
    <NumberField v-model="extension.extraMissions" label="Einsätze mehr zugleich" :min="0" />
    <NumberField v-model="extension.refitPlaces" label="Fahrzeuge zugleich umrüsten" :min="0" />
    <label class="field">Pflege für Einsätze in der Umgebung
      <select v-model="extension.care" class="input">
        <option :value="undefined">keine</option>
        <option value="HOSES">Schläuche: Arbeit geht schneller</option>
        <option value="BREATHING">Atemschutz: mehr Credits</option>
      </select>
    </label>
    <label class="field">Bringt Einsätze wie
      <select v-model="extension.countsAs" class="input">
        <option :value="undefined">keine zusätzlichen</option>
        <option v-for="t in admin.choices?.buildingTypes.filter((b) => b.baseSlots > 0)" :key="t.key" :value="t.key">{{ t.name }}</option>
      </select>
    </label>
    <label class="field">Bietet auch Lehrgänge der
      <select v-model="extension.teaches" class="input">
        <option :value="undefined">keiner weiteren Schule</option>
        <option v-for="t in schools" :key="t.key" :value="t.key">{{ t.name }}</option>
      </select>
    </label>
    <label class="field">Beschränkt die Wache auf Einsätze der Erweiterung
      <select v-model="extension.specialization" class="input">
        <option :value="undefined">nein</option>
        <option v-for="o in sameList.filter((e) => e.value !== extension.key)" :key="o.value" :value="o.value">{{ o.label }}</option>
      </select>
    </label>
    <label v-if="extension.slots" class="check full"><input v-model="extension.flexible" type="checkbox" /> Ihre Stellplätze nehmen auch Anhänger und Abrollbehälter auf</label>
    <label class="check full"><input v-model="extension.controlCenter" type="checkbox" /> Leitstelle in der Wache, in der Disponenten arbeiten</label>
    <label class="check full"><input v-model="extension.atBuild" type="checkbox" /> Art der Wache: nur beim Bau wählbar, nicht im Ausbau. Der Preis kommt zum Gebäude dazu, gebaut wird so lange wie das Längere von beiden</label>
    <label v-if="beds" class="check full"><input v-model="extension.helipad" type="checkbox" /> Landeplatz: Hubschrauber können Patienten herbringen</label>
    <ClinicFields v-if="beds" v-model="extension.clinic" />
    <ControlFields v-if="center || extensions.some((e) => e.controlCenter)" v-model="extension.control" />
    <KeyPicker v-model="extension.requires" class="full" legend="Vorher nötige Erweiterungen (stehen weiter oben)" :options="sameList.slice(0, i)" />
    <KeyPicker v-model="extension.unlocks" class="full" legend="Schaltet Fahrzeuge und Ausrüstung frei" :options="admin.offers" />
    <div v-for="(bay, n) in extension.bays" :key="n" class="actions full">
      <NumberField v-model="bay.count" label="Eigene Plätze" :min="1" />
      <KeyPicker :model-value="bay.types" legend="nur für" :options="admin.offers.filter((o) => o.kind !== 'MODULE')" @update:model-value="bay.types = $event ?? []" />
      <button type="button" class="btn btn-small" @click="removeBay(extension, n)">Plätze entfernen</button>
    </div>
    <div class="full">
      <TrainingNeeds :model-value="extension.trained ?? []" title="Leute der Wache, die damit eine Ausbildung bekommen" :trainings="admin.choices?.trainings ?? []" @update:model-value="extension.trained = $event" />
    </div>
    <div class="actions full"><button type="button" class="btn btn-small" @click="addBay(extension)">Eigene Plätze hinzufügen</button><button type="button" class="btn btn-small" @click="extensions.splice(i, 1)">Erweiterung entfernen</button></div>
  </fieldset>
  <datalist id="extension-series"><option v-for="name in series" :key="name" :value="name" /></datalist>
  <div class="actions"><button type="button" class="btn btn-small" @click="add">Erweiterung hinzufügen</button></div>
</template>

<style scoped>
fieldset { margin: 0; border: 1px solid var(--line); border-radius: var(--radius); }
</style>
