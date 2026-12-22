<script setup lang="ts">
import { useGame } from '@/game'
import { formatClock } from '@/lib/format'
import BasePanel from './BasePanel.vue'
import FmsBadge from './FmsBadge.vue'

const game = useGame()
</script>

<template>
  <BasePanel title="Funk">
    <ul>
      <li v-for="message in game.radio" :key="message.id">
        <time class="muted" :datetime="message.createdAt">{{ formatClock(message.createdAt) }}</time>
        <FmsBadge :status="message.status" />
        <span class="text">
          <strong>{{ game.vehicles.get(message.vehicleId)?.callsign }}</strong> {{ message.text }}
        </span>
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
</style>
