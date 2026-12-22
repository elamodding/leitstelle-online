<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { Vehicle, VehicleType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import FmsBadge from './FmsBadge.vue'

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const editing = ref<{ id: number; callsign: string }>()

const building = computed(() => game.buildings.get(props.id))
const vehicles = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.id))
const full = computed(() => vehicles.value.length >= (building.value?.slots ?? 0))
const offers = computed(() => {
  const key = game.buildingType.get(building.value?.typeId ?? 0)?.key ?? ''
  return game.vehicleTypes.filter((t) => t.allowedBuildings.includes(key))
})

async function buy(type: VehicleType) {
  busy.value = true
  const vehicle = await game.attempt(() => api.buyVehicle(props.id, type.key))
  if (vehicle) game.apply({ type: 'vehicle.status', at: '', data: vehicle })
  busy.value = false
}

async function rename(vehicle: Vehicle) {
  const callsign = editing.value?.callsign.trim()
  if (callsign && callsign !== vehicle.callsign) {
    const renamed = await game.attempt(() => api.renameVehicle(vehicle.id, callsign))
    if (!renamed) return
    game.apply({ type: 'vehicle.status', at: '', data: renamed })
  }
  editing.value = undefined
}
</script>

<template>
  <BaseDialog v-if="building" :title="building.name" @close="emit('close')">
    <h3>Fahrzeuge <span class="muted">{{ vehicles.length }} von {{ building.slots }} Stellplätzen belegt</span></h3>
    <table v-if="vehicles.length" class="table">
      <thead><tr><th>Status</th><th>Funkrufname</th><th>Typ</th><th class="num">Besatzung</th><th /></tr></thead>
      <tbody>
        <tr v-for="vehicle in vehicles" :key="vehicle.id">
          <td><FmsBadge :status="vehicle.status" /></td>
          <td>
            <form v-if="editing?.id === vehicle.id" @submit.prevent="rename(vehicle)">
              <input v-model="editing.callsign" class="input" maxlength="60" aria-label="Funkrufname" @keydown.esc.prevent.stop="editing = undefined" />
            </form>
            <template v-else>{{ vehicle.callsign }}</template>
          </td>
          <td>{{ game.vehicleType.get(vehicle.typeId)?.shortName }}</td>
          <td class="num">{{ vehicle.crew }}</td>
          <td class="num">
            <button v-if="editing?.id === vehicle.id" class="btn btn-small" @click="rename(vehicle)">Speichern</button>
            <button v-else class="btn btn-small" @click="editing = { id: vehicle.id, callsign: vehicle.callsign }">
              Umbenennen
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty">Noch keine Fahrzeuge. Ein LF 20 ist ein guter Anfang.</p>

    <h3>Fahrzeug kaufen <span class="muted">Guthaben: {{ formatNumber(game.me?.credits ?? 0) }} Credits</span></h3>
    <p v-if="full" class="note">Alle Stellplätze sind belegt.</p>
    <table class="table">
      <thead><tr><th>Typ</th><th class="num">Besatzung</th><th class="num">Wasser</th><th class="num">Preis</th><th /></tr></thead>
      <tbody>
        <tr v-for="type in offers" :key="type.id">
          <td><strong>{{ type.shortName }}</strong> <span class="muted">{{ type.name }}</span></td>
          <td class="num">{{ type.minCrew }}–{{ type.maxCrew }}</td>
          <td class="num">{{ type.capabilities.water ? `${formatNumber(Number(type.capabilities.water))} l` : '–' }}</td>
          <td class="num">{{ formatNumber(type.cost) }}</td>
          <td class="num">
            <button
              class="btn btn-small btn-primary" :disabled="busy || full || (game.me?.credits ?? 0) < type.cost"
              :aria-label="`${type.shortName} kaufen`" @click="buy(type)"
            >
              Kaufen
            </button>
          </td>
        </tr>
      </tbody>
    </table>
  </BaseDialog>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.note { padding: 0 10px 8px; color: var(--fms-3); }
</style>
