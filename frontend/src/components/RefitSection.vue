<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock, formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { improved, refitOffer, refitText, refitValue, type Targets } from '@/lib/refit'
import { topSpeed } from '@/lib/speed'
import type { RefitOption, RefitOverview, Vehicle } from '@/lib/types'
import UiIcon from './UiIcon.vue'

/** Umrüsten im Feuerwehrtechnischen Zentrum: Jede Art lässt sich frei einstellen. Höchstwerte und Preise nennt der Server. */
const props = defineProps<{ vehicle: Vehicle }>()
const game = useGame()
const overview = ref<RefitOverview>()
const targets = ref<Targets>({})
const busy = ref(false)
const asking = ref(false)
const leaving = ref(false)

async function load() {
  overview.value = (await game.attempt(() => api.refits(props.vehicle.id))) ?? overview.value
}
watch(() => [props.vehicle.id, props.vehicle.refitUntil, props.vehicle.status, props.vehicle.schoolTrip, props.vehicle.arriveAt, JSON.stringify(props.vehicle.refits)], load, { immediate: true })
watch(() => [props.vehicle.id, JSON.stringify(props.vehicle.refits)], () => {
  targets.value = {}
  asking.value = false
})

const running = computed(() => overview.value?.running)
const left = computed(() => (running.value ? Math.max(0, (Date.parse(running.value.endsAt) - game.now) / 1000) : 0))
const share = computed(() => {
  const r = running.value
  return r ? Math.min(100, Math.max(0, ((game.now - Date.parse(r.startedAt)) / Math.max(1, Date.parse(r.endsAt) - Date.parse(r.startedAt))) * 100)) : 0
})
const percent = (o: RefitOption) => targets.value[o.kind] ?? o.now
const limit = (o: RefitOption) => Math.max(o.max, o.now)
const offer = computed(() => (overview.value ? refitOffer(overview.value, targets.value) : { cost: 0, minutes: 0 }))
const blocked = computed(() => !!running.value || !!overview.value?.reason)
const poor = computed(() => game.funds < offer.value.cost)
const type = computed(() => game.vehicleType.get(props.vehicle.typeId))
/** Beim Tempo sagt das Höchsttempo mehr als ein Prozentwert. */
const value = (o: RefitOption, more: number) => o.kind === 'SPEED' && type.value
  ? `${formatNumber(improved(topSpeed(type.value, game.limits), more))} km/h` : refitValue(o.kind, improved(o.base, more))

function choose(o: RefitOption, event: Event) {
  const input = event.target as HTMLInputElement
  const next = Math.min(limit(o), Math.max(o.now, Math.round(Number(input.value) || 0)))
  input.value = String(next)
  targets.value = { ...targets.value, [o.kind]: next }
  asking.value = false
}

async function run(action: () => Promise<RefitOverview>) {
  busy.value = true
  overview.value = (await game.attempt(action)) ?? overview.value
  busy.value = false
  asking.value = false
  leaving.value = false
}
const chosen = () => Object.fromEntries((overview.value?.options ?? []).filter((o) => percent(o) > o.now).map((o) => [o.kind, percent(o)])) as Targets
const start = () => run(() => api.refit(props.vehicle.id, chosen(), offer.value.cost))
const cancel = () => run(() => api.cancelRefit(props.vehicle.id))
</script>

