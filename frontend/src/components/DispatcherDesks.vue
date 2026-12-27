<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { handledToday, inTraining, levelOf, onCourse, onShift, quotaOf, shareOf, SHIFTS, toNextLevel, trainingShare } from '@/lib/dispatchers'
import { formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { ORG_KEYS, ORG_NAMES } from '@/lib/orgs'
import { factorOf } from '@/lib/rewards'
import type { Building, Dispatcher, Org, Shift } from '@/lib/types'

/** Arbeitsplätze einer Leitstelle: einstellen, Schichten, Schichtleitung und Fachlehrgänge. */
const props = defineProps<{ building: Building; editable: boolean }>()
const game = useGame()
const busy = ref(false)
const leaving = ref<number>()
const learning = ref<number>()
const subject = ref<Org>('fire')

const control = computed(() => props.building.control!)
const people = computed(() => control.value.dispatchers)
const desks = computed(() => game.limits.dispatchers + control.value.gear.desks)
const free = computed(() => Math.max(0, desks.value - people.value.length))
const quota = (d: Dispatcher) => quotaOf(d, control.value, game.limits)
const today = (d: Dispatcher) => Math.min(handledToday(d, game.now), quota(d))
const left = computed(() => people.value.filter((d) => !inTraining(d, game.now) && !onCourse(d, game.now)).reduce((sum, d) => sum + quota(d) - today(d), 0))
const span = (minutes: number) => formatSpan(minutes * 60 * (1 - control.value.gear.training / 100) / factorOf(game.world.rewards, 'TRAINING', game.now))
const percent = (share: number) => `${Math.round(share * 100)} %`
const until = (iso: string) => formatDuration(Math.max(0, (new Date(iso).getTime() - game.now) / 1000))

function state(d: Dispatcher): string {
  if (inTraining(d, game.now)) return `In Ausbildung, noch ${until(d.trainedAt)}`
  if (onCourse(d, game.now)) return `Fachlehrgang ${ORG_NAMES[d.focus!]}, noch ${until(d.focusUntil!)}`
  return `Heute ${today(d)} von ${quota(d)} Einsätzen${onShift(d, game.now) ? '' : `, arbeitet ${SHIFTS[d.shift].hours}`}`
}

async function run(action: () => Promise<Building>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
  return !!result
}
async function dismiss(id: number) {
  if (leaving.value !== id) {
    leaving.value = id
    return
  }
  leaving.value = undefined
  await run(() => api.dismissDispatcher(props.building.id, id))
}
async function setShift(d: Dispatcher, event: Event) {
  const select = event.target as HTMLSelectElement
  if (!(await run(() => api.rosterDispatcher(props.building.id, d.id, select.value as Shift, d.lead)))) select.value = d.shift
}
const setLead = (d: Dispatcher) => run(() => api.rosterDispatcher(props.building.id, d.id, d.shift, !d.lead))
function openCourse(d: Dispatcher) {
  learning.value = learning.value === d.id ? undefined : d.id
  subject.value = ORG_KEYS.find((o) => o !== d.focus)!
}
async function learn(d: Dispatcher) {
  if (await run(() => api.specializeDispatcher(props.building.id, d.id, subject.value))) learning.value = undefined
}
</script>

<template>
  <div class="people">
    <h3>Arbeitsplätze <span class="muted">{{ people.length }} von {{ desks }} besetzt, heute noch {{ left }} Einsätze möglich</span></h3>
    <ul class="desks">
      <li v-for="d in people" :key="d.id" :class="{ lead: d.lead }">
        <div class="who">
          <strong>{{ d.name }}</strong>
          <span class="tags">
            <span v-if="!inTraining(d, game.now)" :title="toNextLevel(d, game.limits) === undefined ? 'Höchste Stufe' : `Noch ${toNextLevel(d, game.limits)} Einsätze bis zur nächsten Stufe`">Stufe {{ levelOf(d, game.limits) }}</span>
            <span v-if="d.lead" class="red">Schichtleitung</span>
            <span v-if="d.focus && !onCourse(d, game.now)">Fachgebiet {{ ORG_NAMES[d.focus] }}</span>
          </span>
          <span>{{ state(d) }}</span>
          <div v-if="inTraining(d, game.now)" class="bar" role="progressbar" :aria-label="`Ausbildung von ${d.name}`" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="Math.round(trainingShare(d, game.now) * 100)"><div :style="{ width: `${trainingShare(d, game.now) * 100}%` }" /></div>
          <template v-else>
            <div class="bar" aria-hidden="true"><div :style="{ width: `${(100 * today(d)) / Math.max(1, quota(d))}%` }" /></div>
            <span>{{ percent(shareOf(d, control.gear, game.limits)) }} der Credits<template v-if="d.focus">, bei {{ ORG_NAMES[d.focus] }} {{ percent(shareOf(d, control.gear, game.limits, d.focus)) }}</template> · {{ formatNumber(d.experience) }} Einsätze insgesamt</span>
          </template>
        </div>
        <div v-if="editable" class="tools">
          <select class="input" :value="d.shift" :disabled="busy" :aria-label="`Schicht von ${d.name}`" @change="setShift(d, $event)">
            <option v-for="(s, key) in SHIFTS" :key="key" :value="key">{{ s.label }}{{ key === 'ALWAYS' ? '' : `, ${s.hours}` }}</option>
          </select>
          <button v-if="d.lead || levelOf(d, game.limits) >= 3" class="btn btn-small" :disabled="busy" :aria-pressed="d.lead" @click="setLead(d)">{{ d.lead ? 'Leitung abgeben' : 'Schicht leiten' }}</button>
          <button v-if="control.gear.courses && levelOf(d, game.limits) >= 2 && !inTraining(d, game.now) && !onCourse(d, game.now)" class="btn btn-small" :disabled="busy" :aria-expanded="learning === d.id" @click="openCourse(d)">Fachlehrgang</button>
          <button class="btn btn-small" :disabled="busy" :aria-label="`${d.name} entlassen`" @click="dismiss(d.id)" @blur="leaving = undefined">{{ leaving === d.id ? 'Wirklich?' : 'Entlassen' }}</button>
        </div>
        <form v-if="learning === d.id" class="course" @submit.prevent="learn(d)">
          <select v-model="subject" class="input" aria-label="Fachgebiet"><option v-for="o in ORG_KEYS.filter((k) => k !== d.focus)" :key="o" :value="o">{{ ORG_NAMES[o] }}</option></select>
          <button class="btn btn-primary btn-small" :disabled="busy || game.funds < game.limits.dispatchFocusCost">Für {{ formatNumber(game.limits.dispatchFocusCost) }} Credits beginnen</button>
          <small>Dauer {{ span(game.limits.dispatchFocusMinutes) }}, so lange arbeitet {{ d.name }} nicht. Danach gibt es bei diesen Einsätzen {{ percent(game.limits.dispatchFocusCredits) }} mehr.<template v-if="d.focus"> Das neue Fachgebiet ersetzt {{ ORG_NAMES[d.focus] }}.</template></small>
        </form>
      </li>
      <li v-if="free" class="empty-desk">
        <div class="who">
          <strong>{{ free === 1 ? 'Ein freier Arbeitsplatz' : `${free} freie Arbeitsplätze` }}</strong>
          <span>Ausbildung im Gebäude: {{ span(game.limits.dispatchTrainingMinutes) }} · Gehalt ab der Einstellung: {{ game.limits.salaryPerHour }} Credits je Person und Stunde, in der du spielst oder Disponenten für dich arbeiten.</span>
        </div>
        <button v-if="editable" class="btn btn-primary" :disabled="busy || game.funds < game.limits.dispatcherCost" @click="run(() => api.hireDispatcher(building.id))">Einstellen für {{ formatNumber(game.limits.dispatcherCost) }} Credits</button>
      </li>
    </ul>
    <details>
      <summary>So werden Disponenten besser</summary>
      <ul class="help">
        <li><strong>Erfahrung:</strong> Mit {{ game.limits.dispatchLevel2 }}, {{ game.limits.dispatchLevel3 }}, {{ game.limits.dispatchLevel4 }} und {{ game.limits.dispatchLevel5 }} übernommenen Einsätzen steigen sie eine Stufe auf. Jede bringt {{ game.limits.dispatchLevelMissions }} mehr am Tag und {{ percent(game.limits.dispatchLevelCredits) }} mehr von den Credits.</li>
        <li><strong>Schichtleitung:</strong> Ab Stufe 3 kann einer die Schicht leiten. Dann schaffen alle hier {{ game.limits.dispatchLeadMissions }} mehr am Tag.</li>
        <li><strong>Fachlehrgang:</strong> Ab Stufe 2 und mit der Erweiterung „Schulungsraum“. Einsätze aus dem Fachgebiet übernimmt diese Person zuerst.</li>
        <li><strong>Schichten:</strong> Verteile deine Leute auf Früh, Spät und Nacht, damit nicht alle Einsätze des Tages schon am Vormittag verbraucht sind.</li>
        <li><strong>Erweiterungen:</strong> Unter „Ausbau“ gibt es weitere Arbeitsplätze, einen schnelleren Einsatzleitrechner, das Lagezentrum und mehr.</li>
      </ul>
    </details>
  </div>
</template>

<style scoped>
.people { display: grid; gap: 12px; }
h3 { font-size: 15px; }
h3 .muted { margin-left: 6px; font: 400 13px var(--font-body); }
.desks { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 380px), 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
.desks li { display: flex; flex-wrap: wrap; align-items: flex-start; align-content: flex-start; gap: 10px 12px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--line); }
.desks .lead { border-left-color: var(--accent); }
.who { display: grid; flex: 1 1 200px; gap: 4px; min-width: 0; }
.who > span { color: var(--text-muted); font-size: 13px; }
.tags { display: flex; flex-wrap: wrap; gap: 4px; }
.tags span { padding: 1px 7px; border-radius: var(--radius); background: var(--surface-3); color: #fff; font-size: 12px; }
.tags .red { background: var(--accent); }
.tools { display: flex; flex-wrap: wrap; gap: 6px; }
.tools .input { flex: 1 1 100%; }
.course { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; flex: 1 1 100%; padding-top: 8px; border-top: 1px solid var(--line); }
.course .input { flex: 1 1 160px; }
.course small { flex-basis: 100%; color: var(--text-muted); }
.desks .empty-desk { grid-column: 1 / -1; align-items: center; background: none; border: 1px dashed var(--border); }
.bar { height: 5px; background: var(--surface-1); }
.bar div { height: 100%; background: var(--accent); }
summary { cursor: pointer; }
.help { display: grid; gap: 6px; max-width: 80ch; margin: 8px 0 0; padding-left: 18px; }
</style>
