<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { nextRank, rankAt, rankProgress } from '@/lib/ranks'

/** Eigener Rang in der Kopfleiste mit dem Weg zum nächsten. */
const game = useGame()
const points = computed(() => game.me?.rankPoints ?? 0)
const rank = computed(() => rankAt(game.world.ranks, points.value))
const next = computed(() => nextRank(game.world.ranks, points.value))
const progress = computed(() => rankProgress(game.world.ranks, points.value))
const title = computed(() => (next.value ? `Noch ${formatNumber(next.value.points - points.value)} Punkte bis ${next.value.name}` : 'Höchster Rang erreicht'))
</script>

<template>
  <button v-if="rank" class="chip" :title="title" :aria-label="`Dein Rang: ${rank.name}. ${title}`" :disabled="viewedPlayer !== undefined" @click="game.dialog = { kind: 'ranks' }">
    <span aria-hidden="true">{{ rank.icon }}</span><span class="name">{{ rank.name }}</span>
    <span class="track"><span :style="{ width: `${progress * 100}%`, background: rank.color }" /></span>
  </button>
</template>

<style scoped>
.chip { position: relative; display: inline-flex; align-items: center; gap: 6px; padding: 4px 8px 8px; background: none; border: 0; border-radius: var(--radius); color: #fff; white-space: nowrap; }
.chip:disabled { opacity: 1; cursor: default; }
.chip:hover:not(:disabled) { background: var(--surface-3); }
.track { position: absolute; inset: auto 8px 3px; height: 3px; border-radius: 2px; background: #ffffff2b; overflow: hidden; }
.track > span { display: block; height: 100%; border-radius: 2px; transition: width var(--calm) var(--ease); }
@media (max-width: 700px) { .name { display: none; } .chip { padding-inline: 6px; } .track { inset-inline: 5px; } }
</style>
