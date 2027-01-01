<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatKm } from '@/lib/format'
import type { Mission, StagingArea } from '@/lib/types'
import { airlineMeters } from '@/lib/vehicles'

/** Großschadenslage: vorhandenen Bereitstellungsraum wählen oder gleich hier einen neuen einrichten. */
const props = defineProps<{ mission: Mission }>()
const game = useGame()

const away = (area: StagingArea) => airlineMeters(area, props.mission)
/** Der Raum dieser Lage zuerst, danach die übrigen nach Entfernung. */
const areas = computed(() => [...game.stagingAreas.values()]
  .map((area) => ({ area, here: area.missionIds.includes(props.mission.id), meters: away(area), count: [...game.vehicles.values()].filter((v) => v.stagingId === area.id).length }))
  .sort((a, b) => Number(b.here) - Number(a.here) || a.meters - b.meters))
const own = computed(() => areas.value.filter((a) => a.area.userId && !a.area.coversId).length)
const full = computed(() => own.value >= game.limits.stagingAreas)
const mayCreate = computed(() => game.has('staging') && game.buildings.size > 0 && !game.me?.practice)

function create() {
  const { lat, lon, keyword } = props.mission
  game.dialog = null
  game.placing = { kind: 'staging', name: `Bereitstellungsraum ${keyword}`.slice(0, 60) }
  game.focusOn(lat, lon, 14)
}
</script>

<template>
  <section v-if="areas.length || mayCreate" class="staging">
    <h3>Bereitstellungsraum</h3>
    <ul v-if="areas.length">
      <li v-for="{ area, here, meters, count } in areas" :key="area.id" :class="{ here }">
        <span class="words"><strong>{{ area.name }}</strong><small class="muted">{{ here ? 'Raum dieser Lage für alle' : area.userId ? 'Dein Raum' : 'Raum für alle' }} · {{ formatKm(meters) }} entfernt{{ count ? ` · ${count} eigene` : '' }}</small></span>
        <button class="btn btn-small" :aria-label="`${area.name} auswählen`" @click="game.dialog = { kind: 'staging', id: area.id }">Auswählen</button>
      </li>
    </ul>
    <p v-else class="muted">Sammle deine Fahrzeuge in der Nähe, bevor sie ausrücken.</p>
    <button v-if="mayCreate" class="btn btn-small" :disabled="full" @click="create">{{ full ? `Schon ${own} von ${game.limits.stagingAreas} eigenen Räumen` : 'Neuen Raum in der Nähe einrichten' }}</button>
  </section>
</template>

<style scoped>
.staging { display: grid; gap: 8px; justify-items: start; }
h3, p { margin: 0; }
h3 { font-size: 20px; }
ul { width: 100%; margin: 0; padding: 0; list-style: none; border: 1px solid var(--line); border-radius: var(--radius); }
li { display: flex; align-items: center; gap: 10px; padding: 8px 10px; }
li + li { border-top: 1px solid var(--line); }
.here { background: var(--surface-2); box-shadow: inset 3px 0 0 var(--brand-red); }
.words { display: grid; flex: 1; min-width: 0; overflow-wrap: anywhere; }
</style>