<template>
  <h3>Umrüsten <span class="muted">Feuerwehrtechnisches Zentrum</span></h3>
  <div v-if="overview" class="refit">
    <div v-if="running" class="running">
      <p><strong>{{ refitText(running.targets) }}</strong></p>
      <p v-if="running.driving">Unterwegs nach {{ running.workshop }}, Ankunft um {{ formatClock(running.startedAt) }}, fertig etwa um {{ formatClock(running.endsAt) }}</p>
      <p v-else>In der Werkstatt von {{ running.workshop }}, noch {{ formatDuration(left) }}</p>
      <div class="track" role="progressbar" :aria-valuenow="Math.round(share)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt der Umrüstung"><i :style="{ width: `${share}%` }" /></div>
      <p v-if="leaving" class="actions">
        <span>Wirklich abbrechen? Du bekommst {{ formatNumber(running.refund) }} Credits zurück, das Fahrzeug fährt heim.</span>
        <button class="btn btn-small btn-primary" :disabled="busy" @click="cancel">Ja, abbrechen</button>
        <button class="btn btn-small" :disabled="busy" @click="leaving = false">Weitermachen</button>
      </p>
      <button v-else class="btn btn-small" :disabled="busy" @click="leaving = true">Umrüstung abbrechen</button>
    </div>
    <p v-else-if="overview.reason" class="note">{{ overview.reason }}<template v-if="overview.freeAt"> Der nächste Platz wird in {{ formatDuration(Math.max(0, (Date.parse(overview.freeAt) - game.now) / 1000)) }} frei.</template></p>
    <ul v-if="!running">
      <li v-for="o in overview.options" :key="o.kind">
        <span class="name"><strong>{{ o.label }}</strong> <span class="muted">{{ limit(o) > o.now ? `bis +${limit(o)} %` : 'Mehr geht nicht' }}</span></span>
        <input class="slider" type="range" :min="0" :max="limit(o)" :value="percent(o)" :disabled="busy || blocked || limit(o) <= o.now" :style="{ '--done': `${(o.now / Math.max(1, limit(o))) * 100}%`, '--to': `${(percent(o) / Math.max(1, limit(o))) * 100}%` }"
          :aria-label="`${o.label}: Prozent mehr`" :aria-valuetext="`${percent(o)} Prozent mehr, ${value(o, percent(o))}`" @input="choose(o, $event)" />
        <label class="percent">+<input class="input" type="number" inputmode="numeric" :min="o.now" :max="limit(o)" :value="percent(o)" :disabled="busy || blocked || limit(o) <= o.now" :aria-label="`${o.label}: Prozent mehr als Zahl`" @change="choose(o, $event)" /> %</label>
        <span class="value">{{ value(o, o.now) }}<template v-if="percent(o) > o.now">&nbsp;<UiIcon name="right" :size="12" class="to" /> <b>{{ value(o, percent(o)) }}</b></template></span>
        <span class="cost">{{ percent(o) > o.now ? `${formatNumber(refitOffer({ ...overview, options: [o] }, targets).cost)} Credits` : '' }}</span>
      </li>
    </ul>
    <p v-if="!running && offer.minutes" class="total">
      <span><strong>{{ formatNumber(offer.cost) }} Credits</strong> · {{ formatSpan(offer.minutes * 60) }} in der Werkstatt, dazu Hin- und Rückfahrt</span>
      <template v-if="asking">
        <button class="btn btn-small btn-primary" :disabled="busy" @click="start">Ja, losschicken</button>
        <button class="btn btn-small" :disabled="busy" @click="asking = false">Doch nicht</button>
      </template>
      <button v-else class="btn btn-small btn-primary" :disabled="busy || blocked || poor" :title="poor ? 'Dafür reichen deine Credits nicht' : undefined" @click="asking = true">In die Werkstatt schicken</button>
    </p>
    <p v-if="!running" class="muted">Jedes weitere Prozent kostet mehr als das davor. Das Fahrzeug fährt mit seiner Besatzung ins Zentrum, bleibt dort bis zum Ende der Arbeit und fährt wieder heim. So lange steht es im Status 6. Fahrzeuge ohne Besatzung und die der Ehrenamtlichen holt die Werkstatt ab. Beim Verkauf gibt es für Umrüstungen nichts zurück.</p>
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
li { display: grid; grid-template-columns: minmax(150px, 1fr) minmax(140px, 1.6fr) auto; align-items: center; gap: 4px 14px; padding: 10px 12px; }
li + li { border-top: 1px solid var(--line); }
.name { display: flex; flex-wrap: wrap; gap: 0 8px; align-items: baseline; }
.percent { display: flex; align-items: center; gap: 4px; justify-self: end; }
.percent .input { width: 58px; padding: 2px 6px; text-align: right; }
.slider { width: 100%; height: 24px; margin: 0; background: none; appearance: none; cursor: pointer; }
.slider::-webkit-slider-runnable-track { height: 6px; border-radius: 3px; background: linear-gradient(90deg, var(--text-muted) var(--done), var(--accent) var(--done) var(--to), var(--track) var(--to)); }
.slider::-moz-range-track { height: 6px; border-radius: 3px; background: linear-gradient(90deg, var(--text-muted) var(--done), var(--accent) var(--done) var(--to), var(--track) var(--to)); }
.slider::-webkit-slider-thumb { appearance: none; width: 18px; height: 18px; margin-top: -6px; border: 2px solid var(--accent); border-radius: 50%; background: #fff; }
.slider::-moz-range-thumb { width: 14px; height: 14px; border: 2px solid var(--accent); border-radius: 50%; background: #fff; }
.slider:disabled { opacity: 0.5; cursor: default; }
.value { grid-column: 1 / 3; }
.cost { justify-self: end; white-space: nowrap; }
.to { opacity: 0.6; }
.total, .actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.total span { flex: 1 1 240px; }
@media (max-width: 600px) {
  li { grid-template-columns: 1fr auto; }
  .slider { grid-column: 1 / -1; grid-row: 2; }
  .value { grid-column: 1; }
}
</style>
