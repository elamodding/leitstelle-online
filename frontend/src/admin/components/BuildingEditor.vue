<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useTemplateRef, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import type { Building, Vehicle } from '@/lib/types'
import { adminApi } from '../api'
import { fits, openRow, usePart } from '../lists'
import { useAdmin } from '../store'
import BuildingCreate from './building/BuildingCreate.vue'
import BuildingDetail from './building/BuildingDetail.vue'
import EquipmentList from './building/EquipmentList.vue'
import VehicleList from './building/VehicleList.vue'
import ConfirmButton from './ConfirmButton.vue'
import MoreButton from './MoreButton.vue'

const RELOAD_MS = 3000
/** Gebäude eines Spielers oder Verbunds samt Fahrzeugen. Genau eines von `userId` und `allianceId` ist gesetzt. */
const props = defineProps<{
  buildings: Building[]
  vehicles?: Vehicle[]
  userId?: number
  allianceId?: number
  editable: boolean
  /** Beginnt mit der Liste aller Fahrzeuge statt der Gebäude. */
  showVehicles?: boolean
}>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const selectedId = ref<number>()
const creating = ref(false)
const selected = computed(() => props.buildings.find((b) => b.id === selectedId.value))
/** Verbundsgebäude haben weder Fahrzeuge noch Personal. */
const stations = computed(() => props.allianceId === undefined)
const vehicleCount = computed(() => {
  const counts = new Map<number, number>()
  props.vehicles?.forEach((v) => counts.set(v.buildingId, (counts.get(v.buildingId) ?? 0) + 1))
  return counts
})
const search = ref('')
const list = ref<'buildings' | 'vehicles'>(props.showVehicles ? 'vehicles' : 'buildings')
watch(() => props.showVehicles, (value) => (list.value = value ? 'vehicles' : 'buildings'))
const typeName = (building: Building) => admin.buildingType.get(building.typeId)?.name ?? String(building.typeId)
const foundBuildings = computed(() => props.buildings.filter((b) => fits(search.value, b.name, typeName(b), b.place)))
const homes = computed(() => new Map(props.buildings.map((b) => [b.id, b])))
const foundVehicles = computed(() => (props.vehicles ?? []).filter((v) => fits(search.value, v.callsign, admin.vehicleType.get(v.typeId)?.shortName, admin.vehicleType.get(v.typeId)?.name, homes.value.get(v.buildingId)?.name)))
const { part: shownBuildings, rest: restBuildings, step, more: moreBuildings } = usePart(() => foundBuildings.value, 50, () => search.value)
const { part: shownVehicles, rest: restVehicles, more: moreVehicles } = usePart(() => foundVehicles.value, 50, () => search.value)

const opened = useTemplateRef('opened')
/** Die Einzelheiten stehen unter der Liste, bei langen Listen sonst außer Sicht. */
async function show(id: number) {
  selectedId.value = id
  await nextTick()
  opened.value?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
}

const toggle = (id: number) => (id === selectedId.value ? (selectedId.value = undefined) : void show(id))

function created(id: number) {
  creating.value = false
  selectedId.value = id
  emit('changed')
}

let reload: ReturnType<typeof setTimeout> | undefined
onBeforeUnmount(() => clearTimeout(reload))
/** Läuft als Massenaktion im Hintergrund, die Liste zeigt es kurz danach. */
async function bringHome() {
  if (props.userId === undefined) return
  const userIds = [props.userId]
  if (!(await admin.run('Alle Fahrzeuge werden zurückgeholt', () => adminApi.startBulk({ action: 'VEHICLES', userIds, amount: 0, text: 'Von der Spielerseite' })))) return
  clearTimeout(reload)
  reload = setTimeout(() => emit('changed'), RELOAD_MS)
}

function deleted() {
  selectedId.value = undefined
  emit('changed')
}
</script>

