<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'

/** Wie viel Geld für das Ziel schon da ist. */
const props = defineProps<{ price?: number }>()
const game = useGame()
const credits = computed(() => Math.max(0, game.me?.credits ?? 0))
const missing = computed(() => Math.max(0, (props.price ?? 0) - credits.value))
const share = computed(() => (props.price ? Math.min(1, credits.value / props.price) : 1))
</script>

<template>
  <div v-if="price" class="money">
    <div class="track" role="progressbar" aria-label="Erspart" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="Math.floor(share * 100)"><div :style="{ width: `${share * 100}%` }" /></div>
    <span>{{ missing ? `noch ${formatNumber(missing)} Credits` : `ab ${formatNumber(price)} Credits, das reicht` }}</span>
  </div>
</template>

<style scoped>
.money { display: grid; gap: 4px; min-width: 190px; color: var(--text-muted); font-size: 13px; font-variant-numeric: tabular-nums; }
.track { height: 6px; background: var(--track); }
.track > div { height: 100%; background: var(--mission-working); }
</style>
