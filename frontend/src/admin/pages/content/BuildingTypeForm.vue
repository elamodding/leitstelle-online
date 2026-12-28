<script setup lang="ts">
import { computed } from 'vue'
import type { BuildingData } from '../../content'
import { useAdmin } from '../../store'
import CheckList from './CheckList.vue'
import KeyPicker from './KeyPicker.vue'
import ClinicFields from './ClinicFields.vue'
import ExtensionFields from './ExtensionFields.vue'
import ListField from './ListField.vue'
import IconPicker from './IconPicker.vue'
import NumberField from './NumberField.vue'
import OrgSelect from './OrgSelect.vue'
import StartAreaFields from './StartAreaFields.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<BuildingData>({ required: true })
const admin = useAdmin()
const trainings = computed(() => (admin.choices?.trainings ?? [])
  .filter((t) => t.org === data.value.org).map((t) => ({ value: t.key, label: t.name })))

/** Andere Gebäude für „Braucht vorher dieses Gebäude“. */
const others = computed(() => (admin.choices?.buildingTypes ?? []).filter((b) => b.name !== data.value.name))

/** Nur Anhänger, für die hier ein erstes Fahrzeug bereitsteht. */
const trailers = computed(() => (admin.choices?.equipmentTypes ?? []).filter((e) => e.kind === 'TRAILER').map((e) => ({ value: e.key, label: e.name })))
function setFirstStation(on: boolean) {
  const { capacity } = data.value
  if (on) capacity.firstStation = true
  else {
    delete capacity.firstStation
    delete capacity.firstCost
    delete capacity.startEquipment
  }
}

const addStaff = () => (data.value.capacity.staff ??= []).push({ count: 1, trainings: [] })

function setVolunteerOption(on: boolean) {
  if (on) data.value.capacity.volunteerOption = true
  else delete data.value.capacity.volunteerOption
}
function setFreeStaff(on: boolean) {
  if (on) data.value.capacity.freeStaff = true
  else delete data.value.capacity.freeStaff
}

function setLevels(on: boolean) {
  if (on) data.value.capacity.levels = { max: 5, cost: 10000, minutes: 15 }
  else delete data.value.capacity.levels
}

function removeStaff(index: number) {
  data.value.capacity.staff?.splice(index, 1)
  if (!data.value.capacity.staff?.length) delete data.value.capacity.staff
}
</script>

