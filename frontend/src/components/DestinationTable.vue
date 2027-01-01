<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { closedFor } from '@/lib/clinic'
import { formatDuration, formatNumber } from '@/lib/format'
import { usable } from '@/lib/persons'
import type { TransportDestination } from '@/lib/types'

/** Krankenhäuser oder Gebäude mit Zellen als Transportziel. `chosen` ist schon angemeldet. */
const props = withDefaults(defineProps<{ destinations: TransportDestination[]; patient: boolean; busy: boolean; chosen?: number; verb?: string }>(), { chosen: undefined, verb: 'Anfahren' })
const emit = defineEmits<{ choose: [destination: TransportDestination] }>()
const game = useGame()
const place = computed(() => (props.patient ? 'Betten' : 'Zellen'))
const OWNER = { OWN: 'eigenes', ALLIANCE: 'Verbund', MISSION: 'Einsatzbesitzer' }
</script>

<template>
  <div class="scroll">
    <table class="table cards">
      <thead>
        <tr>
          <th scope="col">Ziel</th><th scope="col">Besitzer</th><th scope="col">Fahrzeit</th>
          <th v-if="patient" scope="col">Fachabteilung</th>
          <th scope="col">Freie {{ place }}</th><th scope="col">Credits</th><th scope="col"><span class="muted">Aktion</span></th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="d in destinations" :key="d.buildingId" :class="{ off: !usable(d), chosen: chosen === d.buildingId }">
          <td class="main"><strong>{{ d.name }}</strong>
            <small v-if="closedFor(d.closure, game.now)" class="no">Abgemeldet, noch {{ closedFor(d.closure, game.now) }}: {{ d.closure!.reason }}. Zwangsbelegung, die Übergabe dauert länger.</small>
            <small v-else-if="d.room" :class="d.room.free ? 'yes' : 'no'">{{ d.room.label }} {{ d.room.free ? 'frei, wird vorbereitet' : 'belegt' }}</small></td>
          <td>{{ OWNER[d.owner] }}</td>
          <td data-label="Fahrzeit">{{ d.seconds === undefined ? 'keine Straßenverbindung' : formatDuration(d.seconds) }}<small v-if="d.far" class="no"> zu weit</small></td>
          <td v-if="patient" data-label="Fachabteilung" :class="d.suitable ? 'yes' : 'no'">{{ d.suitable ? '✓ ja' : '✗ nein' }}</td>
          <td data-label="Frei">{{ d.free }} von {{ d.capacity }}</td>
          <td data-label="Credits">{{ formatNumber(d.credits) }}</td>
          <td class="num">
            <button class="btn btn-small btn-primary" data-guide="transport-go" :disabled="busy || !usable(d) || chosen === d.buildingId" :aria-label="`${d.name}: ${verb}`" @click="emit('choose', d)">{{ chosen === d.buildingId ? 'Angemeldet' : verb }}</button>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.scroll { overflow-x: auto; }
.off { opacity: 0.6; }
.chosen { background: color-mix(in srgb, var(--accent-strong) 30%, transparent); }
.main small { display: block; overflow-wrap: anywhere; }
.yes { color: #7bd88f; }
.no { color: #ff9d9d; }
</style>
