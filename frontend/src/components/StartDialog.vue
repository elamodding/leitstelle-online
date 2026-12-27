<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { TERRAIN_HINTS } from '@/lib/orgs'
import { availableStarts, startAreas, startEquipment, starterVehicles } from '@/lib/tutorial'
import type { BuildingType } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'

/** Auswahl der Organisation, mit der ein Spieler anfängt oder weitermacht. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const credits = computed(() => game.funds)
const starts = computed(() => availableStarts(game.buildingTypes, game.vehicleTypes, game.equipmentTypes, !!game.me?.practice).map(({ option, type }) => {
  const areas = startAreas(type, game.vehicleTypes, ![...game.buildings.values()].some((b) => !b.allianceId && b.typeId === type.id))
  const vehicles = type.capacity.startAreas.length ? areas.flatMap((a) => a.vehicles) : starterVehicles(type, game.vehicleTypes)
  const extras = startEquipment(type, game.equipmentTypes)
  const price = game.buildingPrice(type, false) + (vehicles.length ? Math.min(...vehicles.map(game.vehiclePrice)) : 0) + extras.reduce((sum, e) => sum + game.vehiclePrice(e), 0)
  return { option, type, price, extras }
}))

/** Die Übungsstadt gibt es nur ganz am Anfang. */
const practice = computed(() => game.has('practice') && !game.me?.practice && !game.alliance && ![...game.buildings.values()].some((b) => !b.allianceId))

function choose(type: BuildingType) {
  emit('close')
  game.placing = { kind: 'building', name: type.name, type, alliance: false }
}
</script>

<template>
  <BaseDialog title="Womit möchtest du anfangen?" wide @close="emit('close')">
    <p class="intro">Such dir aus, was dir am meisten Spaß macht. Die anderen Organisationen baust du später dazu. Du hast {{ formatNumber(credits) }} Credits.</p>
    <ul data-guide="start-first">
      <li v-for="{ option, type, price, extras } in starts" :key="option.org">
        <button :class="`org-${option.org}`" :disabled="price > credits" @click="choose(type)">
          <span class="head"><OrgIcon :org="option.org" :size="26" /><strong>{{ option.title }}</strong></span>
          <span>{{ option.text }}</span>
          <span v-if="type.capacity.terrain" class="where">Standort: {{ TERRAIN_HINTS[type.capacity.terrain] }}</span>
          <span class="price">{{ type.name }} mit Fahrzeug{{ extras.length ? ' und Anhänger' : '' }} ab {{ formatNumber(price) }} Credits</span>
        </button>
      </li>
    </ul>
    <p v-if="practice" class="practice">Lieber erst ausprobieren? In der Übungsstadt Berlin wird nichts gespeichert, danach beginnst du mit vollem Startgeld. <button class="btn" @click="game.beginPractice">In der Übungsstadt üben</button></p>
    <p v-if="!starts.length" class="empty">Zurzeit lässt sich keine Wache als erstes Gebäude bauen.</p>
  </BaseDialog>
</template>

<style scoped>
.practice { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; margin: 0; padding: 0 16px 16px; color: var(--text-muted); }
.intro { padding: 14px 16px 4px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 290px), 1fr)); gap: 10px; margin: 0; padding: 12px 16px 16px; list-style: none; }
ul button { display: flex; flex-direction: column; gap: 9px; width: 100%; height: 100%; padding: 14px; text-align: left; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius); transition: background-color var(--quick), border-color var(--quick); }
ul button:hover:not(:disabled) { background: var(--surface-3); border-color: var(--org); }
.head { display: flex; align-items: center; gap: 10px; }
.head strong { color: #fff; font: 700 22px/1.2 var(--font-head); }
.where { color: var(--text-muted); font-size: 13px; }
.price { margin-top: auto; font-weight: 600; font-variant-numeric: tabular-nums; }
</style>
