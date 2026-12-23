<script setup lang="ts">
import { computed } from 'vue'
import type { BuildingData } from '../../content'
import { useAdmin } from '../../store'
import CheckList from './CheckList.vue'
import ExtensionFields from './ExtensionFields.vue'
import ListField from './ListField.vue'
import IconPicker from './IconPicker.vue'
import NumberField from './NumberField.vue'
import OrgSelect from './OrgSelect.vue'

defineProps<{ locked: boolean }>()
const data = defineModel<BuildingData>({ required: true })
const admin = useAdmin()
const trainings = computed(() => (admin.choices?.trainings ?? [])
  .filter((t) => t.org === data.value.org).map((t) => ({ value: t.key, label: t.name })))

const addStaff = () => (data.value.capacity.staff ??= []).push({ count: 1, trainings: [] })

function setVolunteerOption(on: boolean) {
  if (on) data.value.capacity.volunteerOption = true
  else delete data.value.capacity.volunteerOption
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
    <NumberField v-model="data.baseSlots" label="Stellplätze" :min="0" />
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
    <label class="field">Nötiges Gelände in 10 km Umkreis
      <select v-model="data.capacity.terrain" class="input">
        <option :value="undefined">keins</option>
        <option value="WATER">Gewässer</option>
        <option value="MOUNTAIN">Berge oder Felsen</option>
        <option value="COAST">Meeresküste</option>
      </select>
    </label>
    <label class="check"><input type="checkbox" :checked="data.capacity.volunteerOption" @change="setVolunteerOption(($event.target as HTMLInputElement).checked)" /> Freiwillige oder Berufsfeuerwehr wählbar</label>
    <ListField v-model="data.capacity.departments" label="Fachabteilungen" />
  </div>
  <h3>Grundpersonal</h3>
  <div v-for="(group, i) in data.capacity.staff" :key="i" class="actions">
    <NumberField v-model="group.count" label="Personen" :min="1" />
    <CheckList v-model="group.trainings" legend="mit Ausbildungen" :options="trainings" />
    <button type="button" class="btn btn-small" @click="removeStaff(i)">Entfernen</button>
  </div>
  <div class="actions"><button type="button" class="btn btn-small" @click="addStaff">Personalgruppe hinzufügen</button></div>
  <ExtensionFields v-model="data.extensions" />
</template>