<template>
  <div class="fields">
    <label class="field">Name <input v-model="data.name" class="input" /></label>
    <OrgSelect v-model="data.org" :locked="locked" />
    <NumberField v-model="data.cost" label="Baukosten in Credits" :min="0" />
    <NumberField v-model="data.baseSlots" label="Stellplätze auf Stufe 0" :min="0" />
    <NumberField v-model="data.capacity.buildMinutes" label="Bauzeit in Minuten" :min="0" />
    <IconPicker v-model="data.icon" />
  </div>
  <h3>Kapazitäten</h3>
  <div class="fields">
    <label class="field">Wer darf bauen
      <select v-model="data.capacity.owner" class="input">
        <option :value="undefined">Vorgabe (Spieler)</option>
        <option value="PLAYER">Spieler</option>
        <option value="ALLIANCE">Verbund</option>
        <option value="BOTH">Spieler und Verbund</option>
      </select>
    </label>
    <NumberField v-model="data.capacity.personnel" label="Personalplätze" :min="0" />
    <NumberField v-model="data.capacity.beds" label="Betten" :min="0" />
    <NumberField v-model="data.capacity.cells" label="Zellen" :min="0" />
    <NumberField v-model="data.capacity.classrooms" label="Lehrsäle" :min="0" />
    <NumberField v-model="data.capacity.seats" label="Plätze je Lehrsaal" :min="1" />
    <NumberField v-model="data.capacity.minBuildings" label="Ab eigenen Gebäuden" :min="0" />
    <label class="field">Braucht vorher dieses Gebäude
      <select v-model="data.capacity.needs" class="input">
        <option :value="undefined">keines</option>
        <option v-for="b in others" :key="b.key" :value="b.key">{{ b.name }}</option>
      </select>
    </label>
    <NumberField v-model="data.capacity.maxPerPlayer" label="Höchstens je Spieler, 0 = beliebig viele" :min="0" />
    <label class="field">Nötiges Gelände in 10 km Umkreis
      <select v-model="data.capacity.terrain" class="input">
        <option :value="undefined">keins</option>
        <option value="WATER">Gewässer</option>
        <option value="MOUNTAIN">Berge oder Felsen</option>
        <option value="COAST">Meeresküste</option>
      </select>
    </label>
    <label class="check"><input type="checkbox" :checked="data.capacity.volunteerOption" @change="setVolunteerOption(($event.target as HTMLInputElement).checked)" /> Ehrenamtlich oder hauptamtlich wählbar</label>
    <label class="check"><input type="checkbox" :checked="data.capacity.freeStaff" @change="setFreeStaff(($event.target as HTMLInputElement).checked)" /> Hauptamtliche kosten hier kein Gehalt</label>
    <label class="check"><input v-model="data.capacity.controlCenter" type="checkbox" /> Leitstelle, in der Disponenten arbeiten</label>
    <label v-if="data.capacity.beds" class="check"><input v-model="data.capacity.helipad" type="checkbox" /> Hubschrauber können hier ohne Ausbau landen</label>
    <ListField v-model="data.capacity.departments" label="Fachabteilungen" />
    <NumberField v-model="data.capacity.bonus" label="Aufschlag für deren Patienten in Prozent" :min="0" />
  </div>
  <ClinicFields v-if="data.capacity.beds" v-model="data.capacity.clinic" />
  <h3>Als allererstes Gebäude</h3>
  <p class="muted">Damit steht die Wache neuen Spielern zur Wahl, auch wenn sie sonst erst „Ab eigenen Gebäuden“ gebaut werden darf. Dafür braucht sie ein Fahrzeug mit dem Haken „Als erstes Fahrzeug beim Bau wählbar“. Wachen ohne diese Grenze stehen immer zur Wahl.</p>
  <label class="check"><input type="checkbox" :checked="data.capacity.firstStation" @change="setFirstStation(($event.target as HTMLInputElement).checked)" /> Neue Spieler dürfen damit anfangen</label>
  <template v-if="data.capacity.firstStation">
    <div class="fields"><NumberField v-model="data.capacity.firstCost" label="Baukosten als erstes Gebäude, leer = üblicher Preis" :min="0" /></div>
    <KeyPicker v-model="data.capacity.startEquipment" legend="Anhänger, die mit dem ersten Fahrzeug mitgekauft werden" :options="trailers" />
  </template>
  <h3>Ausbaustufen</h3>
  <label class="check"><input type="checkbox" :checked="!!data.capacity.levels" @change="setLevels(($event.target as HTMLInputElement).checked)" /> Ausbaubar, jede Stufe bringt einen Stellplatz</label>
  <template v-if="data.capacity.levels">
    <p class="muted">Kosten und Bauzeit gelten für Stufe 1. Stufe 2 kostet und dauert doppelt so viel, Stufe 3 dreimal so viel und so weiter.</p>
    <div class="fields">
      <NumberField v-model="data.capacity.levels.max" label="Höchste Stufe" :min="1" />
      <NumberField v-model="data.capacity.levels.cost" label="Kosten in Credits" :min="0" />
      <NumberField v-model="data.capacity.levels.minutes" label="Bauzeit in Minuten" :min="0" />
      <NumberField v-model="data.capacity.levels.personnel" label="Personalplätze je Stufe" :min="0" />
    </div>
  </template>
  <h3>Grundpersonal</h3>
  <div v-for="(group, i) in data.capacity.staff" :key="i" class="actions">
    <NumberField v-model="group.count" label="Personen" :min="1" />
    <CheckList v-model="group.trainings" legend="mit Ausbildungen" :options="trainings" />
    <button type="button" class="btn btn-small" @click="removeStaff(i)">Entfernen</button>
  </div>
  <div class="actions"><button type="button" class="btn btn-small" @click="addStaff">Personalgruppe hinzufügen</button></div>
  <StartAreaFields v-model="data.capacity.startAreas" :extensions="data.extensions" />
  <ExtensionFields :beds="!!data.capacity.beds" :center="!!data.capacity.controlCenter" v-model="data.extensions" />
</template>
