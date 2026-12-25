<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { isRinging } from '@/lib/call'
import type { Mission } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

/** Wartende Leitungen. Erscheint über dem Spiel und über jedem offenen Fenster. */
const game = useGame()
const lines = computed(() => {
  const open = game.dialog?.kind === 'mission' ? game.dialog.id : undefined
  return [...game.missions.values()].filter((m) => isRinging(m) && m.id !== open)
    .sort((a, b) => Number(a.call?.answered) - Number(b.call?.answered) || a.id - b.id)
})
/** Nur eine Zeile, damit mehrere Notrufe auf dem Handy nichts verdecken. */
const line = computed(() => lines.value[0])

async function pickUp(mission: Mission) {
  if (!mission.call?.answered) await game.attempt(() => api.answerCall(mission.id))
  if (game.missions.has(mission.id)) game.dialog = { kind: 'mission', id: mission.id }
}
</script>

<template>
  <aside v-if="line && !viewedPlayer" class="lines" aria-label="Notrufleitungen">
    <p :class="{ held: line.call?.answered }" role="status">
      <OrgIcon class="phone" org="call" />
      <span>{{ line.call?.answered ? 'Gespräch gehalten' : 'Notruf 112 klingelt' }}<small v-if="lines.length > 1">und {{ lines.length - 1 }} weitere</small></span>
      <button class="btn btn-small" @click="pickUp(line)">{{ line.call?.answered ? 'Fortsetzen' : 'Annehmen' }}</button>
    </p>
  </aside>
</template>

<style scoped>
.lines { position: fixed; z-index: 2000; left: 50%; bottom: 72px; translate: -50%; width: max-content; max-width: calc(100vw - 20px); }
p { display: flex; align-items: center; gap: 10px; padding: 8px 12px; border: 1px solid #fff; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-weight: 600; box-shadow: 0 4px 16px rgb(0 0 0 / 60%); }
.held { background: var(--surface-3); border-color: var(--border); }
small { display: block; font-weight: 400; }
.btn { margin-left: auto; }
.phone { animation: shake 1s infinite; }
.held .phone { animation: none; }
.lines { animation: arrive var(--calm) var(--ease); }
@keyframes arrive { from { opacity: 0; transform: translateY(12px); } }
@keyframes shake { 0%, 50%, 100% { transform: none; } 10%, 30% { transform: rotate(-14deg); } 20%, 40% { transform: rotate(14deg); } }
@media (prefers-reduced-motion: reduce) { .phone { animation: none; } }
@media (max-width: 600px) { .lines { left: 10px; right: 10px; bottom: 76px; width: auto; translate: none; } }
</style>
