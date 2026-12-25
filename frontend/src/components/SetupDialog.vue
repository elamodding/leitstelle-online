<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import type { PlayerSettings } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import PlayStyleFields from './PlayStyleFields.vue'

/** Erste Frage an ein neues Konto, noch vor der Einführung. Schließen geht erst mit einer Antwort. */
const game = useGame()
/** Wer so ein Spiel kennt, stellt gleich alles selbst ein. */
const expert = ref(false)
const calls = ref<PlayerSettings['calls']>('ALL')
const reports = ref(true)
const busy = ref(false)

async function save(change: Partial<PlayerSettings>) {
  if (!game.me) return
  busy.value = true
  const profile = await game.attempt(() => game.saveSettings({ ...change, setup: false }))
  busy.value = false
  if (!profile) return
  if (![...game.buildings.values()].some((b) => !b.allianceId)) game.dialog = { kind: change.tutorial ? 'intro' : 'start' }
}
const beginner = () => save({ simple: true, tutorial: true, learning: true, calls: 'NONE', situationReports: false })
const known = () => save({ simple: false, tutorial: false, learning: false, calls: calls.value, situationReports: reports.value })
</script>

<template>
  <BaseDialog :title="expert ? 'Wie möchtest du spielen?' : `Willkommen, ${game.me?.name}!`" fixed>
    <form v-if="expert" id="setup" class="form" @submit.prevent="known">
      <PlayStyleFields v-model:calls="calls" v-model:reports="reports" />
      <p class="muted">Alles lässt sich später in den Einstellungen ändern.</p>
    </form>
    <div v-else class="form">
      <p class="question">Hast du schon einmal ein Leitstellenspiel gespielt?</p>
      <button class="choice" :disabled="busy" @click="beginner">
        <strong>Nein, zeig mir alles</strong>
        <span>Schritt für Schritt bis zum ersten Einsatz. Du siehst zuerst nur das Nötigste, den Rest schaltest du später dazu.</span>
      </button>
      <button class="choice" :disabled="busy" @click="expert = true">
        <strong>Ja, ich kenne mich aus</strong>
        <span>Alle Bereiche sofort, ohne Einführung. Du legst fest, wie Notrufe und Funk ablaufen.</span>
      </button>
      <label class="check"><input type="checkbox" :checked="game.sound" @change="game.toggleSound" /> Ton bei neuen Einsätzen</label>
    </div>
    <template v-if="expert" #footer>
      <button class="btn" @click="expert = false">Zurück</button>
      <button class="btn btn-primary" form="setup" :disabled="busy">Los geht’s</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 18px; }
.question { font-size: 17px; }
.choice { display: grid; gap: 4px; padding: 16px 18px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius); text-align: left; transition: background-color var(--quick), border-color var(--quick); }
.choice strong { color: #fff; font: 700 22px/1.2 var(--font-head); }
.choice span { color: var(--text-muted); }
.choice:hover { background: var(--surface-3); border-color: var(--accent); }
.check { display: flex; align-items: center; gap: 8px; }
</style>
