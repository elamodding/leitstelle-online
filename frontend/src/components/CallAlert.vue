<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { isRinging } from '@/lib/call'
import { api, viewedPlayer } from '@/lib/api'
import type { Mission } from '@/lib/types'

/** Wartende Leitungen. Erscheint über dem Spiel und über jedem offenen Fenster. */
const game = useGame()
const lines = computed(() => {
  const open = game.dialog?.kind === 'mission' ? game.dialog.id : undefined
  return [...game.missions.values()].filter((m) => isRinging(m) && m.id !== open)
    .sort((a, b) => Number(a.call?.answered) - Number(b.call?.answered) || a.id - b.id)
})
const SHOWN = 3

async function pickUp(mission: Mission) {
  if (!mission.call?.answered) await game.attempt(() => api.answerCall(mission.id))
  if (game.missions.has(mission.id)) game.dialog = { kind: 'mission', id: mission.id }
}
</script>

<template>
  <aside v-if="lines.length && !viewedPlayer" class="lines" aria-label="Notrufleitungen">
    <p v-for="mission in lines.slice(0, SHOWN)" :key="mission.id" :class="{ held: mission.call?.answered }" role="status">
      <span class="phone" aria-hidden="true">📞</span>
      <span>{{ mission.call?.answered ? 'Gespräch gehalten' : 'Notruf 112 klingelt' }}</span>
      <button class="btn btn-small" @click="pickUp(mission)">{{ mission.call?.answered ? 'Fortsetzen' : 'Annehmen' }}</button>
    </p>
    <p v-if="lines.length > SHOWN" class="held">und {{ lines.length - SHOWN }} weitere in der Einsatzliste</p>
  </aside>
</template>

<style scoped>
.lines { position: fixed; z-index: 2000; right: 16px; bottom: 64px; display: grid; gap: 6px; }
p { display: flex; align-items: center; gap: 10px; padding: 8px 12px; border: 1px solid #fff; border-radius: 6px; background: var(--brand-red); color: #fff; font-weight: 600; box-shadow: 0 4px 16px rgb(0 0 0 / 60%); }
.held { background: var(--surface-3); border-color: #4a4a4a; }
.btn { margin-left: auto; }
.phone { animation: shake 1s infinite; }
.held .phone { animation: none; }
@keyframes shake { 0%, 50%, 100% { transform: none; } 10%, 30% { transform: rotate(-14deg); } 20%, 40% { transform: rotate(14deg); } }
@media (prefers-reduced-motion: reduce) { .phone { animation: none; } }
@media (max-width: 600px) { .lines { left: 10px; right: 10px; bottom: 76px; } }
</style>
