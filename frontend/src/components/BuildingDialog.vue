<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { notReadyReason, requiredText } from '@/lib/staff'
import type { BuildingExtension, Vehicle, VehicleType } from '@/lib/types'
import { useStaff } from '@/staff'
import BaseDialog from './BaseDialog.vue'
import CourseSection from './CourseSection.vue'
import FmsBadge from './FmsBadge.vue'
import MusterLine from './MusterLine.vue'
import StaffSection from './StaffSection.vue'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const { members, loaded, reload } = useStaff()
const staff = computed(() => members.value.filter((m) => m.buildingId === props.id))

const building = computed(() => game.buildings.get(props.id))
const vehicles = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.id))
const full = computed(() => vehicles.value.length >= (building.value?.slots ?? 0))
const offers = computed(() => {
  const key = game.buildingType.get(building.value?.typeId ?? 0)?.key ?? ''
  return game.vehicleTypes.filter((t) => t.active && t.allowedBuildings.includes(key))
})

async function buy(type: VehicleType) {
  busy.value = true
  const vehicle = await game.attempt(() => api.buyVehicle(props.id, type.key))
  if (vehicle) game.apply({ type: 'vehicle.status', at: '', data: vehicle })
  busy.value = false
}

/** Verbundsgebäude baut nur aus, wer das Recht dazu hat, und die Kasse zahlt. */
const funds = computed(() => (building.value?.allianceId ? game.alliance?.treasury : game.me?.credits) ?? 0)
const mayExtend = computed(() => !building.value?.allianceId || game.canBuild(game.buildingType.get(building.value.typeId)))
const extensions = computed(() => game.buildingType.get(building.value?.typeId ?? 0)?.extensions ?? [])
const benefit = (e: BuildingExtension) => [
  e.slots && `+${e.slots} ${e.slots === 1 ? 'Stellplatz' : 'Stellplätze'}`, e.beds && `+${e.beds} Betten`, e.cells && `+${e.cells} Zellen`,
  e.personnel && `+${e.personnel} Personal`, e.classrooms && `+${e.classrooms} Lehrsaal`, e.departments.join(', '),
].filter(Boolean).join(', ')
const built = (extension: BuildingExtension) => building.value?.extensions.includes(extension.key) ?? false

async function extend(extension: BuildingExtension) {
  busy.value = true
  const result = await game.attempt(() => (building.value?.allianceId ? api.extendAllianceBuilding : api.extendBuilding)(props.id, extension.key))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}

/** Wechsel zwischen Freiwilliger und Berufsfeuerwehr. */
const type = computed(() => game.buildingType.get(building.value?.typeId ?? 0))
const locked = computed(() => (new Date(building.value?.staffingLockedUntil ?? 0).getTime() - game.now) / 1000)
const switchable = computed(() => locked.value <= 0 && !building.value?.campaign && vehicles.value.every((v) => v.status === 2 || v.status === 6))
const switching = ref(false)
async function switchStaffing() {
  if (!switching.value) {
    switching.value = true
    return
  }
  switching.value = false
  busy.value = true
  const result = await game.attempt(() => api.setStaffing(props.id, !building.value?.volunteer))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}

const reason = (vehicle: Vehicle) => notReadyReason(vehicle, game.vehicleType.get(vehicle.typeId), game.trainings)

async function fill(vehicle: Vehicle) {
  busy.value = true
  const result = await game.attempt(() => api.autoCrew(vehicle.id))
  if (result) game.apply({ type: 'vehicle.status', at: '', data: result })
  busy.value = false
}
</script>

