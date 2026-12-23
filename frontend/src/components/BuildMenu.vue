<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import type { BuildingType } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const open = ref(false)
const root = useTemplateRef<HTMLDivElement>('root')

const groups = computed(() => [
  { title: '', alliance: false, types: game.buildingTypes.filter((t) => t.active && t.capacity.owner !== 'ALLIANCE') },
  { title: 'Für den Verbund', alliance: true, types: game.has('allianceBuildings') ? game.buildingTypes.filter((t) => t.active && t.capacity.owner !== 'PLAYER' && game.canBuild(t)) : [] },
].filter((g) => g.types.length))

function choose(type: BuildingType, alliance: boolean) {
  open.value = false
  game.placing = { kind: 'building', name: type.name, type, alliance }
}
function onOutside(event: MouseEvent) {
  if (!root.value?.contains(event.target as Node)) open.value = false
}
onMounted(() => document.addEventListener('click', onOutside))
onBeforeUnmount(() => document.removeEventListener('click', onOutside))
</script>

<template>
  <div ref="root" class="build" @keydown.esc="open = false">
    <button class="btn btn-small btn-primary" :aria-expanded="open" @click="open = !open">Neues Gebäude bauen</button>
    <ul v-if="open">
      <template v-for="group in groups" :key="group.title">
        <li v-if="group.title" class="group">{{ group.title }}</li>
        <li v-for="type in group.types" :key="type.id">
          <button :class="`org-${type.org}`" @click="choose(type, group.alliance)">
            <OrgIcon :org="type.org" :size="16" />
            <span>{{ type.name }}</span>
            <span class="muted">{{ formatNumber(game.buildingPrice(type, group.alliance)) }}</span>
          </button>
        </li>
      </template>
    </ul>
  </div>
</template>

<style scoped>
.build { position: relative; }
ul { position: absolute; max-height: 60vh; overflow: auto; z-index: 20; top: 100%; right: 0; width: 250px; margin: 4px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid #4a4a4a; border-radius: 4px; box-shadow: 0 6px 18px rgb(0 0 0 / 50%); }
.group { margin-top: 4px; padding: 6px 8px 2px; border-top: 1px solid var(--line); font-weight: 600; }
li button { display: flex; align-items: center; gap: 8px; width: 100%; padding: 7px 8px; background: none; border: 0; border-radius: 3px; text-align: left; }
li button:hover { background: var(--surface-1); }
.muted { margin-left: auto; font-variant-numeric: tabular-nums; }
</style>
