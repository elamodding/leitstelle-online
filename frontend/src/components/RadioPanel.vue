<script setup lang="ts">
import { ref, watchEffect } from 'vue'
import { useGame } from '@/game'
import type { RadioMessage } from '@/lib/types'
import { loadVoices } from '@/speech'
import BasePanel from './BasePanel.vue'
import RadioEntry from './RadioEntry.vue'

const game = useGame()
const HELP = 'Verbundsfunk: Du hörst auch die Funkmeldungen der anderen Mitglieder deines Verbunds. Ihre Sprechwünsche beantwortest du nur, wenn dein Rang das erlaubt.'
const busy = ref(false)
// Ohne das Verzeichnis der Aufnahmen ist nicht bekannt, was sich anhören lässt.
watchEffect(() => {
  if (game.voice && game.has('radioVoice')) void loadVoices()
})
async function open(message: RadioMessage) {
  if (!message.request) return game.openTransport(message.vehicleId)
  busy.value = true
  await game.answerReport(message)
  busy.value = false
}
async function toggleAllianceRadio() {
  busy.value = true
  await game.toggleAllianceRadio()
  busy.value = false
}
</script>

<template>
  <BasePanel title="Funk">
    <template #actions>
      <button
        v-if="game.has('radioVoice')" class="btn btn-small" :aria-pressed="game.voice" title="Angenommene Sprechwünsche mit Stimme hören"
        @click="game.toggleVoice"
      >
        Stimme: {{ game.voice ? 'An' : 'Aus' }}
      </button>
      <button v-if="game.alliance" class="btn btn-small" :aria-pressed="game.me?.settings.allianceRadio" :disabled="busy" @click="toggleAllianceRadio">
        Verbundsfunk: {{ game.me?.settings.allianceRadio ? 'An' : 'Aus' }}
      </button>
      <span v-if="game.alliance" class="help" role="img" tabindex="0" :title="HELP" :aria-label="HELP">?</span>
    </template>
    <TransitionGroup tag="ul" name="entry">
      <RadioEntry v-for="message in game.radio" :key="message.id" :message="message" :busy="busy" @answer="open(message)" />
    </TransitionGroup>
    <p v-if="!game.radio.length" class="empty">Noch keine Funkmeldungen.</p>
  </BasePanel>
</template>

<style scoped>
ul { margin: 0; padding: 0; list-style: none; }
.entry-enter-active, .entry-move { transition: opacity var(--calm), transform var(--calm) var(--ease), background-color 0.8s; }
.entry-enter-from { opacity: 0; transform: translateY(-10px); }
.help { display: inline-grid; place-items: center; width: 18px; height: 18px; border: 1px solid var(--border); border-radius: 50%; color: var(--text-muted); cursor: help; }
</style>
