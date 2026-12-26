<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { Resale, Vehicle } from '@/lib/types'

/** Fahrzeug verkaufen: Den Preis nennt der Server, verkauft wird erst nach einer Rückfrage. */
const props = defineProps<{ vehicle: Vehicle; home: boolean }>()
const emit = defineEmits<{ sold: [] }>()
const game = useGame()
const offer = ref<Resale>()
const busy = ref(false)
const loaded = computed(() => props.vehicle.equipment.length > 0)

async function ask() {
  busy.value = true
  offer.value = (await game.attempt(() => api.vehicleResale(props.vehicle.id))) ?? undefined
  busy.value = false
}
async function sell() {
  const price = offer.value?.price
  if (price === undefined) return
  busy.value = true
  const { id, callsign } = props.vehicle
  const done = await game.attempt(async () => {
    await api.sellVehicle(id, price)
    return true
  })
  busy.value = false
  offer.value = undefined
  if (!done) return
  game.toast(`${callsign} für ${formatNumber(price)} Credits verkauft`)
  game.vehicles.delete(id)
  emit('sold')
}
</script>

<template>
  <h3>Verkaufen</h3>
  <div v-if="offer" class="ask" role="alert">
    <p><strong>„{{ vehicle.callsign }}“ für {{ formatNumber(offer.price) }} Credits verkaufen?</strong>
      <template v-if="offer.paid"> Bezahlt hast du {{ formatNumber(offer.paid) }} Credits.</template>
      <template v-else> Für geschenkte Fahrzeuge gibt es nichts zurück.</template>
      Die Besatzung<template v-if="loaded"> und die Ausrüstung</template> bleibt auf der Wache. Das lässt sich nicht rückgängig machen.</p>
    <button class="btn btn-primary" :disabled="busy" @click="sell">Ja, verkaufen</button>
    <button class="btn" :disabled="busy" @click="offer = undefined">Behalten</button>
  </div>
  <div v-else class="bar">
    <button class="btn" :disabled="busy || !home" @click="ask">Verkaufen …</button>
    <span class="muted">{{ home ? 'Du bekommst einen Teil des Kaufpreises zurück.' : 'Dafür muss das Fahrzeug auf der Wache stehen.' }}</span>
  </div>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
.bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 0 10px 10px; }
.ask { display: flex; flex-wrap: wrap; gap: 8px; margin: 0 10px 10px; padding: 12px; border: 1px solid var(--brand-red); border-radius: var(--radius); }
.ask p { flex-basis: 100%; }
</style>
