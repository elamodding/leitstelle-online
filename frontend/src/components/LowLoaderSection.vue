<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { lockedBy } from '@/lib/equipment'
import { formatNumber } from '@/lib/format'
import { requiredText } from '@/lib/staff'
import type { Vehicle } from '@/lib/types'

/** Ein langsames Fahrzeug auf einen Tieflader stellen, den künftig ein Lkw zieht. Nur bei Fahrzeugen, für die es einen gibt. */
const props = defineProps<{ vehicle: Vehicle; home: boolean }>()
const emit = defineEmits<{ loaded: [] }>()
const game = useGame()
const asking = ref(false)
const busy = ref(false)

const type = computed(() => game.vehicleType.get(props.vehicle.typeId))
const trailer = computed(() => [...game.equipmentType.values()].find((t) => t.active && t.capabilities.carries === type.value?.key))
const price = computed(() => (trailer.value && type.value ? Math.max(0, game.vehiclePrice(trailer.value) - game.vehiclePrice(type.value)) : 0))
const carriers = computed(() => [...game.vehicleType.values()].filter((t) => trailer.value?.carriers.includes(t.key)))
const names = computed(() => carriers.value.map((t) => t.shortName).join(', '))
const present = computed(() => [...game.vehicles.values()].some((v) => v.buildingId === props.vehicle.buildingId && carriers.value.some((t) => t.id === v.typeId)))
const problem = computed(() => {
  if (!props.home) return 'Dafür muss das Fahrzeug auf der Wache stehen.'
  const building = game.buildings.get(props.vehicle.buildingId)
  const missing = building && trailer.value ? lockedBy(trailer.value.key, building, game.buildingType.get(building.typeId)) : []
  if (missing.length) return `Dafür braucht die Wache zuerst die Erweiterung „${missing[0]!.name}“.`
  // Der Stapler darf auch auf einem allgemeinen Stellplatz stehen, ein Anhänger nicht.
  return building && trailer.value && !Number.isFinite(game.usedSlots(building, { equipment: trailer.value.key }))
    ? 'Auf der Wache ist kein Platz für diesen Anhänger frei. Dafür brauchst du einen weiteren Anhänger-Stellplatz.' : ''
})

async function load() {
  busy.value = true
  const { id, callsign } = props.vehicle
  const building = await game.attempt(() => api.loadOnTrailer(id, price.value))
  busy.value = false
  asking.value = false
  if (!building) return
  game.toast(`${callsign} steht jetzt auf dem Tieflader`)
  game.removeVehicle(id)
  game.apply({ type: 'building.updated', at: '', data: building })
  emit('loaded')
}
</script>

<template>
  <template v-if="trailer">
    <h3>Auf einen Tieflader stellen</h3>
    <p class="text muted">Selbst fährt der {{ type?.shortName }} höchstens {{ type?.capabilities.topSpeed }} km/h. Auf dem Tieflader bringt ihn ein Lkw deutlich schneller zum Einsatz: {{ names }}.</p>
    <div v-if="asking" class="ask" role="alert">
      <p><strong>„{{ vehicle.callsign }}“ für {{ formatNumber(price) }} Credits auf einen Tieflader stellen?</strong>
        Aus dem Fahrzeug wird der Anhänger „{{ trailer.name }}“. Er steht auf derselben Wache und rückt mit seinem Zugfahrzeug aus. Funkrufname, eigenes Bild, Presslufthorn und Umrüstungen fallen weg.
        <template v-if="trailer.requiredTrainings.length">Im Lkw müssen dafür Kräfte mit dieser Ausbildung sitzen: {{ requiredText(trailer, game.trainings) }}.</template> Das lässt sich nicht rückgängig machen.
        <template v-if="!present"> Auf dieser Wache steht noch kein passender Lkw. Bis du einen hast, kann der Stapler nicht ausrücken.</template></p>
      <button class="btn btn-primary" :disabled="busy" @click="load">Ja, verladen</button>
      <button class="btn" :disabled="busy" @click="asking = false">Abbrechen</button>
    </div>
    <div v-else class="bar">
      <button class="btn" :disabled="!!problem" @click="asking = true">Verladen für {{ formatNumber(price) }} Credits …</button>
      <span v-if="problem" class="muted">{{ problem }}</span>
    </div>
  </template>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
.text { padding: 0 10px 8px; }
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 0 10px 10px; }
.ask { display: flex; flex-wrap: wrap; gap: 8px; margin: 0 10px 10px; padding: 12px; border: 1px solid var(--brand-red); border-radius: var(--radius); }
.ask p { flex-basis: 100%; }
</style>