<template>
  <div class="editor">
    <div class="actions">
      <template v-if="stations && vehicles">
        <button type="button" class="btn" :aria-pressed="list === 'buildings'" @click="list = 'buildings'">Gebäude ({{ formatNumber(buildings.length) }})</button>
        <button type="button" class="btn" :aria-pressed="list === 'vehicles'" @click="list = 'vehicles'">Fahrzeuge ({{ formatNumber(vehicles.length) }})</button>
      </template>
      <input v-if="buildings.length > 5 || (vehicles?.length ?? 0) > 5" v-model="search" class="input find" type="search" placeholder="Name, Typ oder Ort" aria-label="In der Liste suchen" />
      <ConfirmButton v-if="userId && vehicles?.length && admin.can('BULK')" title="Alle Fahrzeuge auf Status 2" text="Jedes Fahrzeug steht danach sofort auf seiner Wache, auch von der Fahrt und vom Einsatz. Offene Einsätze brauchen neue Fahrzeuge. Was gerade nicht ausrücken kann, bleibt auf Status 6." @confirm="bringHome">Alle Fahrzeuge auf Status 2</ConfirmButton>
      <button v-if="editable" type="button" class="btn btn-primary" @click="creating = true">Gebäude anlegen</button>
    </div>
    <BuildingCreate v-if="creating" :user-id="userId" :alliance-id="allianceId" :buildings="buildings" @created="created" @close="creating = false" />
    <template v-if="list === 'vehicles' && vehicles">
      <div v-if="foundVehicles.length" class="scroll tall">
        <table class="table">
          <thead><tr><th class="num">Status</th><th>Funkrufname</th><th>Typ</th><th>Wache</th><th class="num">Besatzung</th></tr></thead>
          <tbody>
            <tr v-for="vehicle in shownVehicles" :key="vehicle.id" class="go" :class="{ active: vehicle.buildingId === selectedId }" @click="openRow($event, () => show(vehicle.buildingId))">
              <td class="num">{{ vehicle.status }}</td><td>{{ vehicle.callsign }}</td><td>{{ admin.vehicleType.get(vehicle.typeId)?.shortName ?? vehicle.typeId }}</td>
              <td><button type="button" class="link" @click="show(vehicle.buildingId)">{{ homes.get(vehicle.buildingId)?.name }}</button></td><td class="num">{{ vehicle.crew }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="empty">{{ search ? 'Kein Fahrzeug passt zur Suche.' : 'Keine Fahrzeuge.' }}</p>
      <MoreButton :rest="restVehicles" :step="step" @more="moreVehicles" />
    </template>
    <div v-else-if="foundBuildings.length" class="scroll tall">
      <table class="table">
        <thead>
          <tr>
            <th>Name</th><th>Typ</th><th>Ort</th><th class="num">Stufe</th>
            <th v-if="stations" class="num">Fahrzeuge</th><th v-if="stations" class="num">Personal</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="building in shownBuildings" :key="building.id" class="go" :class="{ active: building.id === selectedId }" @click="openRow($event, () => toggle(building.id))">
            <td><button type="button" class="link" :aria-expanded="building.id === selectedId" @click="toggle(building.id)">{{ building.name }}</button></td>
            <td>{{ typeName(building) }}</td>
            <td>{{ building.place }}</td>
            <td class="num">{{ building.level }}</td>
            <td v-if="stations" class="num">{{ vehicleCount.get(building.id) ?? 0 }} / {{ building.slots }}</td>
            <td v-if="stations" class="num">{{ building.personnel }} / {{ building.personnelCapacity }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">{{ search ? 'Kein Gebäude passt zur Suche.' : 'Keine Gebäude.' }}</p>
    <MoreButton v-if="list === 'buildings'" :rest="restBuildings" :step="step" @more="moreBuildings" />
    <section v-if="selected" ref="opened" :key="selected.id" class="box" :aria-label="selected.name">
      <div class="actions">
        <h3>{{ selected.name }}</h3>
        <button type="button" class="btn btn-small close" @click="selectedId = undefined">Schließen</button>
      </div>
      <BuildingDetail :building="selected" :buildings="buildings" :editable="editable" @changed="emit('changed')" @deleted="deleted" />
      <VehicleList v-if="stations && vehicles && selected.slots" :building="selected" :buildings="buildings" :vehicles="vehicles" :editable="editable" @changed="emit('changed')" />
      <EquipmentList v-if="stations && vehicles && selected.slots" :building="selected" :vehicles="vehicles" :editable="editable" @changed="emit('changed')" />
    </section>
  </div>
</template>

<style scoped>
.editor { display: grid; gap: 12px; min-width: 0; }
.active td { background: var(--surface-3); }
.find { flex: 0 1 240px; }
.close { margin-left: auto; }
</style>
