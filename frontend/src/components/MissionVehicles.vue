<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import { useSorting } from '@/lib/sorting'
import { crewText } from '@/lib/staff'
import type { Vehicle } from '@/lib/types'
import { isWaiting } from '@/lib/volunteers'
import FmsBadge from './FmsBadge.vue'
import SortHeader from './SortHeader.vue'

/** Fahrzeuge vor Ort, auf Anfahrt oder weiteralarmiert (`queued`). `dismissable`: Der Spieler darf auch fremde entlassen. */
const props = defineProps<{ missionId: number; vehicles: Vehicle[]; enroute?: boolean; queued?: boolean; busy: boolean; dismissable?: boolean }>()
const emit = defineEmits<{ recall: [vehicles: Vehicle[]] }>()
const game = useGame()

const station = (v: Vehicle) => game.buildings.get(v.buildingId)?.name ?? '–'
const owner = (v: Vehicle) => (game.isMine(v) ? game.me?.name ?? '' : game.missions.get(props.missionId)?.helpers[v.userId] ?? game.memberName(v.userId))
const keyword = (id?: number) => game.missions.get(id ?? 0)?.keyword ?? 'anderer Einsatz'
/** Woher ein weiteralarmiertes Fahrzeug kommt: der Einsatz vor diesem in seiner Reihe. */
const before = (v: Vehicle) => keyword([v.missionId, ...v.nextMissionIds][v.nextMissionIds.indexOf(props.missionId)])
const arrival = (v: Vehicle) => new Date(v.arriveAt ?? 0).getTime()
const answering = ref(false)
async function answer(vehicle: Vehicle) {
  const report = game.reportOf(vehicle.id)
  if (!report) return
  answering.value = true
  await game.attempt(() => api.answerRadio(report.id))
  answering.value = false
}
const { sorted, sortBy, ariaSort } = useSorting(
  computed(() => props.vehicles),
  { status: (v) => v.status, name: (v) => v.callsign, station, crew: (v) => v.crew, owner, arrival },
  props.enroute ? 'arrival' : 'name',
)
</script>

<template>
  <div class="scroll">
    <table class="table cards">
      <thead>
        <tr>
          <SortHeader :sort="ariaSort('status')" @sort="sortBy('status')">Status</SortHeader>
          <SortHeader :sort="ariaSort('name')" @sort="sortBy('name')">Fahrzeug</SortHeader>
          <SortHeader v-if="enroute" :sort="ariaSort('arrival')" @sort="sortBy('arrival')">Ankunft in</SortHeader>
          <SortHeader :sort="ariaSort('station')" @sort="sortBy('station')">Wache</SortHeader>
          <SortHeader :sort="ariaSort('crew')" @sort="sortBy('crew')">Kräfte</SortHeader>
          <SortHeader :sort="ariaSort('owner')" @sort="sortBy('owner')">Besitzer</SortHeader>
          <th scope="col">Aktion</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="vehicle in sorted" :key="vehicle.id">
          <td><FmsBadge :status="game.statusOf(vehicle)" /></td>
          <td>{{ vehicle.callsign }} <span class="muted">({{ game.vehicleType.get(vehicle.typeId)?.shortName }})</span>
            <small v-if="queued" class="muted">kommt nach: {{ before(vehicle) }}<template v-if="vehicle.nextMissionIds.length > 1"> ({{ vehicle.nextMissionIds.indexOf(missionId) + 1 }}. von {{ vehicle.nextMissionIds.length }} Folgeeinsätzen)</template></small>
            <small v-else-if="vehicle.nextMissionIds.length" class="muted">danach: {{ vehicle.nextMissionIds.map(keyword).join(', ') }}</small></td>
          <td v-if="enroute" class="num" data-label="Ankunft in">{{ formatDuration((arrival(vehicle) - game.now) / 1000) }}
            <small v-if="isWaiting(vehicle, game.now)" class="muted">rückt aus in {{ formatDuration((new Date(vehicle.departAt!).getTime() - game.now) / 1000) }}</small></td>
          <td>{{ station(vehicle) }}</td>
          <td class="num" data-label="Kräfte">{{ crewText(vehicle) }}</td>
          <td>{{ owner(vehicle) }}</td>
          <td><button v-if="game.reportOf(vehicle.id)" class="btn btn-small btn-primary" title="Lagemeldung anhören" :disabled="busy || answering" @click="answer(vehicle)">Kommen</button>
            <button v-if="game.isMine(vehicle)" class="btn btn-small" :disabled="busy" @click="emit('recall', [vehicle])">{{ queued ? 'Abbestellen' : 'Rückalarmieren' }}</button>
            <button v-else-if="dismissable" class="btn btn-small" :disabled="busy" @click="emit('recall', [vehicle])">Entlassen</button></td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.scroll { max-height: 34vh; overflow: auto; }
small { display: block; }
</style>
