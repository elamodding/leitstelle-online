<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { inkOn, staffRank } from '@/lib/ranks'

/** Teamrang in seiner Farbe. Fehlt er in der Liste, zeigt der Server Teamränge gerade nicht. */
const props = defineProps<{ role: string }>()
const game = useGame()
const rank = computed(() => staffRank(game.world.staffRanks, props.role))
</script>

<template>
  <span v-if="rank" class="staff" :style="{ background: rank.color, color: inkOn(rank.color) }" title="Gehört zum Team">{{ rank.name }}</span>
</template>

<style scoped>
.staff { display: inline-block; padding: 0 6px; border-radius: var(--radius); font-size: 11px; font-weight: 600; line-height: 17px; white-space: nowrap; }
</style>
