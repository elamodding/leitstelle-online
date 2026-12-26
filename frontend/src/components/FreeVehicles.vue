<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { pictureOf as packPicture } from '@/lib/graphics'
import { contribution, lacking } from '@/lib/needs'
import { useSorting } from '@/lib/sorting'
import type { Mission, TravelTime, Vehicle } from '@/lib/types'
import { availability, inRange, neededTrainings, neededTypes, VEHICLE_TABS } from '@/lib/vehicles'
import FmsBadge from './FmsBadge.vue'
import SortHeader from './SortHeader.vue'
import UiIcon from './UiIcon.vue'
import VehicleDrawing from './VehicleDrawing.vue'

const BUSY_TAB = 'busy'

const props = defineProps<{
  mission: Mission
  candidates: Vehicle[]
  selected: ReadonlyMap<number, unknown>
  times: ReadonlyMap<number, TravelTime>
  loading: boolean
  /** Abfrage der Fahrzeiten gescheitert. Dann ist nichts über die Erreichbarkeit bekannt. */
  failed: boolean
}>()
/** Gebundene Fahrzeuge verlassen ihren Einsatz sofort, statt ihn erst zu beenden. */
const immediate = defineModel<boolean>('immediate', { required: true })
const emit = defineEmits<{ toggle: [vehicle: Vehicle] }>()
const game = useGame()
const tab = ref('all')
const filtering = ref(false)
const text = ref('')
const input = useTemplateRef<HTMLInputElement>('input')

const { typeOf } = game
const station = (v: Vehicle) => game.buildings.get(v.buildingId)?.name ?? ''
const seconds = (v: Vehicle) => props.times.get(v.id)?.seconds ?? Number.MAX_SAFE_INTEGER
/** Alle Plätze für Folgeeinsätze belegt. Sofort abziehen geht trotzdem. */
const full = (v: Vehicle) => !immediate.value && availability(v, props.mission.id) === 'busy' && v.nextMissionIds.length >= game.limits.followUps
const blocked = (v: Vehicle) => unreachable(v) || full(v)
const keywordOf = (id: number) => game.missions.get(id)?.keyword ?? 'weiterer Einsatz'
/** Erst wenn die Fahrzeiten da sind, steht fest, dass keine Straße hinführt. */
const unreachable = (v: Vehicle) => !props.loading && !props.failed && !props.times.has(v.id)

const near = computed(() =>
  props.candidates.filter((v) => !game.me || inRange(typeOf(v), props.times.get(v.id), game.me.settings)),
)
const free = computed(() => near.value.filter((v) => availability(v, props.mission.id) === 'free'))
const busy = computed(() => near.value.filter((v) => availability(v, props.mission.id) === 'busy'))
const tabs = computed(() => [
  ...VEHICLE_TABS.map(({ key, label, matches }) => ({
    key,
    label,
    vehicles: free.value.filter((v) => {
      const type = typeOf(v)
      return type && matches(type)
    }),
  })),
  { key: BUSY_TAB, label: 'Weiteralarmieren', vehicles: busy.value },
])
/** Leere Arten sagen Neuen nichts. */
const shownTabs = computed(() => (game.simple ? tabs.value.filter((t) => t.key === 'all' || t.key === tab.value || t.vehicles.length) : tabs.value))
const rows = computed(() => {
  const needle = text.value.trim().toLowerCase()
  const list = tabs.value.find((t) => t.key === tab.value)?.vehicles ?? []
  return list.filter((v) => `${v.callsign} ${typeOf(v)?.shortName} ${loaded(v)} ${station(v)}`.toLowerCase().includes(needle))
})
const hidden = computed(() => props.candidates.length - near.value.length)
const types = computed(() => neededTypes(props.mission))
const equipment = computed(() => neededTypes(props.mission, props.mission.helpfulEquipment))
const missingTrainings = computed(() => neededTrainings(props.mission, game.trainings))
const needed = (v: Vehicle) => types.value.has(v.typeId) || v.equipment.some((id) => equipment.value.has(id)) || missingTrainings.value.some((t) => v.trainings[t.key])
const open = computed(() => lacking(props.mission))
/** Was es vom Fehlenden mitbringt. */
const helps = (v: Vehicle) => open.value.filter((r) => contribution(r, v, game) > 0).map((r) => r.label).join(', ')
/** Anhänger, Abrollbehälter und Rollcontainer, die mit ausrücken. */
const loaded = (v: Vehicle) => v.equipment.map((id) => game.equipmentType.get(id)?.shortName).filter(Boolean).join(', ')
/** Bild aus dem Grafikpack, sonst die Zeichnung der Fahrzeugart. */
const pictureOf = (v: Vehicle) => packPicture(game.looks.vehicle(v.userId, v.buildingId, typeOf(v)?.key))
const { sorted, sortBy, ariaSort } = useSorting(
  rows,
  // Zuerst, was hier gebraucht wird, darin das nächste oben.
  { fit: (v) => (needed(v) ? 0 : 1e9) + Math.min(seconds(v), 9e8), status: (v) => v.status, name: (v) => v.callsign, time: seconds, station },
  'fit',
)

