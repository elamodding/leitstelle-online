<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { useSorting } from '@/lib/sorting'
import type { Vehicle } from '@/lib/types'
import FmsBadge from './FmsBadge.vue'
import SortHeader from './SortHeader.vue'

/** Fahrzeuge vor Ort, auf Anfahrt oder weiteralarmiert (`queued`). `dismissable`: Der Spieler darf auch fremde entlassen. */
const props = defineProps<{ vehicles: Vehicle[]; enroute?: boolean; queued?: boolean; busy: boolean; dismissable?: boolean }>()
const emit = defineEmits<{ recall: [vehicles: Vehicle[]] }>()
const game = useGame()

const station = (v: Vehicle) => game.buildings.get(v.buildingId)?.name ?? '–'
const owner = (v: Vehicle) => (game.isMine(v) ? game.me?.name ?? '' : game.memberName(v.userId))
const keyword = (id?: number) => game.missions.get(id ?? 0)?.keyword ?? 'anderer Einsatz'
const arrival = (v: Vehicle) => new Date(v.arriveAt ?? 0).getTime()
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
          <td><FmsBadge :status="vehicle.status" /></td>
          <td>{{ vehicle.callsign }} <span class="muted">({{ game.vehicleType.get(vehicle.typeId)?.shortName }})</span>
            <small v-if="queued" class="muted">kommt nach: {{ keyword(vehicle.missionId) }}</small>
            <small v-else-if="vehicle.nextMissionId" class="muted">danach: {{ keyword(vehicle.nextMissionId) }}</small></td>
          <td v-if="enroute" class="num" data-label="Ankunft in">{{ formatDuration((arrival(vehicle) - game.now) / 1000) }}</td>
          <td>{{ station(vehicle) }}</td>
          <td class="num" data-label="Kräfte">{{ vehicle.crew }}</td>
          <td>{{ owner(vehicle) }}</td>
          <td><button v-if="game.isMine(vehicle)" class="btn btn-small" :disabled="busy" @click="emit('recall', [vehicle])">{{ queued ? 'Abbestellen' : 'Rückalarmieren' }}</button>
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
