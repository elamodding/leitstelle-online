<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import { postReady, postTaken, postWorthwhile } from '@/lib/treatment'
import type { Vehicle } from '@/lib/types'

/** Behandlungsplatz eines Fahrzeugs an der Einsatzstelle: aufbauen, Belegung, abbauen. */
const props = defineProps<{ vehicle: Vehicle; missionId: number }>()
const game = useGame()
const busy = ref(false)
const mission = computed(() => game.missions.get(props.missionId))
const places = computed(() => game.vehicleType.get(props.vehicle.typeId)?.capabilities.treatmentPlaces ?? 0)
const mine = computed(() => game.isMine(props.vehicle))
const ready = computed(() => postReady(props.vehicle, game.now))
const allowed = computed(() => mine.value && game.has('treatmentPosts') && !!mission.value && postWorthwhile(mission.value, game.limits.treatmentMinPatients))

async function run(action: (id: number) => Promise<void>, text: string) {
  busy.value = true
  await game.attempt(async () => {
    await action(props.vehicle.id)
    game.toast(text, 'success')
  })
  busy.value = false
}
</script>

<template>
  <template v-if="places && mission">
    <span v-if="vehicle.postAt" class="post">
      <template v-if="ready">Behandlungsplatz: {{ postTaken(mission, vehicle.id) }} von {{ places }} belegt</template>
      <template v-else>Behandlungsplatz steht in {{ formatDuration((Date.parse(vehicle.postAt) - game.now) / 1000) }}</template>
    </span>
    <button v-if="vehicle.postAt && mine" class="btn btn-small btn-quiet" :disabled="busy" @click="run(api.dismantlePost, 'Der Behandlungsplatz ist abgebaut.')">Platz abbauen</button>
    <button
      v-else-if="allowed" class="btn btn-small btn-primary" :disabled="busy" :title="`Für ${places} Patienten, zählt hier wie ein Krankenhaus`"
      @click="run(api.buildPost, `${vehicle.callsign} baut einen Behandlungsplatz für ${places} Patienten auf.`)"
    >Behandlungsplatz aufbauen</button>
  </template>
</template>

<style scoped>
.post { font-size: 13px; text-align: right; }
</style>
