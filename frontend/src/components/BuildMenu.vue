<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { isUnfinished } from '@/lib/construction'
import { formatNumber } from '@/lib/format'
import { ORG_NAMES } from '@/lib/orgs'
import type { BuildingType, Org } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const open = ref(false)
const root = useTemplateRef<HTMLDivElement>('root')

const groups = computed(() => [
  ...(Object.keys(ORG_NAMES) as Org[]).map((org) => (
    { title: ORG_NAMES[org], alliance: false, types: game.buildingTypes.filter((t) => t.active && t.org === org && t.capacity.owner !== 'ALLIANCE' && !t.capacity.controlCenter) })),
  { title: 'Leitstelle', alliance: false, types: game.buildingTypes.filter((t) => t.active && t.capacity.controlCenter) },
  { title: 'Für den Verbund', alliance: true, types: game.has('allianceBuildings') ? game.buildingTypes.filter((t) => t.active && t.capacity.owner !== 'PLAYER' && game.canBuild(t)) : [] },
].filter((g) => g.types.length))

const own = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId && !isUnfinished(b)).length)
/** Von manchen Gebäuden reicht eines. */
const enough = (type: BuildingType) => {
  const mine = [...game.buildings.values()].filter((b) => !b.allianceId)
  return type.capacity.maxPerPlayer > 0 && mine.filter((b) => b.typeId === type.id).length >= type.capacity.maxPerPlayer
}
/** Manche Gebäude brauchen vorher ein bestimmtes anderes, das Bundeswehrkrankenhaus zum Beispiel eine Kaserne. */
const needed = (type: BuildingType) => game.buildingTypes.find((t) => t.key === type.capacity.needs)
const lacks = (type: BuildingType) => !!type.capacity.needs && ![...game.buildings.values()].some((b) => !b.allianceId && !isUnfinished(b) && b.typeId === needed(type)?.id)
const locked = (type: BuildingType, alliance: boolean) => !alliance && (own.value < type.capacity.minBuildings || enough(type) || lacks(type))

/** Die Liste klappt dorthin auf, wo mehr Platz ist, und wird nie höher als dieser. */
const place = ref<Record<string, string>>({})
const GAP = 14
function toggle() {
  open.value = !open.value
  const box = root.value?.getBoundingClientRect()
  if (!box) return
  const [above, below] = [box.top - GAP, window.innerHeight - box.bottom - GAP]
  const up = below < above && below < 420
  place.value = { '--room': `${up ? above : below}px`, ...(up ? { top: 'auto', bottom: 'calc(100% + 4px)', margin: '0' } : {}) }
}

function choose(type: BuildingType, alliance: boolean) {
  open.value = false
  game.placing = { kind: 'building', name: type.name, type, alliance }
}
/** So viele eigene Räume gibt es schon. */
const areas = computed(() => [...game.stagingAreas.values()].filter((a) => a.userId).length)
function chooseArea() {
  open.value = false
  game.placing = { kind: 'staging', name: 'Bereitstellungsraum' }
}
function onOutside(event: MouseEvent) {
  if (!root.value?.contains(event.target as Node)) open.value = false
}
onMounted(() => document.addEventListener('click', onOutside))
onBeforeUnmount(() => document.removeEventListener('click', onOutside))
</script>

<template>
  <div ref="root" class="build" @keydown.esc="open = false">
    <button class="btn btn-small btn-primary" data-guide="build-menu" :aria-expanded="open" title="Neues Gebäude bauen" @click="toggle">Bauen</button>
    <ul v-if="open" :style="place">
      <template v-if="game.has('staging') && game.buildings.size && !game.me?.practice">
        <li class="group">Für Fahrzeuge</li>
        <li>
          <button :disabled="areas >= game.limits.stagingAreas" @click="chooseArea">
            <svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true"><path d="M6 21V4M6 4.5h11l-3 3.5 3 3.5H6M3.5 21h5" /></svg>
            <span>Bereitstellungsraum</span>
            <span class="muted">{{ areas >= game.limits.stagingAreas ? `${areas} von ${game.limits.stagingAreas}` : 'kostenlos' }}</span>
          </button>
        </li>
      </template>
      <template v-for="group in groups" :key="group.title">
        <li class="group">{{ group.title }}</li>
        <li v-for="type in group.types" :key="type.id">
          <button :class="`org-${type.org}`" :disabled="locked(type, group.alliance)" @click="choose(type, group.alliance)">
            <OrgIcon :org="type.org" :size="16" />
            <span>{{ type.name }}</span>
            <span class="muted">{{ !group.alliance && enough(type) ? 'schon gebaut' : locked(type, group.alliance) ? own < type.capacity.minBuildings ? `ab ${type.capacity.minBuildings} Gebäuden` : `braucht ${needed(type)?.name ?? ''}` : formatNumber(game.buildingPrice(type, group.alliance)) }}</span>
          </button>
        </li>
      </template>
    </ul>
  </div>
</template>

<style scoped>
.build { position: relative; }
ul { position: absolute; max-height: min(60vh, var(--room)); overflow: auto; z-index: 20; top: 100%; right: 0; width: min(290px, 92vw); margin: 4px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: 0 6px 18px rgb(0 0 0 / 50%); }
.group { padding: 6px 8px 2px; font-weight: 600; }
.group:not(:first-child) { margin-top: 4px; border-top: 1px solid var(--line); }
li button { display: flex; align-items: center; gap: 8px; width: 100%; padding: 7px 8px; background: none; border: 0; border-radius: var(--radius); text-align: left; }
li button:hover { background: var(--surface-1); }
.muted { margin-left: auto; font-variant-numeric: tabular-nums; }
@media (max-width: 700px) { .build { position: static; } ul { left: 8px; right: 8px; width: auto; top: 44px; } li button { min-height: 42px; } }
</style>
