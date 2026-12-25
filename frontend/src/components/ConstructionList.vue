<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { progress, remaining, skipPrice, workName } from '@/lib/construction'
import { formatDuration, formatNumber } from '@/lib/format'
import type { Building, Construction } from '@/lib/types'

/** Laufende Bauarbeiten mit Restzeit. Überspringen kostet Credits, nur das erste eigene Gebäude ist kostenlos, in der Übungsstadt alles. */
const props = defineProps<{ building: Building; editable: boolean }>()
const game = useGame()
const busy = ref(false)
const asking = ref<number>()
const type = computed(() => game.buildingType.get(props.building.typeId))
const first = computed(() => !props.building.allianceId && [...game.buildings.values()].filter((b) => !b.allianceId).length === 1)
const funds = computed(() => (props.building.allianceId ? game.alliance?.treasury : game.me?.credits) ?? 0)
const price = (work: Construction) => ((first.value && work.kind === 'BUILDING') || (game.me?.practice && !props.building.allianceId) ? 0 : skipPrice(work, game.now, game.limits.skipPerMinute))

async function skip(work: Construction) {
  if (price(work) && asking.value !== work.id) {
    asking.value = work.id
    return
  }
  asking.value = undefined
  busy.value = true
  const result = await game.attempt(() => api.skipConstruction(props.building, work.id))
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
</script>

<template>
  <ul v-if="building.constructions.length" class="works" aria-label="Laufende Bauarbeiten">
    <li v-for="work in building.constructions" :key="work.id">
      <div class="line">
        <strong>{{ workName(work, building, type) }}</strong>
        <span>{{ remaining(work, game.now) ? `fertig in ${formatDuration(remaining(work, game.now))}` : 'gleich fertig' }}</span>
        <button
          v-if="editable" :data-guide="price(work) ? undefined : 'skip-work'" class="btn btn-small" :class="{ 'btn-primary': !price(work) || asking === work.id }" :disabled="busy || funds < price(work)"
          @click="skip(work)" @blur="asking = undefined"
        >
          <template v-if="!price(work)">Kostenlos sofort fertigstellen</template>
          <template v-else>{{ asking === work.id ? 'Wirklich' : 'Sofort fertig' }} für {{ formatNumber(price(work)) }} Credits{{ asking === work.id ? '?' : '' }}</template>
        </button>
      </div>
      <progress :value="progress(work, game.now)" max="1" :aria-label="`Fortschritt: ${workName(work, building, type)}`" />
    </li>
  </ul>
</template>

<style scoped>
.works { display: grid; gap: 10px; margin: 0; padding: 0; list-style: none; }
.line { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; }
.line .btn { margin-left: auto; }
progress { display: block; width: 100%; height: 8px; margin-top: 6px; accent-color: #e0a526; }
</style>