function toggle(vehicle: Vehicle) {
  if (!blocked(vehicle)) emit('toggle', vehicle)
}

async function toggleFilter() {
  filtering.value = !filtering.value
  text.value = ''
  await nextTick()
  input.value?.focus()
}
</script>

<template>
  <div v-if="!game.simple || shownTabs.length > 2 || busy.length || tab !== 'all'" class="tabs" role="group" aria-label="Fahrzeuge nach Art">
    <button
      v-for="item in shownTabs" :key="item.key" type="button" class="btn btn-small" :class="{ on: tab === item.key }"
      :aria-pressed="tab === item.key" @click="tab = item.key"
    >
      {{ item.label }} <span :class="{ zero: !item.vehicles.length }">{{ item.vehicles.length }}</span>
    </button>
  </div>
  <div v-if="tab === BUSY_TAB" class="hint">
    <p v-if="immediate">Diese Fahrzeuge verlassen ihren jetzigen Einsatz sofort. Dort fehlen sie dann.</p>
    <p v-else>Diese Fahrzeuge beenden erst ihren jetzigen Einsatz und die schon vorgemerkten, dann fahren sie direkt hierher. Bis zu {{ game.limits.followUps }} Folgeeinsätze sind je Fahrzeug möglich.</p>
    <label><input v-model="immediate" type="checkbox" /> Sofort abziehen</label>
  </div>
  <div class="scroll">
    <table class="table">
      <thead>
        <tr>
          <th scope="col">
            <button v-if="!game.simple || candidates.length > 8" class="btn btn-small" :aria-expanded="filtering" aria-label="Fahrzeuge filtern" title="Fahrzeuge filtern" @click="toggleFilter"><UiIcon name="search" /></button>
          </th>
          <SortHeader :sort="ariaSort('status')" @sort="sortBy('status')">Status</SortHeader>
          <th scope="col" class="look"><span class="sr-only">Bild</span></th>
          <SortHeader :sort="ariaSort('name')" @sort="sortBy('name')">Fahrzeug</SortHeader>
          <SortHeader :sort="ariaSort('time')" @sort="sortBy('time')">Entfernung</SortHeader>
          <SortHeader :sort="ariaSort('station')" @sort="sortBy('station')">Wache</SortHeader>
        </tr>
        <tr v-if="filtering" class="filter">
          <td colspan="6"><input ref="input" v-model="text" class="input" type="search" placeholder="Funkrufname, Typ oder Wache" aria-label="Fahrzeuge filtern" /></td>
        </tr>
      </thead>
      <tbody>
        <tr
          v-for="(vehicle, i) in sorted" :key="vehicle.id" :data-guide="i || selected.size || blocked(vehicle) ? undefined : 'mission-vehicle'"
          :class="{ chosen: selected.has(vehicle.id), needed: needed(vehicle), off: blocked(vehicle) }"
          @click="toggle(vehicle)"
        >
          <td>
            <input
              type="checkbox" :checked="selected.has(vehicle.id)" :disabled="blocked(vehicle)"
              :aria-label="`${vehicle.callsign} auswählen`" @click.stop="toggle(vehicle)"
            />
          </td>
          <td><FmsBadge :status="vehicle.status" /></td>
          <td class="look"><VehicleDrawing v-if="typeOf(vehicle)" :type="typeOf(vehicle)!" :max-water="0" :height="44" :picture="pictureOf(vehicle)" /></td>
          <td>
            {{ vehicle.callsign }} <span class="muted">({{ typeOf(vehicle)?.shortName }})</span>
            <span v-if="needed(vehicle)" class="tag">passt</span>
            <small v-if="helps(vehicle)" class="helps">bringt mit: {{ helps(vehicle) }}</small>
            <small v-if="loaded(vehicle)">mit {{ loaded(vehicle) }}</small>
            <small v-if="tab === BUSY_TAB" class="muted">
              {{ game.missions.get(vehicle.missionId ?? 0)?.keyword }}
              <template v-if="vehicle.nextMissionIds.length">, danach {{ vehicle.nextMissionIds.map(keywordOf).join(', ') }}</template>
              <template v-if="full(vehicle)">. Alle {{ game.limits.followUps }} Plätze sind belegt.</template>
            </small>
          </td>
          <td class="time">
            <template v-if="times.has(vehicle.id)">{{ formatDuration(seconds(vehicle)) }}</template>
            <template v-else>{{ loading ? '…' : failed ? 'Fahrzeit unbekannt' : 'keine Straßenverbindung' }}</template>
          </td>
          <td>{{ station(vehicle) }}</td>
        </tr>
      </tbody>
    </table>
    <p v-if="!rows.length" class="empty">Hier ist gerade kein Fahrzeug verfügbar.</p>
  </div>
  <p v-if="hidden" class="hint">{{ hidden }} weiter entfernte {{ hidden === 1 ? 'Fahrzeug' : 'Fahrzeuge' }} ausgeblendet.</p>
