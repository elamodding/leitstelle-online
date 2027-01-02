<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { fittedType } from '@/lib/drone'
import { api, viewedPlayer } from '@/lib/api'
import { isUnfinished } from '@/lib/construction'
import { isHome, schoolTitle } from '@/lib/courses'
import { baysOf } from '@/lib/equipment'
import { formatDuration, formatNumber } from '@/lib/format'
import { dutyText } from '@/lib/duty'
import { imageUrl, pictureOf as packPicture } from '@/lib/graphics'
import { usePrealert } from '@/lib/usePrealert'
import { crewText, lacksCrew, notReadyReason, understaffed, wantsCrew } from '@/lib/staff'
import type { Vehicle } from '@/lib/types'
import { useStaff } from '@/staff'
import BaseDialog from './BaseDialog.vue'
import BlueprintSection from './BlueprintSection.vue'
import CenterSection from './CenterSection.vue'
import ConstructionList from './ConstructionList.vue'
import CourseSection from './CourseSection.vue'
import DemolitionSection from './DemolitionSection.vue'
import DesignSection from './DesignSection.vue'
import DispatcherSection from './DispatcherSection.vue'
import DutyOverview from './DutyOverview.vue'
import EquipmentSection from './EquipmentSection.vue'
import ExpansionSection from './ExpansionSection.vue'
import FmsBadge from './FmsBadge.vue'
import ClinicSection from './ClinicSection.vue'
import InmateList from './InmateList.vue'
import MusterLine from './MusterLine.vue'
import NoteBox from './NoteBox.vue'
import PrealertTag from './PrealertTag.vue'
import PackPicture from './PackPicture.vue'
import RelocationSection from './RelocationSection.vue'
import RenameSection from './RenameSection.vue'
import StaffSection from './StaffSection.vue'
import StationStatistics from './StationStatistics.vue'
import WorkshopSection from './WorkshopSection.vue'
import { staffingOf } from '@/lib/volunteers'

const props = defineProps<{ id: number; start?: 'statistics' | 'expansion' | 'staff' }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const { members, loaded, reload } = useStaff()
const staff = computed(() => members.value.filter((m) => m.buildingId === props.id))

const building = computed(() => game.buildings.get(props.id))
const vehicles = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.id))
const bays = computed(() => (building.value ? baysOf(building.value, type.value) : []))
const extra = computed(() => bays.value.reduce((sum, b) => sum + b.count, 0))
/** Belegte allgemeine Stellplätze. Wer auf einem Platz aus einer Erweiterung steht, zählt nicht mit. */
const used = computed(() => (building.value ? game.takenSlots(building.value) : 0))
const full = computed(() => used.value >= (building.value?.slots ?? 0))
const equippable = computed(() => !!building.value?.equipment.length
  || game.equipmentTypes.some((t) => t.active && t.allowedBuildings.includes(type.value?.key ?? '')))
/** Verbundsgebäude baut nur aus, wer das Recht dazu hat. */
const editable = computed(() => !building.value?.allianceId || game.canBuild(type.value))
const unfinished = computed(() => !!building.value && isUnfinished(building.value))

/** Klinikbetrieb gibt es nur in eigenen Häusern und in denen des Verbunds. */
const clinic = computed(() => !!building.value?.beds && game.has('clinics') && !viewedPlayer && !game.me?.session)
type Tab = 'dispatchers' | 'vehicles' | 'equipment' | 'staff' | 'courses' | 'expansion' | 'design' | 'overview' | 'statistics' | 'clinic'
const tabs = computed(() => {
  const b = building.value
  if (!b || unfinished.value) return []
  return ([
    { key: 'overview', label: 'Übersicht' },
    clinic.value && { key: 'clinic', label: 'Klinik' },
    b.slots > 0 && { key: 'vehicles', label: `Fahrzeuge (${used.value}/${b.slots})` },
    equippable.value && { key: 'equipment', label: `Ausrüstung (${b.equipment.length})` },
    b.personnelCapacity > 0 && { key: 'staff', label: `Personal (${b.personnel}/${b.personnelCapacity})` },
    b.control && { key: 'dispatchers', label: `Disponenten (${b.control.dispatchers.length}/${game.limits.dispatchers + b.control.gear.desks})` },
    b.classrooms > 0 && { key: 'courses', label: `Lehrgänge (${b.courses.length}/${b.classrooms})` },
    (type.value?.capacity.levels || type.value?.extensions.length) && { key: 'expansion', label: 'Ausbau' },
    b.slots > 0 && !b.allianceId && !viewedPlayer && { key: 'statistics', label: 'Statistik' },
    b.userId === game.me?.id && game.has('graphicPacks') && !viewedPlayer && { key: 'design', label: 'Gestaltung' },
  ] as (false | undefined | 0 | { key: Tab; label: string })[]).filter((t) => !!t)
})
const chosen = ref<Tab | undefined>(props.start)
const tab = computed<Tab>(() => tabs.value.find((t) => t.key === chosen.value)?.key ?? (building.value?.slots ? 'vehicles' : building.value?.control && !unfinished.value ? 'dispatchers' : 'overview'))
const ready = computed(() => vehicles.value.filter((v) => !v.offDuty && (v.status === 2 || v.status === 1)).length)

