<script setup lang="ts">
import { evenColumns } from '../lists'

/** Kennzahlen am Anfang einer Akte. Mit `to` führt die Kachel zum passenden Reiter. */
defineProps<{ tiles: { label: string; value: string; note?: string; to?: string }[] }>()
const emit = defineEmits<{ open: [key: string] }>()
</script>

<template>
  <div class="tiles" :style="{ '--cols': evenColumns(tiles.length, 8) }">
    <component :is="tile.to ? 'button' : 'div'" v-for="tile in tiles" :key="tile.label" :type="tile.to && 'button'" class="tile" @click="tile.to && emit('open', tile.to)">
      <span class="muted">{{ tile.label }}</span>
      <strong>{{ tile.value }}</strong>
      <small v-if="tile.note" class="muted">{{ tile.note }}</small>
    </component>
  </div>
</template>

<style scoped>
.tiles { display: grid; gap: 8px; grid-template-columns: repeat(auto-fill, minmax(max(min(130px, 46%), (100% - 8px * (var(--cols) - 1)) / var(--cols)), 1fr)); }
.tile { display: grid; gap: 1px; align-content: start; padding: 9px 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); color: var(--text); font: inherit; text-align: left; }
button.tile { cursor: pointer; }
button.tile:hover { background: var(--hover); }
strong { color: #fff; font-size: 16px; font-weight: 600; line-height: 1.25; overflow-wrap: break-word; }
</style>
