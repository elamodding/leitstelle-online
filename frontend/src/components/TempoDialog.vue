<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { allowed, factorText, gapText, SPEEDS } from '@/lib/tempo'
import BaseDialog from './BaseDialog.vue'
import MissionLimit from './MissionLimit.vue'

/** Jede Auswahl gilt sofort. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const speed = computed(() => game.me?.gameSpeed ?? 1)
const tempo = computed(() => game.me?.tempo)
const speeds = computed(() => {
  const values = allowed(SPEEDS.map((s) => s.value), game.limits.maxSpeed, speed.value)
  return SPEEDS.filter((s) => values.includes(s.value))
})
const gap = computed(() => gapText(game.limits.missionSeconds / Math.min(speed.value || 1, game.limits.maxSpeed)))

async function change(values: Parameters<typeof game.setTempo>[0]) {
  busy.value = true
  await game.setTempo(values)
  busy.value = false
}
</script>

<template>
  <BaseDialog title="Einsatztempo" @close="emit('close')">
    <fieldset class="body" :disabled="busy || !!viewedPlayer">
      <section>
        <h3>Wie oft kommen neue Einsätze?</h3>
        <div class="steps" role="group" aria-label="Häufigkeit neuer Einsätze">
          <button type="button" class="btn step" :class="{ on: !speed }" :aria-pressed="!speed" @click="change({ speed: 0 })"><strong>Pause</strong><small>nichts Neues</small></button>
          <button v-for="s in speeds" :key="s.value" type="button" class="btn step" :class="{ on: s.value === speed }" :aria-pressed="s.value === speed" @click="change({ speed: s.value })">
            <strong>{{ factorText(s.value) }}</strong><small>{{ s.label }}</small>
          </button>
        </div>
        <p v-if="speed" class="muted">Im Schnitt alle {{ gap }}, solange deine Wachen noch Platz für Einsätze haben. Nachts und bei Events kann es abweichen.</p>
        <p v-else class="muted">Es kommen keine neuen Einsätze. Laufende gehen weiter.</p>
      </section>
      <section v-if="tempo">
        <h3>Damit es nicht zu viel wird</h3>
        <MissionLimit />
        <p class="muted">Das Limit gilt für alle Einsätze, die von selbst entstehen, auch wenn Disponenten für dich arbeiten. Extras vom Team, Kontrollen, Übungen und laufende Absicherungen kommen obendrauf.</p>
        <label class="check"><input type="checkbox" :checked="tempo.pauseAway" @change="change({ pauseAway: ($event.target as HTMLInputElement).checked })" /><span>Anhalten, sobald ich das Spiel verlasse<small class="muted">Sonst kommen noch eine Weile neue Einsätze. Disponenten in deiner Leitstelle arbeiten trotzdem.</small></span></label>
      </section>
    </fieldset>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 22px; min-width: 0; margin: 0; padding: 16px; border: 0; }
section { display: grid; gap: 8px; }
h3, p { margin: 0; }
.steps { display: grid; grid-template-columns: repeat(auto-fill, minmax(104px, 1fr)); gap: 6px; }
.step { display: grid; justify-items: center; gap: 1px; padding: 8px 4px; }
.step strong { font-size: 1.1rem; }
.step small { color: var(--text-muted); }
.on, .on:hover:not(:disabled) { border-color: var(--accent-strong); background: var(--accent-strong); color: #fff; }
.on small { color: inherit; }
.check { display: flex; align-items: flex-start; gap: 8px; }
.check small { display: block; }
</style>
