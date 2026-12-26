<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { isMajor } from '@/lib/mission'
import type { Mission } from '@/lib/types'

/** Zeigt, wem ein Einsatz gehört: eigener, freigegebener, fremder Einsatz oder Großlage. */
const props = defineProps<{ mission: Mission; size?: number }>()
const game = useGame()
const label = computed(() => {
  const { major, global, ownerId, ownerName, allianceId } = props.mission
  if (global) return 'Globale Großschadenslage, alle Spieler können helfen'
  if (major && !isMajor(props.mission)) return 'Einsatz des laufenden Verbandsevents, alle im Verbund können helfen'
  if (major) return `Großlage des Verbunds, gestartet von ${ownerName}`
  if (ownerId !== game.me?.id) return `Verbundseinsatz von ${ownerName}`
  return allianceId ? 'Eigener Einsatz, für den Verbund freigegeben' : 'Eigener Einsatz'
})
</script>

<template>
  <span class="owner" role="img" :aria-label="label" :title="label">
    <svg viewBox="0 0 24 24" :width="size ?? 15" :height="size ?? 15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <template v-if="mission.global">
        <circle cx="12" cy="12" r="9" />
        <path d="M3 12h18M12 3c3 2.6 4.2 5.6 4.2 9S15 18.4 12 21c-3-2.6-4.2-5.6-4.2-9S9 5.6 12 3z" />
      </template>
      <path v-else-if="isMajor(mission)" d="M12 2l2.4 6 6.1-2-3 5.6 4.5 4.4-6.4.6.4 5.9-4-4.5-4 4.5.4-5.9L2 16l4.5-4.4-3-5.6 6.1 2z" />
      <template v-else-if="mission.allianceId">
        <circle cx="9" cy="9" r="3.5" />
        <path d="M2.5 20c0-4 2.9-6 6.5-6s6.5 2 6.5 6M16 5.8a3.5 3.5 0 0 1 0 6.4M18 14.5c2.2.8 3.5 2.7 3.5 5.5" />
      </template>
      <template v-else>
        <circle cx="12" cy="8" r="4" />
        <path d="M4.5 21c0-4.5 3.4-7 7.5-7s7.5 2.5 7.5 7" />
      </template>
    </svg>
  </span>
</template>

<style scoped>
.owner { display: inline-flex; flex: none; }
</style>
