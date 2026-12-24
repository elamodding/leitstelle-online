<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isUnfinished } from '@/lib/construction'
import { formatDuration, formatNumber } from '@/lib/format'
import { notReadyReason, requiredText } from '@/lib/staff'
import type { Vehicle, VehicleType } from '@/lib/types'
import { useStaff } from '@/staff'
import BaseDialog from './BaseDialog.vue'
import ConstructionList from './ConstructionList.vue'
import CourseSection from './CourseSection.vue'
import DemolitionSection from './DemolitionSection.vue'
import ExpansionSection from './ExpansionSection.vue'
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

/** Verbundsgebäude baut nur aus, wer das Recht dazu hat. */
const editable = computed(() => !building.value?.allianceId || game.canBuild(type.value))
const unfinished = computed(() => !!building.value && isUnfinished(building.value))

type Tab = 'vehicles' | 'staff' | 'courses' | 'expansion' | 'overview'
const tabs = computed(() => {
  const b = building.value
  if (!b || unfinished.value) return []
  return ([
    { key: 'overview', label: 'Übersicht' },
    b.slots > 0 && { key: 'vehicles', label: `Fahrzeuge (${vehicles.value.length}/${b.slots})` },
    b.personnelCapacity > 0 && { key: 'staff', label: `Personal (${b.personnel}/${b.personnelCapacity})` },
    b.classrooms > 0 && { key: 'courses', label: `Lehrgänge (${b.courses.length}/${b.classrooms})` },
    (type.value?.capacity.levels || type.value?.extensions.length) && { key: 'expansion', label: 'Ausbau' },
  ] as (false | undefined | 0 | { key: Tab; label: string })[]).filter((t) => !!t)
})
const chosen = ref<Tab>()
const tab = computed<Tab>(() => tabs.value.find((t) => t.key === chosen.value)?.key ?? (building.value?.slots ? 'vehicles' : 'overview'))
const ready = computed(() => vehicles.value.filter((v) => v.status === 2 || v.status === 1).length)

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
/** Mit dem Aufschlag auf die Vergütung ihrer Patienten. */
const departments = computed(() => building.value?.departments
  .map((d) => (building.value?.bonuses[d] ? `${d} (+${building.value.bonuses[d]} % Vergütung)` : d)).join(', '))
</script>

<template>
  <BaseDialog v-if="building" :title="building.name" wide @close="emit('close')">
    <dl class="facts-bar">
      <div><dt>Gebäude</dt><dd>{{ type?.name }}</dd></div>
      <div v-if="building.place"><dt>Ort</dt><dd>{{ building.place }}</dd></div>
      <div v-if="type?.capacity.levels"><dt>Ausbaustufe</dt><dd>{{ building.level }} von {{ type.capacity.levels.max }}</dd></div>
      <div v-if="building.slots"><dt>Einsatzbereit</dt><dd>{{ ready }} von {{ vehicles.length }} Fahrzeugen</dd></div>
      <div v-if="building.beds"><dt>Betten belegt</dt><dd>{{ building.occupied }} von {{ building.beds }}</dd></div>
      <div v-else-if="building.cells"><dt>Zellen belegt</dt><dd>{{ building.occupied }} von {{ building.cells }}</dd></div>
    </dl>
    <p v-if="building.allianceId" class="alliance">Gebäude des Verbunds, alle Mitglieder können es nutzen.</p>
    <section v-if="building.constructions.length" class="site" :class="{ big: unfinished }">
      <template v-if="unfinished">
        <h3>Hier wird gebaut</h3>
        <p>Sobald das Gebäude steht, kannst du es nutzen. Personal und ein bestelltes erstes Fahrzeug kommen von selbst.</p>
      </template>
      <ConstructionList :building="building" :editable="editable" />
    </section>
    <nav v-if="tabs.length > 1" class="tabs" role="tablist" aria-label="Bereiche des Gebäudes">
      <button v-for="t in tabs" :key="t.key" role="tab" :aria-selected="tab === t.key" @click="chosen = t.key">{{ t.label }}</button>
    </nav>

    <div v-if="tab === 'overview'" class="overview">
      <template v-if="building.beds || building.cells">
        <h3>{{ building.beds ? 'Betten' : 'Zellen' }} <span class="muted">{{ building.occupied }} von {{ building.beds || building.cells }} belegt</span></h3>
        <p v-if="building.departments.length" class="text">Fachabteilungen: {{ departments }}</p>
      </template>
      <section v-if="type?.capacity.volunteerOption && !building.allianceId && !unfinished" class="staffing">
        <p><strong>{{ building.volunteer ? 'Freiwillige Feuerwehr' : 'Berufsfeuerwehr' }}</strong>
          {{ building.volunteer ? 'ohne Gehalt, die Leute fahren nach dem Alarm erst zur Wache.' : `mit ${formatNumber(building.personnel * game.limits.salaryPerHour)} Credits Gehalt je Stunde, in der du spielst.` }}</p>
        <button class="btn btn-small" :disabled="busy || !switchable" @click="switchStaffing" @blur="switching = false">
          {{ switching ? 'Wirklich umstellen?' : `Auf ${building.volunteer ? 'Berufsfeuerwehr' : 'Freiwillige Feuerwehr'} umstellen` }}
        </button>
        <small class="muted">
          <template v-if="locked > 0">Nächster Wechsel in {{ formatDuration(locked) }}</template>
          <template v-else-if="building.campaign">Erst nach der laufenden Personalwerbung möglich.</template>
          <template v-else-if="!switchable">Dafür müssen alle Fahrzeuge auf der Wache stehen.</template>
          <template v-else>Danach ist {{ game.limits.switchHours }} Stunden kein weiterer Wechsel möglich.</template>
        </small>
        <MusterLine :building="building" />
      </section>
      <DemolitionSection v-if="editable" :building="building" :vehicles="vehicles.length" @demolished="emit('close')" />
    </div>
    <div v-else-if="tab === 'vehicles'">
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
    </div>
    <StaffSection v-else-if="tab === 'staff'" :building="building" :members="staff" :loaded="loaded" @changed="reload" />
    <CourseSection v-else-if="tab === 'courses'" :school="building" :members="members" :loaded="loaded" @changed="reload" />
    <ExpansionSection v-else-if="tab === 'expansion' && type" class="pad" :building="building" :type="type" :editable="editable" />
  </BaseDialog>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.alliance { padding: 10px 10px 0; color: var(--text-muted); }
.text { padding: 0 10px 8px; }
.staffing { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; }
.staffing small, .staffing :deep(.muster) { flex-basis: 100%; padding-inline: 0; }
.reason { display: block; color: var(--fms-3); }
.note { padding: 0 10px 8px; color: var(--fms-3); }
.facts-bar { display: flex; flex-wrap: wrap; gap: 8px 28px; margin: 0; padding: 12px 14px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; font-weight: 600; }
.site { padding: 12px 14px; border-bottom: 1px solid var(--line); }
.site.big { padding-block: 28px; }
.site.big h3 { padding: 0; font-size: 18px; }
.site.big p { margin: 6px 0 16px; }
.tabs { position: sticky; top: 0; z-index: 2; display: flex; gap: 2px; padding: 0 10px; overflow-x: auto; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tabs button { flex: none; padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); cursor: pointer; }
.tabs [aria-selected='true'] { border-color: var(--brand-red); color: #fff; font-weight: 600; }
.overview { display: grid; gap: 22px; padding: 14px; }
.overview h3 { padding: 0 0 6px; }
.overview .text { padding: 0; }
.pad { padding: 14px; }
</style>