</template>

<style scoped>
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
.tabs { display: flex; flex-wrap: wrap; gap: 3px; margin-bottom: 6px; }
@media (max-width: 700px) { .tabs { flex-wrap: nowrap; overflow-x: auto; } .tabs .btn { flex: none; } }
.on, .on:hover:not(:disabled) { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.zero { opacity: 0.55; }
.hint { padding: 4px 0; color: var(--text-muted); }
.scroll { overflow-x: auto; }
tbody tr { cursor: pointer; }
tbody tr:hover { background: var(--surface-2); }
.chosen, tbody .chosen:hover { background: #1f3d27; }
.off { cursor: not-allowed; opacity: 0.6; }
.tag { margin-left: 5px; padding: 0 5px; border: 1px solid var(--mission-enroute); border-radius: var(--radius); color: var(--mission-enroute); font-size: 11px; }
.time { font-variant-numeric: tabular-nums; white-space: nowrap; }
small { display: block; }
.helps { color: var(--text); }
/* Feste Breite, sonst drückt die Tabelle die Bilder zusammen. */
.table .look { width: 100px; min-width: 100px; padding-block: 3px; }
.look :deep(.pack-image) { margin: 0 auto; }
/* Die Wache steckt meist schon im Funkrufnamen. */
tbody input { width: 20px; height: 20px; }
@media (max-width: 600px) { .table th, .table td { padding: 6px 4px; } .table tr > :nth-child(6) { display: none; } .table .look { width: 64px; min-width: 64px; } }
</style>