const names = computed(() => staffingOf(building.value, type.value))
const pay = computed(() => `${formatNumber((building.value?.personnel ?? 0) * game.limits.salary)} Credits Gehalt alle ${game.limits.salaryHours} Stunden, auch wenn du nicht spielst.`)
/** Wechsel zwischen Ehrenamt und Hauptamt. */
const type = computed(() => game.buildingType.get(building.value?.typeId ?? 0))
const locked = computed(() => (new Date(building.value?.staffingLockedUntil ?? 0).getTime() - game.now) / 1000)
const switchable = computed(() => locked.value <= 0 && !building.value?.campaign && vehicles.value.every(isHome))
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

const banner = computed(() => building.value && game.looks.banner(building.value.userId, props.id, type.value?.key))
const pictureOf = (vehicle: Vehicle) => packPicture(game.looks.vehicle(vehicle.userId, props.id, typeOf(vehicle)?.key))
const typeOf = (vehicle: Vehicle) => fittedType(game.vehicleType.get(vehicle.typeId), vehicle)
const reason = (vehicle: Vehicle) => notReadyReason(vehicle, typeOf(vehicle), game.trainings, building.value?.volunteer ? game.limits.minBreathing : 0)
  || (wantsCrew(vehicle, typeOf(vehicle)) && understaffed(vehicle.crew, typeOf(vehicle)!)) || ''

async function fill(vehicle: Vehicle) {
  busy.value = true
  const result = await game.attempt(() => api.autoCrew(vehicle.id))
  if (result) game.apply({ type: 'vehicle.status', at: '', data: result })
  busy.value = false
}
/** Fahrzeuge, die ein Klick auf „Alle besetzen“ versorgt. */
const uncrewed = computed(() => (building.value?.volunteer || building.value?.userId !== game.me?.id || viewedPlayer ? []
  : vehicles.value.filter((v) => isHome(v) && !v.outOfService && lacksCrew(v, typeOf(v), game.trainings))))
const crewing = ref('')
const { prealerting, ready: prealertable, waiting, prealert, cancelPrealert } = usePrealert()
async function fillAll() {
  busy.value = true
  const result = await game.attempt(() => api.crewStation(props.id))
  if (result) {
    const missing = result.open.map((id) => game.vehicles.get(id)?.callsign).filter(Boolean)
    crewing.value = [
      result.crewed ? `${result.crewed} ${result.crewed === 1 ? 'Fahrzeug ist' : 'Fahrzeuge sind'} jetzt besetzt.` : 'Kein Fahrzeug ließ sich besetzen.',
      missing.length ? `Freie Kräfte oder Ausbildungen fehlen noch für ${missing.join(', ')}.` : '',
    ].join(' ').trim()
  }
  busy.value = false
}
/** Mit dem Aufschlag auf die Vergütung ihrer Patienten. */
const departments = computed(() => building.value?.departments
  .map((d) => (building.value?.bonuses[d] ? `${d} (+${building.value.bonuses[d]} % Vergütung)` : d)).join(', '))
</script>