<template>
  <BaseDialog v-if="building" :title="building.name" @close="emit('close')">
    <p v-if="building.allianceId" class="alliance">Gebäude des Verbunds, alle Mitglieder können es nutzen.</p>
    <template v-if="building.beds || building.cells">
      <h3>{{ building.beds ? 'Betten' : 'Zellen' }} <span class="muted">{{ building.occupied }} von {{ building.beds || building.cells }} belegt</span></h3>
      <p v-if="building.departments.length" class="text">Fachabteilungen: {{ building.departments.join(', ') }}</p>
    </template>
    <section v-if="type?.capacity.volunteerOption && !building.allianceId" class="staffing">
      <p><strong>{{ building.volunteer ? 'Freiwillige Feuerwehr' : 'Berufsfeuerwehr' }}</strong>
        {{ building.volunteer ? 'ohne Gehalt, die Leute fahren nach dem Alarm erst zur Wache.' : `mit ${formatNumber(building.personnel * game.limits.salaryPerHour)} Credits Gehalt je Stunde, in der du spielst.` }}</p>
      <button class="btn btn-small" :disabled="busy || !switchable" @click="switchStaffing" @blur="switching = false">
        {{ switching ? 'Wirklich umstellen?' : `Auf ${building.volunteer ? 'Berufsfeuerwehr' : 'Freiwillige Feuerwehr'} umstellen` }}
      </button>
      <small class="muted">
        <template v-if="locked > 0">Nächster Wechsel in {{ formatDuration(locked) }}.</template>
        <template v-else-if="building.campaign">Erst nach der laufenden Personalwerbung möglich.</template>
        <template v-else-if="!switchable">Dafür müssen alle Fahrzeuge auf der Wache stehen.</template>
        <template v-else>Danach ist {{ game.limits.switchHours }} Stunden kein weiterer Wechsel möglich.</template>
      </small>
      <MusterLine :building="building" />
    </section>
    <CourseSection v-if="building.classrooms" :school="building" :members="members" :loaded="loaded" @changed="reload" />

    <template v-if="building.slots">
    <h3>Fahrzeuge <span class="muted">{{ vehicles.length }} von {{ building.slots }} {{ building.slots === 1 ? 'Stellplatz' : 'Stellplätzen' }} belegt</span></h3>
    <table v-if="vehicles.length" class="table cards">
      <thead><tr><th>Status</th><th>Funkrufname</th><th>Typ</th><th class="num">Besatzung</th><th /></tr></thead>
      <tbody>
        <tr v-for="vehicle in vehicles" :key="vehicle.id">
          <td><FmsBadge :status="game.statusOf(vehicle)" /></td>
          <td>{{ vehicle.callsign }}<small v-if="reason(vehicle)" class="reason">{{ reason(vehicle) }}</small></td>
          <td>{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</td>
          <td class="num" data-label="Besatzung">{{ vehicle.crew }}</td>
          <td class="num">
            <button v-if="vehicle.status === 6 && !vehicle.outOfService" class="btn btn-small" :disabled="busy" :aria-label="`${vehicle.callsign} besetzen`" @click="fill(vehicle)">Besetzen</button>
            <button class="btn btn-small" :aria-label="`${vehicle.callsign}: Details`" @click="game.dialog = { kind: 'vehicle', id: vehicle.id, from: id }">Details</button>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty">Noch keine Fahrzeuge.</p>

    <h3>Fahrzeug kaufen <span class="muted">Guthaben: {{ formatNumber(game.me?.credits ?? 0) }} Credits</span></h3>
    <p v-if="full" class="note">Alle Stellplätze sind belegt.</p>
    <table class="table cards">
      <thead><tr><th>Typ</th><th class="num">Besatzung</th><th class="num">Wasser</th><th class="num">Preis</th><th /></tr></thead>
      <tbody>
        <tr v-for="type in offers" :key="type.id">
          <td class="main"><strong>{{ type.shortName }}</strong> <span class="muted">{{ type.name }}</span><small v-if="type.requiredTrainings.length" class="reason">Ausbildung nötig: {{ requiredText(type, game.trainings) }}</small></td>
          <td class="num" data-label="Besatzung">{{ type.minCrew }}–{{ type.maxCrew }}</td>
          <td class="num" data-label="Wasser">{{ type.capabilities.water ? `${formatNumber(Number(type.capabilities.water))} l` : '–' }}</td>
          <td class="num" data-label="Preis">{{ formatNumber(game.vehiclePrice(type)) }}</td>
          <td class="num">
            <button
              class="btn btn-small btn-primary" :disabled="busy || full || (game.me?.credits ?? 0) < game.vehiclePrice(type)"
              :aria-label="`${type.shortName} kaufen`" @click="buy(type)"
            >
              Kaufen
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    </template>
    <StaffSection v-if="building.personnelCapacity" :building="building" :members="staff" :loaded="loaded" @changed="reload" />

    <template v-if="extensions.length">
      <h3>Erweiterungen <span class="muted">{{ building.allianceId ? 'Verbundskasse' : 'Guthaben' }}: {{ formatNumber(funds) }} Credits</span></h3>
      <table class="table cards">
        <thead><tr><th>Erweiterung</th><th>Ausstattung</th><th class="num">Preis</th><th /></tr></thead>
        <tbody>
          <tr v-for="extension in extensions" :key="extension.key">
            <td class="main"><strong>{{ extension.name }}</strong></td>
            <td class="main">{{ benefit(extension) }}</td>
            <td class="num" data-label="Preis">{{ formatNumber(game.extensionPrice(extension)) }}</td>
            <td class="num">
              <span v-if="built(extension)" class="muted">✓ gebaut</span>
              <button
                v-else-if="mayExtend" class="btn btn-small btn-primary" :disabled="busy || funds < game.extensionPrice(extension)"
                :aria-label="`${extension.name} bauen`" @click="extend(extension)"
              >
                Bauen
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
  </BaseDialog>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.alliance { padding: 10px 10px 0; color: var(--text-muted); }
.text { padding: 0 10px 8px; }
.staffing { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; padding: 10px 10px 0; }
.staffing small, .staffing :deep(.muster) { flex-basis: 100%; padding-inline: 0; }
.reason { display: block; color: var(--fms-3); }
.note { padding: 0 10px 8px; color: var(--fms-3); }
</style>
