<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { handledToday, inTraining, trainingShare } from '@/lib/dispatchers'
import { formatDuration, formatMoment, formatNumber, formatSpan } from '@/lib/format'
import { factorOf } from '@/lib/rewards'
import type { Building, ControlKind, DispatchEntry } from '@/lib/types'
import CenterStations from './CenterStations.vue'

/** Disponenten einer Leitstelle: einstellen, Ausbildung, Pensum und was sie zuletzt erledigt haben. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const busy = ref(false)
const leaving = ref<number>()
const entries = ref<DispatchEntry[]>()

const people = computed(() => props.building.control!.dispatchers)
const free = computed(() => Math.max(0, game.limits.dispatchers - people.value.length))
const trained = computed(() => people.value.filter((d) => !inTraining(d, game.now)).length)
const share = computed(() => `${Math.round(game.limits.dispatchCredits * 100)} %`)
const training = computed(() => formatSpan(game.limits.dispatchTrainingMinutes * 60 / factorOf(game.world.rewards, 'TRAINING', game.now)))
const own = computed(() => props.building.userId === game.me?.id && !viewedPlayer)

async function load() {
  // Die Liste gehört immer zum eigenen Konto.
  if (!own.value) return
  entries.value = (await game.attempt(() => api.dispatched())) ?? []
}
onMounted(load)
// Übernimmt gerade jemand einen Einsatz, steht er gleich in der Liste.
watch(() => people.value.reduce((sum, d) => sum + d.handled, 0), load)

async function run(action: () => Promise<Building>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
const setKind = (kind: ControlKind) => run(() => api.setControlKind(props.building.id, kind))
async function dismiss(id: number) {
  if (leaving.value !== id) {
    leaving.value = id
    return
  }
  leaving.value = undefined
  await run(() => api.dismissDispatcher(props.building.id, id))
}
const STATES: Record<string, string> = { OPEN: 'läuft', DONE: 'erledigt', EXPIRED: 'verfallen' }
</script>

<template>
  <section class="center">
    <div class="intro">
      <p><strong>Deine Disponenten arbeiten, wenn du nicht im Spiel bist.</strong> Jeder übernimmt bis zu {{ game.limits.dispatchPerDay }} Einsätze am Tag und alarmiert nur, wenn die freien Fahrzeuge der zugeordneten Wachen alles abdecken. Dafür bekommst du {{ share }} der Credits.</p>
      <fieldset :disabled="busy || !own">
        <legend>Bezeichnung</legend>
        <button v-for="kind in (['ILS', 'IRLS'] as const)" :key="kind" class="btn btn-small" :class="{ on: building.control!.kind === kind }" :aria-pressed="building.control!.kind === kind" :title="kind === 'ILS' ? 'Integrierte Leitstelle' : 'Integrierte Regionalleitstelle'" @click="setKind(kind)">{{ kind }}</button>
      </fieldset>
    </div>
    <p v-if="!game.has('dispatchCenter')" class="off" role="status">Die automatische Disposition ist gerade abgeschaltet.</p>

    <h3>Arbeitsplätze <span class="muted">{{ people.length }} von {{ game.limits.dispatchers }} besetzt, heute noch {{ trained * game.limits.dispatchPerDay - people.filter((d) => !inTraining(d, game.now)).reduce((sum, d) => sum + Math.min(handledToday(d, game.now), game.limits.dispatchPerDay), 0) }} Einsätze möglich</span></h3>
    <ul class="desks">
      <li v-for="d in people" :key="d.id">
        <svg viewBox="0 0 24 24" width="30" height="30" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="9" r="4" /><path d="M4.5 21c.6-4 3.6-6 7.5-6s6.9 2 7.5 6M6.5 10V8.5a5.5 5.5 0 0 1 11 0V10M17.5 10.5c0 2-1.5 3-3.5 3" /></svg>
        <div class="who">
          <strong>{{ d.name }}</strong>
          <template v-if="inTraining(d, game.now)">
            <span>In Ausbildung, noch {{ formatDuration((new Date(d.trainedAt).getTime() - game.now) / 1000) }}</span>
            <div class="bar" role="progressbar" :aria-label="`Ausbildung von ${d.name}`" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="Math.round(trainingShare(d, game.now) * 100)"><div :style="{ width: `${trainingShare(d, game.now) * 100}%` }" /></div>
          </template>
          <template v-else>
            <span>Heute {{ Math.min(handledToday(d, game.now), game.limits.dispatchPerDay) }} von {{ game.limits.dispatchPerDay }} Einsätzen</span>
            <span class="pips" aria-hidden="true"><i v-for="n in game.limits.dispatchPerDay" :key="n" :class="{ done: n <= handledToday(d, game.now) }" /></span>
          </template>
        </div>
        <button v-if="own" class="btn btn-small" :disabled="busy" :aria-label="`${d.name} entlassen`" @click="dismiss(d.id)" @blur="leaving = undefined">{{ leaving === d.id ? 'Wirklich?' : 'Entlassen' }}</button>
      </li>
      <li v-if="free" class="empty-desk">
        <div class="who">
          <strong>{{ free === 1 ? 'Ein freier Arbeitsplatz' : `${free} freie Arbeitsplätze` }}</strong>
          <span>Ausbildung im Gebäude: {{ training }} · Gehalt ab der Einstellung: {{ game.limits.salaryPerHour }} Credits je Person und Stunde, in der du spielst oder Disponenten für dich arbeiten.</span>
        </div>
        <button v-if="own" class="btn btn-primary" :disabled="busy || game.funds < game.limits.dispatcherCost" @click="run(() => api.hireDispatcher(building.id))">Einstellen für {{ formatNumber(game.limits.dispatcherCost) }} Credits</button>
      </li>
    </ul>

    <CenterStations :building="building" :editable="own" />

    <h3 v-if="own">Zuletzt automatisch disponiert</h3>
    <table v-if="entries?.length" class="table cards">
      <thead><tr><th>Einsatz</th><th>Disponent</th><th>Alarmiert</th><th>Stand</th><th class="num">Credits</th></tr></thead>
      <tbody>
        <tr v-for="e in entries" :key="e.missionId">
          <td>{{ e.keyword }}<small class="muted">{{ e.address }}</small></td>
          <td data-label="Disponent">{{ e.dispatcher }}</td>
          <td data-label="Alarmiert">{{ formatMoment(e.at, game.now) }}</td>
          <td data-label="Stand">{{ STATES[e.state] ?? 'beendet' }}</td>
          <td class="num" data-label="Credits">{{ formatNumber(e.credits) }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else-if="entries" class="muted">Noch keine Einsätze. Sobald jemand ausgebildet ist und du das Spiel verlässt, geht es los.</p>
  </section>
</template>

<style scoped>
.center { display: grid; gap: 12px; padding: 14px; }
.intro { display: flex; flex-wrap: wrap; align-items: flex-start; justify-content: space-between; gap: 12px 24px; }
.intro p { flex: 1 1 320px; max-width: 68ch; }
fieldset { display: flex; align-items: center; gap: 4px; margin: 0; padding: 0; border: 0; }
legend { float: left; margin-right: 8px; padding: 0; color: var(--text-muted); }
.on { border-color: var(--accent); background: var(--accent); color: #fff; }
.off { padding: 8px 10px; border-left: 3px solid var(--accent); background: var(--surface-2); }
h3 { margin-top: 6px; font-size: 15px; }
h3 .muted { margin-left: 6px; font: 400 13px var(--font-body); }
.desks { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 330px), 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
.desks li { display: flex; align-items: center; gap: 12px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--line); }
.desks svg { flex: none; color: var(--text-muted); }
.who { display: grid; flex: 1; gap: 3px; min-width: 0; }
.who span { color: var(--text-muted); font-size: 13px; }
.desks .empty-desk { grid-column: 1 / -1; flex-wrap: wrap; background: none; border: 1px dashed var(--border); }
.empty-desk .who { flex-basis: 240px; }
.bar { height: 5px; background: var(--surface-1); }
.bar div { height: 100%; background: var(--accent); }
.pips { display: flex; flex-wrap: wrap; gap: 4px; }
.pips i { width: 16px; height: 5px; background: var(--surface-1); }
.pips .done { background: var(--accent); }
td small { display: block; }
</style>
