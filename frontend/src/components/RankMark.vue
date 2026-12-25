<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { rankAt } from '@/lib/ranks'
import StaffTag from './StaffTag.vue'

/** Rangzeichen neben einem Namen, bei Teammitgliedern dazu ihr Teamrang. `named` schreibt den Rang aus. */
const props = defineProps<{ points: number; staff?: string; named?: boolean }>()
const game = useGame()
const rank = computed(() => rankAt(game.world.ranks, props.points))
</script>

<template>
  <span v-if="rank" class="mark" :style="{ borderColor: rank.color }" :title="rank.name">
    <span :aria-hidden="named">{{ rank.icon }}</span><template v-if="named"> {{ rank.name }}</template><span v-else class="sr-only"> {{ rank.name }}</span>
  </span>
  <StaffTag v-if="staff" :role="staff" />
</template>

<style scoped>
.mark { display: inline-block; padding: 0 5px; border: 1px solid; border-radius: 9px; background: var(--surface-3); font-size: 12px; line-height: 17px; white-space: nowrap; }
</style>
