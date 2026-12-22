<script setup lang="ts">
import { useGame } from '@/game'
import { formatClock } from '@/lib/format'
import type { RadioMessage } from '@/lib/types'
import BasePanel from './BasePanel.vue'
import FmsBadge from './FmsBadge.vue'

const game = useGame()
const callsign = (m: RadioMessage) => game.vehicles.get(m.vehicleId)?.callsign ?? ''
const isOpenRequest = (m: RadioMessage) => m.status === 5 && !m.handled
function locate(message: RadioMessage) {
  const vehicle = game.vehicles.get(message.vehicleId)
  if (vehicle) game.locate(vehicle)
}
</script>

<template>
  <BasePanel title="Funk">
    <ul>
      <li v-for="message in game.radio" :key="message.id" :class="{ open: isOpenRequest(message) }">
        <time class="muted" :datetime="message.createdAt">{{ formatClock(message.createdAt) }}</time>
        <FmsBadge :status="message.status" />
        <button class="link" :aria-label="`${callsign(message)} auf der Karte zeigen`" title="Auf der Karte zeigen" @click="locate(message)">⊙</button>
        <button v-if="isOpenRequest(message)" class="link text request" @click="game.openTransport(message.vehicleId)">
          <strong>{{ callsign(message) }}</strong> {{ message.text }}
        </button>
        <span v-else class="text"><strong>{{ callsign(message) }}</strong> {{ message.text }}</span>
        <button
          v-if="message.missionId && game.missions.has(message.missionId)" class="btn btn-small"
          @click="game.dialog = { kind: 'mission', id: message.missionId }"
        >
          Zum Einsatz
        </button>
      </li>
    </ul>
    <p v-if="!game.radio.length" class="empty">Noch keine Funkmeldungen.</p>
  </BasePanel>
</template>

<style scoped>
ul { margin: 0; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 8px; padding: 4px 8px; border-bottom: 1px solid var(--line); }
.text { flex: 1; min-width: 0; }
strong { color: #fff; }
.open { background: color-mix(in srgb, var(--fms-5) 25%, var(--surface-1)); }
.request { text-align: left; text-decoration: underline; color: #fff; }
</style>
