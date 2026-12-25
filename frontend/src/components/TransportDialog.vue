<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import type { TransportDestination, TransportOptions } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'

/** Sprechwunsch bearbeiten: Krankenhaus oder Zelle wählen. */
const props = defineProps<{ vehicleId: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const options = ref<TransportOptions>()
const failed = ref(false)
const busy = ref(false)

const vehicle = computed(() => game.vehicles.get(props.vehicleId))
const patient = computed(() => options.value?.person.kind !== 'PRISONER')
const wanted = computed(() => [...new Set(options.value?.persons.map((p) => p.department).filter(Boolean))].join(', '))
const place = computed(() => (patient.value ? 'Betten' : 'Zellen'))
const OWNER = { OWN: 'eigenes', ALLIANCE: 'Verbund', MISSION: 'Einsatzbesitzer' }
const usable = (d: TransportDestination) => d.free > 0 && d.seconds !== undefined

async function load() {
  failed.value = false
  const result = await game.attempt(() => api.transportOptions(props.vehicleId))
  if (result) options.value = result
  else failed.value = true
}
onMounted(load)

// Belegung und Ausbau ändern sich, während das Fenster offen ist.
const occupancy = computed(() =>
  [...game.buildings.values()].filter((b) => (patient.value ? b.beds : b.cells))
    .map((b) => `${b.id}:${b.occupied}:${b.extensions.length}`).join(),
)
watch(occupancy, () => options.value && !busy.value && vehicle.value?.status === 5 && void load())
// Zurückgerufen oder in einem anderen Tab erledigt.
watch(() => vehicle.value?.status, (status) => status !== 5 && !busy.value && emit('close'))

async function send(destination: TransportDestination) {
  busy.value = true
  const done = await game.attempt(async () => {
    await api.transport(props.vehicleId, destination.buildingId)
    return true
  })
  busy.value = false
  if (done) emit('close')
  else void load()
}
</script>

<template>
  <BaseDialog title="Sprechwunsch bearbeiten" @close="emit('close')">
    <div class="body">
      <p v-if="options" class="person">
        <strong>{{ vehicle?.callsign }}</strong> fragt nach dem Ziel für
        <template v-if="options.persons.length > 1">
          <strong>{{ options.persons.length }} {{ patient ? 'Patienten' : 'Gefangene' }}</strong><template v-if="wanted">, benötigt wird {{ wanted }}</template>.
          Wer am Ziel keinen Platz findet, bleibt an der Einsatzstelle.
        </template>
        <template v-else><strong>{{ options.person.name }}</strong><template v-if="wanted">, benötigt wird {{ wanted }}</template>.</template>
      </p>
      <p v-if="options?.escort" class="person">Wegen der schweren Verletzungen begleitet <strong>{{ options.escort }}</strong> den Transport und ist nach der Übergabe wieder frei.</p>
      <p v-if="failed && !options" class="empty">Die Ziele konnten nicht geladen werden. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
      <p v-else-if="!options" class="empty">Ziele und Fahrzeiten werden geladen …</p>
      <template v-else-if="options.destinations.length">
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
              <tr v-for="d in options.destinations" :key="d.buildingId" :class="{ off: !usable(d) }">
                <td class="main"><strong>{{ d.name }}</strong></td>
                <td>{{ OWNER[d.owner] }}</td>
                <td data-label="Fahrzeit">{{ d.seconds === undefined ? 'keine Straßenverbindung' : formatDuration(d.seconds) }}</td>
                <td v-if="patient" data-label="Fachabteilung" :class="d.suitable ? 'yes' : 'no'">{{ d.suitable ? '✓ ja' : '✗ nein' }}</td>
                <td data-label="Frei">{{ d.free }} von {{ d.capacity }}</td>
                <td data-label="Credits">{{ formatNumber(d.credits) }}</td>
                <td class="num">
                  <button class="btn btn-small btn-primary" data-guide="transport-go" :disabled="busy || !usable(d)" :aria-label="`${d.name} anfahren`" @click="send(d)">Anfahren</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="!options.destinations.some(usable)" class="empty">Alles belegt. {{ place }} werden nach einiger Zeit wieder frei.</p>
        <p v-else-if="patient && !options.destinations.some((d) => d.suitable)" class="hint">
          Keines dieser Krankenhäuser hat diese Fachabteilung. Du kannst sie in den Details deines Krankenhauses ausbauen.
        </p>
      </template>
      <p v-else class="empty">Du hast dafür noch kein Gebäude.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { padding: 12px; }
.person { margin-bottom: 10px; }
.scroll { overflow-x: auto; }
.off { opacity: 0.6; }
.yes { color: #7bd88f; }
.no { color: #ff9d9d; }
.hint { padding: 10px 0 0; color: var(--text-muted); }
</style>
