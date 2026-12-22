<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import type { BuildingType } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

const game = useGame()
const open = ref(false)
const root = useTemplateRef<HTMLDivElement>('root')

function choose(type: BuildingType) {
  open.value = false
  game.placing = type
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
      <li v-for="type in game.buildingTypes" :key="type.id">
        <button :class="`org-${type.org}`" @click="choose(type)">
          <OrgIcon :org="type.org" :size="16" />
          <span>{{ type.name }}</span>
          <span class="muted">{{ formatNumber(type.cost) }}</span>
        </button>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.build { position: relative; }
ul { position: absolute; z-index: 20; top: 100%; right: 0; width: 250px; margin: 4px 0 0; padding: 4px; list-style: none; background: var(--surface-3); border: 1px solid #4a4a4a; border-radius: 4px; box-shadow: 0 6px 18px rgb(0 0 0 / 50%); }
li button { display: flex; align-items: center; gap: 8px; width: 100%; padding: 7px 8px; background: none; border: 0; border-radius: 3px; text-align: left; }
li button:hover { background: var(--surface-1); }
.muted { margin-left: auto; font-variant-numeric: tabular-nums; }
</style>
