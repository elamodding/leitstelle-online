<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { useSorting } from '@/lib/sorting'
import { BREATHING, isLed } from '@/lib/staff'
import type { Vehicle } from '@/lib/types'
import { isWaiting } from '@/lib/volunteers'
import ContainerDrop from './ContainerDrop.vue'
import FmsBadge from './FmsBadge.vue'
import SortBar from './SortBar.vue'
import TreatmentPost from './TreatmentPost.vue'

/** Fahrzeuge vor Ort, auf Anfahrt oder weiteralarmiert (`queued`). `dismissable`: Der Spieler darf auch fremde entlassen. */
const props = defineProps<{ missionId: number; vehicles: Vehicle[]; enroute?: boolean; queued?: boolean; busy: boolean; dismissable?: boolean }>()
const emit = defineEmits<{ recall: [vehicles: Vehicle[]] }>()
const game = useGame()

const station = (v: Vehicle) => game.buildings.get(v.buildingId)?.name ?? ''
const leader = (v: Vehicle) => (isLed(v, game.vehicleType.get(v.typeId)) ? 'mit Zugführer' : '')
const crew = (v: Vehicle) => `${v.crew} ${v.crew === 1 ? 'Kraft' : 'Kräfte'}${v.trainings[BREATHING] ? `, davon ${v.trainings[BREATHING]} AGT` : ''}`
const owner = (v: Vehicle) => (game.isMine(v) ? game.me?.name ?? '' : game.missions.get(props.missionId)?.helpers[v.userId] ?? game.memberName(v.userId))
const keyword = (id?: number) => game.missions.get(id ?? 0)?.keyword ?? 'anderer Einsatz'
/** Woher ein weiteralarmiertes Fahrzeug kommt: der Einsatz vor diesem in seiner Reihe. */
const before = (v: Vehicle) => keyword([v.missionId, ...v.nextMissionIds][v.nextMissionIds.indexOf(props.missionId)])
/** Der Abrollbehälter eines eigenen Fahrzeugs, das am Einsatzort steht. */
const containerOn = (v: Vehicle) => (game.isMine(v) && v.status === 4 && !v.route && !props.enroute && !props.queued
  ? v.equipment.map((id) => game.equipmentType.get(id)).find((t) => t?.kind === 'CONTAINER') : undefined)
const arrival = (v: Vehicle) => new Date(v.arriveAt ?? 0).getTime()
const answering = ref(false)
async function answer(vehicle: Vehicle) {
  const report = game.reportOf(vehicle.id)
  if (!report) return
  answering.value = true
  await game.answerReport(report)
  answering.value = false
}
const SORTS = computed(() => ([
  ...(props.enroute ? [{ key: 'arrival', label: 'Ankunft' }] : []), { key: 'name', label: 'Fahrzeug' }, { key: 'status', label: 'Status' },
  { key: 'station', label: 'Wache' }, { key: 'crew', label: 'Kräfte' }, { key: 'owner', label: 'Besitzer' },
] as { key: 'arrival' | 'name' | 'status' | 'station' | 'crew' | 'owner'; label: string }[]))
const { sorted, sortBy, ariaSort } = useSorting(
  computed(() => props.vehicles),
  { status: (v) => v.status, name: (v) => v.callsign, station, crew: (v) => v.crew, owner, arrival },
  props.enroute ? 'arrival' : 'name',
)
</script>

<template>
  <div>
    <SortBar v-if="vehicles.length > 2" class="sorts" :options="SORTS" :sort="ariaSort" @sort="sortBy" />
    <ul>
      <li v-for="vehicle in sorted" :key="vehicle.id">
        <FmsBadge :status="game.statusOf(vehicle)" />
        <div class="main">
          <p class="name"><b>{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</b> {{ vehicle.callsign }}</p>
          <p class="muted">{{ [station(vehicle), crew(vehicle), leader(vehicle), owner(vehicle)].filter(Boolean).join(' · ') }}</p>
          <p v-if="queued" class="muted">kommt nach: {{ before(vehicle) }}<template v-if="vehicle.nextMissionIds.length > 1"> ({{ vehicle.nextMissionIds.indexOf(missionId) + 1 }}. von {{ vehicle.nextMissionIds.length }} Folgeeinsätzen)</template></p>
          <p v-else-if="vehicle.nextMissionIds.length" class="muted">danach: {{ vehicle.nextMissionIds.map(keyword).join(', ') }}</p>
          <p v-if="enroute && isWaiting(vehicle, game.now)" class="muted">rückt aus in {{ formatDuration((new Date(vehicle.departAt!).getTime() - game.now) / 1000) }}</p>
        </div>
        <div class="actions">
          <span v-if="enroute" class="time" title="Ankunft in">{{ formatDuration((arrival(vehicle) - game.now) / 1000) }}</span>
          <button v-if="game.reportOf(vehicle.id)" class="btn btn-small btn-primary" title="Lagemeldung anhören" :disabled="busy || answering" @click="answer(vehicle)">Kommen</button>
          <TreatmentPost v-if="!enroute && !queued && vehicle.status === 4" :vehicle="vehicle" :mission-id="missionId" />
          <ContainerDrop v-if="containerOn(vehicle)" :vehicle="vehicle" :container="containerOn(vehicle)!" />
          <button v-if="game.isMine(vehicle)" class="btn btn-small btn-quiet" :disabled="busy" @click="emit('recall', [vehicle])">{{ queued ? 'Abbestellen' : 'Rückalarmieren' }}</button>
          <button v-else-if="dismissable" class="btn btn-small btn-quiet" :disabled="busy" @click="emit('recall', [vehicle])">Entlassen</button>
        </div>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.sorts { margin-bottom: 6px; }
ul { display: grid; gap: 3px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 9px; padding: 7px 9px; background: var(--surface-2); }
.main { flex: 1 1 170px; min-width: 0; font-size: 13px; line-height: 1.35; overflow-wrap: anywhere; }
.name { font-size: 15px; }
.name b { color: #fff; font: 700 17px/1.2 var(--font-head); }
.time { color: var(--mission-enroute); font: 600 19px/1 var(--font-head); font-variant-numeric: tabular-nums; white-space: nowrap; }
.actions { display: grid; justify-items: end; gap: 5px; margin-left: auto; }
</style>
