<script setup lang="ts">
import { ref, watch } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import { ageText } from '@/lib/persons'
import type { Building, Inmate } from '@/lib/types'
import SeverityTag from './SeverityTag.vue'

/** Wer im Krankenhaus oder in den Zellen liegt und wann der Platz wieder frei wird. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const list = ref<Inmate[]>()

// Jede Änderung am Gebäude, denn bei der Ankunft bleibt die Zahl der Belegten gleich.
watch(() => props.building, async () => {
  if (viewedPlayer) return
  const id = props.building.id
  const result = await game.attempt(() => api.inmates(id))
  if (result && id === props.building.id) list.value = result
}, { immediate: true })

const left = (inmate: Inmate) => Math.max(0, Math.round((new Date(inmate.leavesAt ?? '').getTime() - game.now) / 1000))
</script>

<template>
  <ul v-if="list?.length" class="inmates">
    <li v-for="p in list" :key="p.id">
      <SeverityTag :person="p" />
      <span class="who"><strong>{{ p.name }}</strong><small v-if="p.age !== undefined || p.condition || p.department" class="muted">{{ [ageText(p.age), p.condition, p.department].filter(Boolean).join(' · ') }}</small></span>
      <span class="muted">{{ !p.arrived ? 'unterwegs' : p.leavesAt ? `frei in ${formatDuration(left(p))}` : 'belegt' }}</span>
    </li>
  </ul>
</template>

<style scoped>
.inmates { display: grid; gap: 4px; margin: 0 0 14px; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 10px; padding: 6px 10px; border-radius: var(--radius); background: var(--surface-3); }
.who { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.who small { display: block; }
</style>
