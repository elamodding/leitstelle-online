<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import type { Building } from '@/lib/types'
import { musterOf } from '@/lib/volunteers'

/** Zeigt, ob in einer Freiwilligen Feuerwehr gerade Dienst ist oder Leute anfahren. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const muster = computed(() => musterOf(props.building, game.now))
</script>

<template>
  <p v-if="muster" class="muster">
    Einsatzkräfte fahren zur Wache an{{ muster.total ? ` (${muster.arrived} von ${muster.total} da)` : '' }}, Ausrücken in {{ formatDuration(muster.seconds) }}
  </p>
  <p v-else-if="building.duty" class="muster duty">Gerade ist Dienst, es sind schon Leute auf der Wache.</p>
</template>

<style scoped>
.muster { padding: 4px 10px; color: var(--fms-3); }
.duty { color: var(--fms-2-text, #7bc47f); }
</style>
