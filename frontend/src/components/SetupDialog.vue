<script setup lang="ts">
import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import type { PlayerSettings } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import PlayStyleFields from './PlayStyleFields.vue'

/** Erste Fragen an ein neues Konto, noch vor der Einführung. Schließen geht erst mit einer Antwort. */
const game = useGame()
const calls = ref<PlayerSettings['calls']>('ALL')
const reports = ref(true)
const tutorial = ref(true)
const busy = ref(false)

async function save() {
  if (!game.me) return
  busy.value = true
  const settings = { ...game.me.settings, calls: calls.value, situationReports: reports.value, tutorial: tutorial.value, learning: tutorial.value, setup: false }
  const profile = await game.attempt(() => api.saveSettings(settings))
  busy.value = false
  if (!profile) return
  game.apply({ type: 'me.updated', at: '', data: profile })
  if (![...game.buildings.values()].some((b) => !b.allianceId)) game.dialog = { kind: tutorial.value ? 'intro' : 'start' }
}
</script>

<template>
  <BaseDialog title="Wie möchtest du spielen?" fixed>
    <form id="setup" class="form" @submit.prevent="save">
      <p>Willkommen, {{ game.me?.name }}! Entscheide kurz, wie deine Leitstelle arbeiten soll. In den Einstellungen kannst du alles jederzeit ändern. Danach geht es los.</p>
      <PlayStyleFields v-model:calls="calls" v-model:reports="reports" />
      <label class="check"><input type="checkbox" :checked="game.sound" @change="game.toggleSound" /> Ton bei neuen Einsätzen und Notrufen</label>
      <label class="check"><input v-model="tutorial" type="checkbox" /> Einführung mit Bildern zeigen, sie führt dich Schritt für Schritt. Empfohlen, wenn du so ein Spiel noch nie gespielt hast</label>
      <p v-if="tutorial && calls !== 'NONE'" class="muted">Während der Einführung klingelt es noch nicht, die Notrufe beginnen danach.</p>
    </form>
    <template #footer><button class="btn btn-primary" form="setup" :disabled="busy">Los geht’s</button></template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 16px; padding: 16px; }
.check { display: flex; align-items: center; gap: 8px; }
</style>
