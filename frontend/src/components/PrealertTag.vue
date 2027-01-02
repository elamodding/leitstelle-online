<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { prealertMinutes, prealertText } from '@/lib/prealert'
import type { Vehicle } from '@/lib/types'

/** Kurzes Schild an voralarmierten Fahrzeugen mit der Zeit, die noch bleibt. */
const props = defineProps<{ vehicle: Vehicle }>()
const game = useGame()
const minutes = computed(() => (props.vehicle.prealert ? prealertMinutes(props.vehicle, game.now) : 0))
</script>

<template>
  <span v-if="minutes" class="prealert" :title="prealertText(vehicle, game.now)">Voralarm {{ minutes }} min</span>
</template>

<style scoped>
.prealert { display: inline-block; margin-left: 6px; padding: 0 5px; border: 1px solid #e0a526; border-radius: var(--radius); color: #e0a526; font-size: 11px; white-space: nowrap; }
</style>
