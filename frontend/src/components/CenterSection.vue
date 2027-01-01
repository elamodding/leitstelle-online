<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { centerOf, centersOf, inTraining, nearestCenter, standInOf } from '@/lib/dispatchers'
import type { Building } from '@/lib/types'

/** Welche Leitstelle sich um diese Wache kümmert. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const busy = ref(false)
const centers = computed(() => centersOf(game.buildings.values(), props.building.userId))
const center = computed(() => centerOf(props.building, centers.value))
const standIn = computed(() => standInOf(props.building, centers.value, game.now))
const fixed = computed(() => (centers.value.some((c) => c.id === props.building.centerId) ? props.building.centerId! : 0))

async function choose(event: Event) {
  const select = event.target as HTMLSelectElement
  busy.value = true
  const changed = await game.attempt(() => api.assignCenter([props.building.id], Number(select.value) || undefined))
  busy.value = false
  if (changed) changed.forEach((b) => game.buildings.set(b.id, b))
  else select.value = String(fixed.value)
}
</script>

<template>
  <section v-if="center">
    <h3>Zuständige Leitstelle</h3>
    <select class="input" aria-label="Zuständige Leitstelle" :value="fixed" :disabled="busy" @change="choose">
      <option :value="0">Automatisch die nächste ({{ nearestCenter(building, centers)!.name }})</option>
      <option v-for="c in centers" :key="c.id" :value="c.id">{{ c.name }}</option>
    </select>
    <p class="muted">Bist du nicht im Spiel, alarmieren nur die Disponenten dieser Leitstelle die Fahrzeuge der Wache.<template v-if="standIn"> Dort ist noch niemand fertig ausgebildet, so lange vertritt sie „{{ standIn.name }}“.</template><template v-else-if="center.control!.dispatchers.every((d) => inTraining(d, game.now))"> Dort arbeitet noch niemand.</template></p>
  </section>
</template>

<style scoped>
section { display: grid; gap: 8px; }
h3 { font-size: 15px; }
.input { max-width: 420px; }
</style>
