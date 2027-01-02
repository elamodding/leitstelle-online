<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import type { StationGap } from '@/lib/types'

/** Wachen, deren Fahrzeuge alle im Einsatz sind, mit einem Vorschlag, wer dort so lange einspringt. */
const game = useGame()
const RELOAD_MS = 60_000
/** Nach einer Änderung kurz warten, meist rücken mehrere Fahrzeuge zugleich aus. */
const SETTLE_MS = 2_000
/** Wer viele Wachen hat, bei dem ändert sich ständig etwas. Öfter fragt das Fenster trotzdem nicht nach. */
const PAUSE_MS = 10_000
const gaps = ref<StationGap[]>([])
/** „Nicht jetzt“ gilt, bis die Wache das nächste Mal leer wird. */
const later = ref(new Set<string>())
const busy = ref(0)
const key = (g: StationGap) => `${g.buildingId}:${g.since}`
const active = computed(() => !viewedPlayer && game.has('stationCover') && game.coverHints && game.buildings.size > 1)
const shown = computed(() => (active.value ? gaps.value.filter((g) => !later.value.has(key(g))) : []))
const first = computed(() => shown.value[0])

/** Nur wenn irgendwo eine Wache ohne freies Fahrzeug ist, lohnt sich die Nachfrage. */
const empty = computed(() => {
  const free = new Map<number, boolean>()
  for (const v of game.vehicles.values()) {
    if (v.reserve || game.vehicleType.get(v.typeId)?.capabilities.air) continue
    free.set(v.buildingId, !!free.get(v.buildingId) || ((v.status === 1 || v.status === 2) && !v.missionId && !v.stagingId && !v.offDuty))
  }
  return [...free].filter(([, any]) => !any).map(([id]) => id).sort((a, b) => a - b).join()
})
let timer: ReturnType<typeof setTimeout> | undefined
let request = 0
let loaded = 0
/** Eine Nachfrage ist schon geplant, weitere Änderungen schieben sie nicht hinaus. */
let soon = false
async function load() {
  clearTimeout(timer)
  soon = false
  loaded = Date.now()
  const current = ++request
  if (!active.value || !empty.value) {
    gaps.value = []
    return
  }
  // Ohne Meldung bei einem Fehler, der nächste Versuch kommt von selbst.
  const list = await api.stationGaps().catch(() => undefined)
  if (current !== request) return
  if (list) gaps.value = list
  timer = setTimeout(load, RELOAD_MS)
}
watch([active, empty, () => [...game.stagingAreas.values()].map((a) => a.coversId).join()], () => {
  if (soon) return
  soon = true
  clearTimeout(timer)
  timer = setTimeout(load, Math.max(SETTLE_MS, loaded + PAUSE_MS - Date.now()))
}, { immediate: true })
onBeforeUnmount(() => {
  request++
  clearTimeout(timer)
})

async function cover(gap: StationGap) {
  busy.value = gap.buildingId
  const area = await game.attempt(() => api.coverStation(gap.buildingId, gap.vehicleId))
  if (area) game.toast(`${gap.callsign} besetzt die Wache „${gap.station}“.`, 'success')
  busy.value = 0
  await load()
}
const minutes = (gap: StationGap) => Math.max(1, Math.round(gap.seconds / 60))
</script>

<template>
  <div v-if="first" class="cover" role="status">
    <p><strong>{{ first.station }} ist leer.</strong> {{ first.callsign }} ({{ first.type }}) von {{ first.from }} kann dort einspringen, Fahrzeit etwa {{ minutes(first) }}&nbsp;Min.</p>
    <p class="actions">
      <button class="btn btn-small btn-primary" :disabled="!!busy" @click="cover(first)">Verlegen</button>
      <button class="btn btn-small" :disabled="!!busy" @click="later = new Set([...later, key(first)])">Nicht jetzt</button>
      <span v-if="shown.length > 1" class="muted">{{ shown.length - 1 }} weitere leere {{ shown.length === 2 ? 'Wache' : 'Wachen' }}</span>
    </p>
  </div>
</template>

<style scoped>
.cover { display: grid; gap: 6px; padding: 8px 10px; background: var(--surface-3); border-bottom: 1px solid var(--line); border-left: 3px solid var(--brand-red); }
.cover p { margin: 0; overflow-wrap: anywhere; }
.actions { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
</style>
