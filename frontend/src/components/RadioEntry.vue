<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatClock } from '@/lib/format'
import type { RadioMessage } from '@/lib/types'
import FmsBadge from './FmsBadge.vue'

/** Eine Meldung im Funk. Als eigener Baustein fragt nur sie nach ihrem Fahrzeug, sonst entstünde das ganze Fenster mit jeder Bewegung neu. */
const props = defineProps<{ message: RadioMessage; busy: boolean }>()
defineEmits<{ answer: [] }>()
const game = useGame()
const vehicle = computed(() => game.findVehicle(props.message.vehicleId))
const mine = computed(() => game.isMine(props.message))
/** Sprechwünsche anderer zählen nur als offen, wenn der eigene Rang sie beantworten darf. */
const waiting = computed(() => props.message.status === 5 && !props.message.handled && game.mayAnswer(props.message)
  // „Nicht ausrückefähig“ ist nur eine Meldung, da gibt es nichts zu entscheiden.
  && (!!props.message.request || (vehicle.value?.status ?? 0) !== 6))
</script>

<template>
  <li :class="{ open: waiting, other: !mine, control: message.control }">
    <time class="muted" :datetime="message.createdAt">{{ formatClock(message.createdAt) }}</time>
    <FmsBadge v-if="!message.control" :status="message.status" />
    <span v-else class="desk" aria-hidden="true">LS</span>
    <button v-if="vehicle" class="link" :aria-label="`${message.callsign} auf der Karte zeigen`" title="Auf der Karte zeigen" @click="game.locate(vehicle)">⊙</button>
    <button v-if="waiting" class="link text request" data-guide="radio-request" :disabled="busy" :title="message.request ? 'Mit „Kommen“ antworten' : 'Transportziel wählen'" @click="$emit('answer')">
      <strong>{{ message.callsign }}</strong><span v-if="!mine" class="muted"> ({{ game.memberName(message.userId) }})</span> {{ message.text }}
    </button>
    <span v-else class="text">
      <strong>{{ message.control ? 'Leitstelle' : message.callsign }}</strong>
      <span v-if="!mine" class="muted"> ({{ game.memberName(message.userId) }})</span>
      {{ message.text }}
    </span>
    <button v-if="!waiting && game.canListen(message)" class="link" :aria-label="`Funkspruch von ${message.control ? 'Leitstelle' : message.callsign} anhören`" title="Anhören" @click="game.listen(message)">▶</button>
    <button
      v-if="message.missionId && game.missions.has(message.missionId)" class="btn btn-small btn-quiet"
      @click="game.dialog = { kind: 'mission', id: message.missionId }"
    >
      Zum Einsatz
    </button>
  </li>
</template>

<style scoped>
li { display: flex; align-items: center; gap: 8px; padding: 5px 10px; border-bottom: 1px solid var(--line); }
.text { flex: 1; min-width: 0; }
strong { color: #fff; }
.open { background: color-mix(in srgb, var(--fms-5) 25%, var(--surface-1)); }
.other { box-shadow: inset 3px 0 var(--fms-7); }
.control { box-shadow: inset 3px 0 var(--brand-red); }
.desk { display: inline-grid; place-items: center; min-width: 20px; padding: 0 3px; border: 1px solid var(--brand-red); border-radius: 3px; color: #fff; font-size: 11px; font-weight: 700; }
.request { text-align: left; text-decoration: underline; color: #fff; }
</style>
