<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { availableStarts, startAreas, starterVehicles } from '@/lib/tutorial'
import type { BuildingType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'

/** Auswahl der Organisation, mit der ein Spieler anfängt oder weitermacht. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const credits = computed(() => game.me?.credits ?? 0)
const starts = computed(() => availableStarts(game.buildingTypes).map(({ option, type }) => {
  const areas = startAreas(type, game.vehicleTypes, ![...game.buildings.values()].some((b) => !b.allianceId && b.typeId === type.id))
  const vehicles = type.capacity.startAreas.length ? areas.flatMap((a) => a.vehicles) : starterVehicles(type, game.vehicleTypes)
  const price = game.buildingPrice(type, false) + (vehicles.length ? Math.min(...vehicles.map(game.vehiclePrice)) : 0)
  return { option, type, price }
}))

function choose(type: BuildingType) {
  emit('close')
  game.placing = { kind: 'building', name: type.name, type, alliance: false }
}
</script>

<template>
  <BaseDialog title="Womit möchtest du anfangen?" @close="emit('close')">
    <p class="intro">Such dir aus, was dir am meisten Spaß macht. Die anderen Organisationen kannst du jederzeit dazubauen. Du hast {{ formatNumber(credits) }} Credits.</p>
    <ul>
      <li v-for="({ option, type, price }, i) in starts" :key="option.org">
        <button :data-guide="i ? undefined : 'start-first'" :class="`org-${option.org}`" :disabled="price > credits" @click="choose(type)">
          <span class="head"><OrgIcon :org="option.org" :size="26" /><strong>{{ option.title }}</strong></span>
          <span>{{ option.text }}</span>
          <span class="points"><span v-for="point in option.points" :key="point">{{ point }}</span></span>
          <span class="price">{{ type.name }} mit Fahrzeug ab {{ formatNumber(price) }} Credits</span>
        </button>
      </li>
    </ul>
    <p v-if="!starts.length" class="empty">Zurzeit lässt sich keine Wache als erstes Gebäude bauen.</p>
  </BaseDialog>
</template>

<style scoped>
.intro { padding: 14px 16px 4px; }
ul { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin: 0; padding: 12px 16px 16px; list-style: none; }
button { display: flex; flex-direction: column; gap: 9px; width: 100%; height: 100%; padding: 14px; text-align: left; background: var(--surface-2); border: 1px solid var(--border); border-top: 4px solid var(--org); border-radius: 6px; transition: background-color var(--quick), border-color var(--quick); }
button:hover:not(:disabled) { background: var(--surface-3); border-color: var(--org); }
.head { display: flex; align-items: center; gap: 10px; }
.head strong { color: #fff; font: italic 800 18px/1.2 var(--font-head); }
.points { display: grid; gap: 4px; color: var(--text-muted); }
.points > span { padding-left: 14px; position: relative; }
.points > span::before { content: ''; position: absolute; left: 0; top: 0.55em; width: 6px; height: 6px; border-radius: 50%; background: var(--org); }
.price { margin-top: auto; font-weight: 600; font-variant-numeric: tabular-nums; }
@media (max-width: 560px) { ul { grid-template-columns: 1fr; } }
</style>
