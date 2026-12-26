<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { isHome } from '@/lib/courses'
import { formatDuration, formatNumber } from '@/lib/format'
import type { Building, BuildingType, Relocation } from '@/lib/types'

/** Falsch platziert: Der Spieler wählt auf der Karte eine neue Stelle und bestätigt sie im {@link MoveDialog}. */
const props = defineProps<{ building: Building; type?: BuildingType }>()
const emit = defineEmits<{ chosen: [] }>()
const game = useGame()
const offer = ref<Relocation>()
onMounted(async () => (offer.value = (await game.attempt(() => api.relocation(props.building))) ?? undefined))
const seconds = (time?: string) => (new Date(time ?? 0).getTime() - game.now) / 1000
const funds = computed(() => (props.building.allianceId ? game.alliance?.treasury : game.me?.credits) ?? 0)
const obstacle = computed(() => {
  if (seconds(offer.value?.nextAt) > 0) return `Wieder möglich in ${formatDuration(seconds(offer.value?.nextAt))}.`
  if (props.building.courses.length) return 'Erst wenn hier kein Lehrgang mehr läuft.'
  if ([...game.vehicles.values()].some((v) => v.buildingId === props.building.id && !isHome(v))) return 'Dafür müssen alle Fahrzeuge auf der Wache stehen.'
  return funds.value < (offer.value?.fee ?? 0) ? 'Dafür reichen die Credits nicht.' : ''
})

function choose() {
  if (!props.type) return
  game.placing = { kind: 'move', name: props.building.name, type: props.type, alliance: !!props.building.allianceId, building: props.building }
  game.focusOn(props.building.lat, props.building.lon, 13)
  emit('chosen')
}
</script>

<template>
  <section v-if="offer" class="relocation">
    <h3>Gebäude verschieben</h3>
    <p>An der falschen Stelle gebaut? Such dir auf der Karte eine neue aus. Fahrzeuge, Personal und Ausbau ziehen mit um.
      <template v-if="seconds(offer.freeUntil) > 0">Das ist noch {{ formatDuration(seconds(offer.freeUntil)) }} <strong>kostenlos</strong>.</template>
      <template v-else-if="offer.fee">Das kostet <strong>{{ formatNumber(offer.fee) }} Credits</strong>.</template></p>
    <button class="btn" :disabled="!!obstacle" @click="choose">Neue Stelle wählen</button>
    <small v-if="obstacle" class="muted">{{ obstacle }}</small>
  </section>
</template>

<style scoped>
.relocation { display: grid; justify-items: start; gap: 8px; }
h3 { font-size: 15px; }
p { margin: 0; }
</style>
