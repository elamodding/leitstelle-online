<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatKm, formatNumber } from '@/lib/format'
import type { Building, Relocation } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Bestätigung, bevor ein Gebäude an die gewählte Stelle umzieht. */
const props = defineProps<{ building: Building; position: { lat: number; lon: number } }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const offer = ref<Relocation>()
const load = async () => (offer.value = (await game.attempt(() => api.relocation(props.building))) ?? undefined)
onMounted(load)
/** Luftlinie in Metern. Auf diese Entfernungen genügt eine flache Erde. */
const distance = computed(() => {
  const north = (props.position.lat - props.building.lat) * 111_320
  const east = (props.position.lon - props.building.lon) * 111_320 * Math.cos((props.building.lat * Math.PI) / 180)
  return Math.hypot(north, east)
})

async function move() {
  const fee = offer.value?.fee
  if (fee === undefined) return
  busy.value = true
  const moved = await game.attempt(() => api.moveBuilding(props.building, props.position.lat, props.position.lon, fee))
  busy.value = false
  if (!moved) return void load()
  game.apply({ type: 'building.updated', at: '', data: moved })
  game.placing = null
  game.focusOn(moved.lat, moved.lon, 13)
  game.toast(`„${moved.name}“ steht jetzt ${moved.place ? `in ${moved.place}` : 'an der neuen Stelle'}.`)
  emit('close')
}
</script>

<template>
  <BaseDialog :title="`„${building.name}“ verschieben`" @close="emit('close')">
    <div class="body">
      <p>Das Gebäude zieht {{ formatKm(distance) }} weiter an die gewählte Stelle. Fahrzeuge, Personal und Ausbau kommen mit. Neue Einsätze entstehen danach dort, laufende bleiben, wo sie sind.</p>
      <p v-if="offer">{{ offer.fee ? 'Kosten: ' : '' }}<strong>{{ offer.fee ? `${formatNumber(offer.fee)} Credits` : 'Kostenlos' }}</strong></p>
    </div>
    <template #footer>
      <button class="btn" @click="emit('close')">Andere Stelle</button>
      <button class="btn btn-primary" :disabled="busy || !offer" @click="move">Verschieben</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 12px; padding: 16px; }
p { margin: 0; }
</style>
