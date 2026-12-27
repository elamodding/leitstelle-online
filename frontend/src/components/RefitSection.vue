<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { REFIT_NAMES, refitValue } from '@/lib/refit'
import type { RefitOption, RefitOverview, Vehicle } from '@/lib/types'
import UiIcon from './UiIcon.vue'

/** Umrüsten im Feuerwehrtechnischen Zentrum. Werte und Preise nennt der Server. */
const props = defineProps<{ vehicle: Vehicle }>()
const game = useGame()
const overview = ref<RefitOverview>()
const chosen = ref<RefitOption>()
const busy = ref(false)
const leaving = ref(false)

async function load() {
  overview.value = (await game.attempt(() => api.refits(props.vehicle.id))) ?? overview.value
}
watch(() => [props.vehicle.id, props.vehicle.refitUntil, props.vehicle.status, JSON.stringify(props.vehicle.refits)], load, { immediate: true })

const running = computed(() => overview.value?.running)
const left = computed(() => (running.value ? Math.max(0, (Date.parse(running.value.endsAt) - game.now) / 1000) : 0))
const share = computed(() => {
  const r = running.value
  return r ? Math.min(100, Math.max(0, ((game.now - Date.parse(r.startedAt)) / Math.max(1, Date.parse(r.endsAt) - Date.parse(r.startedAt))) * 100)) : 0
})

async function run(action: () => Promise<RefitOverview>) {
  busy.value = true
  overview.value = (await game.attempt(action)) ?? overview.value
  busy.value = false
  chosen.value = undefined
  leaving.value = false
}
const start = (option: RefitOption) => run(() => api.refit(props.vehicle.id, option.kind, option.cost))
const cancel = () => run(() => api.cancelRefit(props.vehicle.id))
</script>

<template>
  <h3>Umrüsten <span class="muted">Feuerwehrtechnisches Zentrum</span></h3>
  <div v-if="overview" class="refit">
    <div v-if="running" class="running">
      <p><strong>{{ REFIT_NAMES[running.kind] }}, Stufe {{ running.level }}</strong> · {{ running.workshop }}, noch {{ formatDuration(left) }}</p>
      <div class="track" role="progressbar" :aria-valuenow="Math.round(share)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt der Umrüstung"><i :style="{ width: `${share}%` }" /></div>
      <p v-if="leaving" class="actions">
        <span>Wirklich abbrechen? Du bekommst {{ formatNumber(running.refund) }} Credits zurück.</span>
        <button class="btn btn-small btn-primary" :disabled="busy" @click="cancel">Ja, abbrechen</button>
        <button class="btn btn-small" :disabled="busy" @click="leaving = false">Weitermachen</button>
      </p>
      <button v-else class="btn btn-small" :disabled="busy" @click="leaving = true">Umrüstung abbrechen</button>
    </div>
    <p v-else-if="overview.reason" class="note">{{ overview.reason }}<template v-if="overview.freeAt"> Der nächste Platz wird in {{ formatDuration(Math.max(0, (Date.parse(overview.freeAt) - game.now) / 1000)) }} frei.</template></p>
    <ul>
      <li v-for="o in overview.options" :key="o.kind">
        <span class="name"><strong>{{ o.label }}</strong>
          <span class="steps" role="img" :aria-label="`Stufe ${o.level} von ${o.max}`"><i v-for="n in o.max" :key="n" :class="{ on: n <= o.level }" /></span></span>
        <span class="value">{{ refitValue(o.kind, o.now) }}<template v-if="o.next !== undefined"> <UiIcon name="right" :size="12" class="to" /> <b>{{ refitValue(o.kind, o.next) }}</b></template></span>
        <span v-if="o.next === undefined" class="muted end">Höchste Stufe</span>
        <button v-else-if="chosen?.kind !== o.kind" class="btn btn-small end" :disabled="busy || !!running || !!overview.reason || game.funds < o.cost" :title="game.funds < o.cost ? 'Dafür reichen deine Credits nicht' : undefined" @click="chosen = o">{{ formatNumber(o.cost) }} Credits</button>
        <span v-else class="actions end">
          <span>{{ formatNumber(o.cost) }} Credits, Dauer {{ formatSpan(o.minutes * 60) }}</span>
          <button class="btn btn-small btn-primary" :disabled="busy" @click="start(o)">Umrüsten</button>
          <button class="btn btn-small" :disabled="busy" @click="chosen = undefined">Doch nicht</button>
        </span>
      </li>
    </ul>
    <p class="muted">Währenddessen steht das Fahrzeug im Status 6 auf seiner Wache. Beim Verkauf gibt es für Umrüstungen nichts zurück.</p>
  </div>
  <p v-else class="refit muted">Wird geladen …</p>
</template>

<style scoped>
h3 { padding: 14px 10px 8px; font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.refit { display: grid; gap: 8px; padding: 0 10px 8px; }
.refit p { margin: 0; }
.note { color: var(--fms-3); }
.running { display: grid; gap: 8px; justify-items: start; padding: 10px 12px; border: 1px solid var(--line); border-radius: var(--radius); }
.track { width: 100%; height: 6px; background: var(--track); border-radius: 3px; overflow: hidden; }
.track i { display: block; height: 100%; background: var(--accent); }
ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--line); border-radius: var(--radius); }
li { display: grid; grid-template-columns: minmax(150px, 1fr) minmax(180px, 1.4fr) auto; align-items: center; gap: 4px 12px; padding: 8px 12px; }
li + li { border-top: 1px solid var(--line); }
.name { display: grid; gap: 4px; }
.steps { display: flex; gap: 3px; }
.steps i { width: 18px; height: 4px; border-radius: 2px; background: var(--track); }
.steps .on { background: var(--accent); }
.to { opacity: 0.6; }
.end { justify-self: end; }
.actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
li .actions { grid-column: 1 / -1; }
@media (max-width: 600px) {
  li { grid-template-columns: 1fr auto; }
  .value { grid-column: 1; }
  .end { grid-column: 2; grid-row: 1 / span 2; }
  li .actions { grid-row: auto; }
}
</style>