<template>
  <BaseDialog v-if="building" :title="building.name" wide @close="emit('close')">
    <img v-if="banner" class="banner" :src="imageUrl(banner)" alt="" />
    <dl class="facts-bar">
      <div><dt>Gebäude</dt><dd>{{ type && schoolTitle(type, building.extensions, game.buildingTypes) }}<template v-if="building.control"> ({{ building.control.kind }})</template></dd></div>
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
    <BlueprintSection v-if="building.userId === game.me?.id" :building="building" />
    <nav v-if="tabs.length > 1" class="tabs" role="tablist" aria-label="Bereiche des Gebäudes">
      <button v-for="t in tabs" :key="t.key" role="tab" :data-guide="tab === t.key ? undefined : `tab-${t.key}`" :aria-selected="tab === t.key" @click="chosen = t.key">{{ t.label }}</button>
    </nav>

    <div v-if="tab === 'overview'" class="overview">
      <template v-if="building.beds || building.cells">
        <h3>{{ building.beds ? 'Betten' : 'Zellen' }} <span class="muted">{{ building.occupied }} von {{ building.beds || building.cells }} belegt</span></h3>
        <p v-if="building.departments.length" class="text">Fachabteilungen: {{ departments }}</p>
        <button v-if="clinic && building.beds" class="btn btn-small" @click="chosen = 'clinic'">Klinikbetrieb ansehen</button>
        <InmateList v-if="building.occupied" :building="building" />
      </template>
      <section v-if="type?.capacity.volunteerOption && !building.allianceId && !unfinished" class="staffing">
        <p><strong>{{ building.volunteer ? names.volunteer : names.professional }}</strong>
          {{ building.volunteer ? '· die Leute fahren nach dem Alarm erst zur Wache. Wer mitfährt, entscheidet sich bei jedem Alarm neu.' : type.capacity.freeStaff ? '· feste Besatzungen, ohne Gehalt.' : `· ${pay}` }}</p>
        <button class="btn btn-small" :disabled="busy || !switchable" @click="switchStaffing" @blur="switching = false">
          {{ switching ? 'Wirklich umstellen?' : `Umstellen auf: ${building.volunteer ? names.professional : names.volunteer}` }}
        </button>
        <small class="muted">
          <template v-if="locked > 0">Nächster Wechsel in {{ formatDuration(locked) }}</template>
          <template v-else-if="building.campaign">Erst nach der laufenden Personalwerbung möglich.</template>
          <template v-else-if="!switchable">Dafür müssen alle Fahrzeuge auf der Wache stehen.</template>
          <template v-else>Danach ist {{ game.limits.switchHours }} Stunden kein weiterer Wechsel möglich.</template>
        </small>
        <MusterLine :building="building" />
        <DutyOverview v-if="building.volunteer" :building="building" />
      </section>
      <p v-else-if="building.personnel && type && !type.capacity.freeStaff && !building.allianceId && !unfinished" class="text">Hauptamtliche Kräfte · {{ pay }}</p>
      <WorkshopSection v-if="type && !unfinished && game.has('refits') && building.userId === game.me?.id && !viewedPlayer && type.extensions.some((e) => e.refitPlaces)" :building="building" :type="type" />
      <CenterSection v-if="building.slots && building.userId === game.me?.id && !viewedPlayer" :building="building" />
      <section v-if="building.userId === game.me?.id || building.allianceId"><h3>Notiz</h3><NoteBox kind="BUILDING" :id="building.id" /></section>
      <RenameSection v-if="editable" :building="building" />
      <RelocationSection v-if="editable && !game.me?.practice" :building="building" :type="type" @chosen="emit('close')" />
      <DemolitionSection v-if="editable" :building="building" :vehicles="vehicles.length" @demolished="emit('close')" />
    </div>
    <ClinicSection v-else-if="tab === 'clinic'" :id="id" />
    <div v-else-if="tab === 'vehicles'">
      <h3>Fahrzeuge <span class="muted">{{ used }} von {{ building.slots }} {{ building.slots === 1 ? 'Stellplatz' : 'Stellplätzen' }} belegt<template v-if="extra">, dazu {{ extra }} {{ extra === 1 ? 'eigener Platz' : 'eigene Plätze' }} aus Erweiterungen</template></span></h3>
      <p class="shop">
        <button class="btn btn-primary" data-guide="shop-open" @click="game.dialog = { kind: 'shop', id }">Fahrzeug kaufen</button>
        <button v-if="uncrewed.length" class="btn" :disabled="busy" @click="fillAll">Alle Fahrzeuge besetzen ({{ uncrewed.length }})</button>
        <button v-if="prealertable(vehicles).length" class="btn" :disabled="prealerting" :title="`Die Besatzungen machen sich schon fertig und fahren beim Alarm sofort los. Endet nach ${game.limits.prealertMinutes} Minuten.`" @click="prealert(prealertable(vehicles))">Alle voralarmieren ({{ prealertable(vehicles).length }})</button>
        <button v-if="waiting(vehicles).length" class="btn" :disabled="prealerting" @click="cancelPrealert(waiting(vehicles))">Voralarm aufheben ({{ waiting(vehicles).length }})</button>
        <button v-if="crewing && uncrewed.length" class="btn" @click="chosen = 'staff'">Zum Personal</button>
        <span v-if="full" class="muted">Alle allgemeinen Stellplätze sind belegt. Umsehen kannst du dich trotzdem.</span>
      </p>
      <p v-if="crewing" class="text" role="status">{{ crewing }}</p>
      <table v-if="vehicles.length" class="table cards" data-guide="vehicle-list">
        <thead><tr><th>Status</th><th>Funkrufname</th><th>Typ</th><th class="num">Besatzung</th><th /></tr></thead>
        <tbody>
          <tr v-for="vehicle in vehicles" :key="vehicle.id">
            <td><FmsBadge :status="game.statusOf(vehicle)" /></td>
            <td>{{ vehicle.callsign }}<span v-if="vehicle.reserve || vehicle.standsInFor" class="tag">{{ vehicle.standsInFor ? 'Springt ein' : 'Reserve' }}</span><PrealertTag :vehicle="vehicle" /><small v-if="reason(vehicle)" class="reason">{{ reason(vehicle) }}</small><small v-else-if="vehicle.stagingId" class="load">{{ vehicle.status === 2 ? 'Steht im' : 'Gehört zum' }} Bereitstellungsraum „{{ game.stagingAreas.get(vehicle.stagingId)?.name }}“</small><small v-else-if="vehicle.duty" class="load">Dienst {{ dutyText(vehicle.duty) }}</small></td>
            <td><PackPicture v-if="pictureOf(vehicle)" class="thumb" :picture="pictureOf(vehicle)!" />{{ game.vehicleType.get(vehicle.typeId)?.shortName }}<small v-if="vehicle.equipment.length" class="load">mit {{ vehicle.equipment.map((id) => game.equipmentType.get(id)?.shortName).join(', ') }}</small></td>
            <td class="num" data-label="Besatzung"><template v-if="building.volunteer && isHome(vehicle)">bis zu </template>{{ crewText(vehicle) }}</td>
            <td class="num">
              <button v-if="!building.volunteer && wantsCrew(vehicle, typeOf(vehicle))" class="btn btn-small" :disabled="busy" :aria-label="`${vehicle.callsign} besetzen`" @click="fill(vehicle)">Besetzen</button>
              <button class="btn btn-small" :aria-label="`${vehicle.callsign}: Details`" @click="game.dialog = { kind: 'vehicle', id: vehicle.id, from: id }">Details</button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-else class="empty" data-guide="vehicle-list">Noch keine Fahrzeuge.</p>
    </div>
    <div v-else-if="tab === 'equipment'">
      <h3>Anhänger, Abrollbehälter und Rollcontainer</h3>
      <p class="shop"><button class="btn btn-primary" @click="game.dialog = { kind: 'shop', id }">Ausrüstung kaufen</button>
        <span class="muted">Verladen bringt sie ihrem Fahrzeug zusätzliche Funktionen.</span></p>
      <EquipmentSection :building="building" :type="type" />
    </div>
    <StaffSection v-else-if="tab === 'staff'" :building="building" :members="staff" :loaded="loaded" @changed="reload" />
    <CourseSection v-else-if="tab === 'courses'" :school="building" :members="members" :loaded="loaded" @changed="reload" />
    <DispatcherSection v-else-if="tab === 'dispatchers'" :building="building" />
    <StationStatistics v-else-if="tab === 'statistics'" :id="id" />
    <DesignSection v-else-if="tab === 'design'" class="pad" :building="building" :type="type" />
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
.load { display: block; color: var(--text-muted); }
.shop { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; padding: 0 10px 12px; }
.facts-bar { display: flex; flex-wrap: wrap; gap: 8px 28px; margin: 0; padding: 12px 14px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; font-weight: 600; }
.site { padding: 12px 14px; border-bottom: 1px solid var(--line); }
.site.big { padding-block: 28px; }
.site.big h3 { padding: 0; font-size: 18px; }
.site.big p { margin: 6px 0 16px; }
.tabs { position: sticky; top: 0; z-index: 2; display: flex; gap: 2px; padding: 0 10px; overflow-x: auto; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tabs button { flex: none; padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); cursor: pointer; }
.tabs [aria-selected='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.overview { display: grid; gap: 22px; padding: 14px; }
.overview h3 { padding: 0 0 6px; }
.overview .text { padding: 0; }
.banner { display: block; width: 100%; max-height: min(20vh, 170px); object-fit: cover; }
.thumb { width: 84px; margin-bottom: 3px; }
.pad { padding: 14px; }
</style>
