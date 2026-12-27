<script setup lang="ts">
import { ref, watchEffect } from 'vue'
import { useGame } from '@/game'
import { formatClock } from '@/lib/format'
import type { RadioMessage } from '@/lib/types'
import { loadVoices } from '@/speech'
import BasePanel from './BasePanel.vue'
import FmsBadge from './FmsBadge.vue'

const game = useGame()
const HELP = 'Verbundsfunk: Du hörst auch die Funkmeldungen der anderen Mitglieder deines Verbunds. Ihre Sprechwünsche beantwortest du nur, wenn dein Rang das erlaubt.'
const busy = ref(false)
/** Sprechwünsche anderer zählen nur als offen, wenn der eigene Rang sie beantworten darf. */
const isOpenRequest = (m: RadioMessage) => m.status === 5 && !m.handled && game.mayAnswer(m)
  // „Nicht ausrückefähig“ ist nur eine Meldung, da gibt es nichts zu entscheiden.
  && (!!m.request || (game.findVehicle(m.vehicleId)?.status ?? 0) !== 6)
// Ohne das Verzeichnis der Aufnahmen ist nicht bekannt, was sich anhören lässt.
watchEffect(() => {
  if (game.voice && game.has('radioVoice')) void loadVoices()
})
function locate(message: RadioMessage) {
  const vehicle = game.findVehicle(message.vehicleId)
  if (vehicle) game.locate(vehicle)
}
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
      <li v-for="message in game.radio" :key="message.id" :class="{ open: isOpenRequest(message), other: !game.isMine(message), control: message.control }">
        <time class="muted" :datetime="message.createdAt">{{ formatClock(message.createdAt) }}</time>
        <FmsBadge v-if="!message.control" :status="message.status" />
        <span v-else class="desk" aria-hidden="true">LS</span>
        <button v-if="game.findVehicle(message.vehicleId)" class="link" :aria-label="`${message.callsign} auf der Karte zeigen`" title="Auf der Karte zeigen" @click="locate(message)">⊙</button>
        <button v-if="isOpenRequest(message)" class="link text request" data-guide="radio-request" :disabled="busy" :title="message.request ? 'Mit „Kommen“ antworten' : 'Transportziel wählen'" @click="open(message)">
          <strong>{{ message.callsign }}</strong><span v-if="!game.isMine(message)" class="muted"> ({{ game.memberName(message.userId) }})</span> {{ message.text }}
        </button>
        <span v-else class="text">
          <strong>{{ message.control ? 'Leitstelle' : message.callsign }}</strong>
          <span v-if="!game.isMine(message)" class="muted"> ({{ game.memberName(message.userId) }})</span>
          {{ message.text }}
        </span>
        <button v-if="!isOpenRequest(message) && game.canListen(message)" class="link" :aria-label="`Funkspruch von ${message.control ? 'Leitstelle' : message.callsign} anhören`" title="Anhören" @click="game.listen(message)">▶</button>
        <button
          v-if="message.missionId && game.missions.has(message.missionId)" class="btn btn-small btn-quiet"
          @click="game.dialog = { kind: 'mission', id: message.missionId }"
        >
          Zum Einsatz
        </button>
      </li>
    </TransitionGroup>
    <p v-if="!game.radio.length" class="empty">Noch keine Funkmeldungen.</p>
  </BasePanel>
</template>

<style scoped>
ul { margin: 0; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 8px; padding: 5px 10px; border-bottom: 1px solid var(--line); }
.entry-enter-active, .entry-move { transition: opacity var(--calm), transform var(--calm) var(--ease), background-color 0.8s; }
.entry-enter-from { opacity: 0; transform: translateY(-10px); }
.text { flex: 1; min-width: 0; }
strong { color: #fff; }
.open { background: color-mix(in srgb, var(--fms-5) 25%, var(--surface-1)); }
.other { box-shadow: inset 3px 0 var(--fms-7); }
.control { box-shadow: inset 3px 0 var(--brand-red); }
.desk { display: inline-grid; place-items: center; min-width: 20px; padding: 0 3px; border: 1px solid var(--brand-red); border-radius: 3px; color: #fff; font-size: 11px; font-weight: 700; }
.help { display: inline-grid; place-items: center; width: 18px; height: 18px; border: 1px solid var(--border); border-radius: 50%; color: var(--text-muted); cursor: help; }
.request { text-align: left; text-decoration: underline; color: #fff; }
</style>
