<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { isRinging } from '@/lib/call'
import type { CrewCall, Mission } from '@/lib/types'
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

/** Einzelruf einer Besatzung. Er steht vor den Notrufen, denn er wartet nicht lange. */
const crew = computed(() => (game.dialog?.kind !== 'crewCall' && (game.crewCall?.state === 'RINGING' || game.crewCall?.state === 'ACTIVE') ? game.crewCall : undefined))

/** Auf dem Handy ist neben einem laufenden Gespräch und dem Menü der Karte kein Platz, danach steht die Zeile wieder da. */
const covered = computed(() => {
  const open = game.dialog?.kind === 'mission' ? game.missions.get(game.dialog.id) : undefined
  return game.dialog?.kind === 'crewCall' || !!open && isRinging(open) || game.layerMenu
})

async function pickUpCrew(call: CrewCall) {
  if (call.state === 'RINGING') {
    game.readyToTalk()
    const answered = await game.attempt(() => api.answerCrew(call.id))
    if (!answered) return
    game.adoptCrewCall(answered)
  }
  if (game.crewCall) game.dialog = { kind: 'crewCall' }
}

async function pickUp(mission: Mission) {
  if (!mission.call?.answered) {
    game.pickUp(mission.id)
    await game.attempt(() => api.answerCall(mission.id))
  }
  if (game.missions.has(mission.id)) game.dialog = { kind: 'mission', id: mission.id }
}
</script>

<template>
  <aside v-if="(line || crew) && !viewedPlayer" class="lines call-lines" :class="{ raised: game.dialog?.kind === 'mission', covered }" aria-label="Wartende Anrufe">
    <p v-if="crew" class="crew" :class="{ held: crew.state === 'ACTIVE' }" role="status">
      <OrgIcon class="phone" org="call" />
      <span>{{ crew.state === 'ACTIVE' ? 'Einzelruf gehalten' : 'Einzelruf' }}<small>{{ crew.callsign }}</small></span>
      <button class="btn btn-small" @click="pickUpCrew(crew)">{{ crew.state === 'ACTIVE' ? 'Fortsetzen' : 'Annehmen' }}</button>
    </p>
    <p v-if="line" :class="{ held: line.call?.answered }" role="status">
      <OrgIcon class="phone" org="call" />
      <span>{{ line.call?.answered ? 'Gespräch gehalten' : 'Notruf 112 klingelt' }}<small v-if="lines.length > 1">und {{ lines.length - 1 }} weitere</small></span>
      <button class="btn btn-small" @click="pickUp(line)">{{ line.call?.answered ? 'Fortsetzen' : 'Annehmen' }}</button>
    </p>
  </aside>
</template>

<style scoped>
.lines { position: fixed; z-index: 2000; left: 50%; bottom: 72px; translate: -50%; width: max-content; max-width: calc(100vw - 20px); }
/* Kleine Fenster haben ihre Knöpfe genau dort, wo der Hinweis sonst liegt. */
@media (min-width: 800px) {
  :global(body:has(dialog[open]:not(.wide, .full)) .lines.call-lines) { top: 12px; bottom: auto; }
}
/* Über der Knopfleiste des Einsatzfensters, sonst verdecken Anrufe „Alarmieren“. */
.raised { bottom: 150px; }
p { display: flex; align-items: center; gap: 10px; padding: 8px 12px; border: 1px solid #fff; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-weight: 600; box-shadow: 0 4px 16px rgb(0 0 0 / 60%); }
.held { background: var(--surface-3); border-color: var(--border); }
p + p { margin-top: 6px; }
.crew:not(.held) { background: var(--surface-2); border-color: var(--brand-red); }
small { display: block; font-weight: 400; }
.btn { margin-left: auto; }
.phone { animation: shake 1s infinite; }
.held .phone { animation: none; }
.lines { animation: arrive var(--calm) var(--ease); }
@keyframes arrive { from { opacity: 0; transform: translateY(12px); } }
@keyframes shake { 0%, 50%, 100% { transform: none; } 10%, 30% { transform: rotate(-14deg); } 20%, 40% { transform: rotate(14deg); } }
@media (prefers-reduced-motion: reduce) { .phone { animation: none; } }
@media (max-width: 600px) { .lines { left: 10px; right: 10px; bottom: 76px; width: auto; translate: none; } .raised { bottom: 200px; } .covered { display: none; } }
/* So lassen sich auch die letzten Knöpfe eines Fensters unter dem Hinweis hervorschieben. */
@media (max-width: 799px) and (min-height: 501px) {
  :global(body:has(.call-lines) dialog[open] .frame > .content::after) { content: ''; display: block; height: 170px; }
}
/* Quer am Handy liegen Knöpfe und Hinweise unten, oben in der Mitte stört der Anruf am wenigsten. */
@media (max-height: 500px) { .lines, .raised { left: 50%; right: auto; top: max(6px, env(safe-area-inset-top)); bottom: auto; width: max-content; max-width: 60vw; translate: -50%; } }
</style>
