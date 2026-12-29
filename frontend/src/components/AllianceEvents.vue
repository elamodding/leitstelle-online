<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime, formatDuration, formatKm, formatNumber, formatSpan } from '@/lib/format'
import type { AllianceEventEntry, AllianceEvents } from '@/lib/types'

/** Verbandsevents: In einem Umkreis entstehen eine Zeit lang laufend Einsätze für alle. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const data = ref<AllianceEvents>()
const busy = ref(false)
const asking = ref(false)

async function load() {
  const found = await game.attempt(() => api.allianceEvents())
  if (found) data.value = found
}
/** Der regelmäßige Abruf meldet keinen Fehler, der nächste kommt gleich. */
async function refresh() {
  if (document.hidden) return
  try {
    data.value = await api.allianceEvents()
  } catch {
    // Der alte Stand bleibt stehen.
  }
}
let timer: ReturnType<typeof setInterval>
onMounted(() => {
  void load()
  timer = setInterval(refresh, 20_000)
})
onBeforeUnmount(() => clearInterval(timer))
// Beginn und Ende meldet der Verbund sofort, die Zahlen dazu kommen mit dem Abruf.
watch(() => game.alliance?.event?.id, load)

const left = computed(() => (data.value?.running ? Math.max(0, (Date.parse(data.value.running.event.endsAt) - game.now) / 1000) : 0))
const progress = computed(() => {
  const event = data.value?.running?.event
  if (!event) return 0
  const start = Date.parse(event.startedAt)
  return Math.min(100, ((game.now - start) / (Date.parse(event.endsAt) - start)) * 100)
})

const name = ref('')
const minutes = ref(Math.min(60, game.limits.eventMaxMinutes))
const radius = ref(Math.min(10, game.limits.eventMaxKm))
/** Auswahl bis zur eingestellten Höchstdauer. */
const lengths = computed(() => [...new Set([15, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720, 1440, game.limits.eventMaxMinutes].filter((m) => m <= game.limits.eventMaxMinutes))].sort((a, b) => a - b))
const cost = computed(() => minutes.value * game.limits.eventCostPerMinute)
const expected = computed(() => Math.floor((minutes.value * 60) / game.limits.eventInterval))
const wait = computed(() => (data.value?.availableAt ? Math.max(0, (Date.parse(data.value.availableAt) - game.now) / 1000) : 0))
const blocked = computed(() => {
  if (!game.has('allianceEvents')) return 'Verbandsevents sind derzeit abgeschaltet.'
  if (!game.can('EVENTS')) return 'Dein Rang darf keine Events starten.'
  if ((game.alliance?.members.length ?? 0) < game.limits.eventMinMembers) return `Dafür braucht der Verbund mindestens ${game.limits.eventMinMembers} Mitglieder.`
  if (wait.value > 0) return `Das nächste Event ist in ${formatDuration(wait.value)} möglich.`
  return (game.alliance?.treasury ?? 0) < cost.value ? 'So viel ist nicht in der Verbundskasse.' : ''
})

function place() {
  game.placing = { kind: 'event', name: name.value.trim(), radius: radius.value * 1000, minutes: minutes.value, price: cost.value }
  emit('close')
}

async function stop() {
  busy.value = true
  const result = await game.attempt(() => api.stopAllianceEvent())
  busy.value = false
  asking.value = false
  if (result) data.value = result
}

function show(entry: AllianceEventEntry) {
  game.focusOn(entry.event.lat, entry.event.lon, entry.event.radius > 20_000 ? 9 : entry.event.radius > 8000 ? 10 : 12)
  emit('close')
}
const by = (entry: AllianceEventEntry) => (entry.event.byTeam ? 'vom Team' : `von ${entry.event.starter ?? 'einem ehemaligen Mitglied'}`)
</script>

<template>
  <div class="pane">
    <section v-if="data?.running" class="card running">
      <div class="row">
        <strong class="title">{{ data.running.event.name }}</strong>
        <span class="time">noch {{ formatDuration(left) }}</span>
      </div>
      <div class="bar" role="progressbar" :aria-valuenow="Math.round(progress)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt des Events"><i :style="{ width: `${progress}%` }" /></div>
      <p class="muted">Umkreis {{ formatKm(data.running.event.radius) }}, gestartet {{ by(data.running) }}. Die Einsätze stehen allen im Verbund offen.</p>
      <dl class="numbers">
        <div><dt>Einsätze bisher</dt><dd>{{ data.running.counts.missions }}</dd></div>
        <div><dt>offen</dt><dd>{{ data.running.counts.open }}</dd></div>
        <div><dt>geschafft</dt><dd>{{ data.running.counts.done }}</dd></div>
        <div><dt>Credits verdient</dt><dd>{{ formatNumber(data.running.counts.credits) }}</dd></div>
      </dl>
      <div class="row">
        <button class="btn btn-primary btn-small" @click="show(data.running)">Auf der Karte zeigen</button>
        <template v-if="game.can('EVENTS')">
          <button v-if="!asking" class="btn btn-small" @click="asking = true">Event beenden</button>
          <template v-else>
            <span>Wirklich beenden? Die Kosten kommen nicht zurück.</span>
            <button class="btn btn-small btn-primary" :disabled="busy" @click="stop">Ja, beenden</button>
            <button class="btn btn-small" @click="asking = false">Weiterlaufen lassen</button>
          </template>
        </template>
      </div>
    </section>

    <template v-else-if="data">
      <h3>Event starten</h3>
      <p>
        Such dir eine Region aus. Dort entsteht dann alle {{ formatSpan(game.limits.eventInterval) }} ein Einsatz für den ganzen Verbund, passend zu euren Fahrzeugen<template v-if="game.limits.eventBonus">
          und mit {{ game.limits.eventBonus }} % mehr Credits</template>.
      </p>
      <form class="form" @submit.prevent="place">
        <label class="field wide">Name <input v-model="name" class="input" required maxlength="60" placeholder="Zum Beispiel: Sturmnacht an der Küste" /></label>
        <label class="field">Dauer
          <select v-model.number="minutes" class="input"><option v-for="m in lengths" :key="m" :value="m">{{ formatSpan(m * 60) }}</option></select>
        </label>
        <label class="field">Umkreis: {{ radius }} km <input v-model.number="radius" type="range" min="1" :max="game.limits.eventMaxKm" step="1" /></label>
        <p class="wide muted">
          Rund {{ formatNumber(expected) }} Einsätze, höchstens {{ game.limits.eventMaxOpen }} davon gleichzeitig offen. Kosten:
          <strong>{{ cost ? `${formatNumber(cost)} Credits` : 'keine' }}</strong><template v-if="cost"> aus der Verbundskasse ({{ formatNumber(game.alliance?.treasury ?? 0) }} sind darin)</template>.
          Einsätze, um die sich niemand kümmert, verschwinden {{ formatSpan(game.limits.eventLeftover * 60) }} nach dem Ende.
        </p>
        <p v-if="blocked" class="wide wait">{{ blocked }}</p>
        <button class="btn btn-primary wide" :disabled="!!blocked || !name.trim()">Region auf der Karte wählen</button>
      </form>
    </template>
    <p v-else class="empty">Wird geladen.</p>

    <template v-if="data?.past.length">
      <h3>Bisherige Events</h3>
      <div v-for="entry in data.past" :key="entry.event.id" class="card">
        <div class="row"><strong>{{ entry.event.name }}</strong><span class="muted push">{{ formatDateTime(entry.event.startedAt) }}</span></div>
        <p class="muted">Gestartet {{ by(entry) }}: {{ entry.counts.done }} von {{ entry.counts.missions }} Einsätzen geschafft, {{ formatNumber(entry.counts.credits) }} Credits verdient.</p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.running { border-color: var(--brand-red); }
.title { font-size: 18px; }
.time { margin-left: auto; font-variant-numeric: tabular-nums; }
.push { margin-left: auto; }
.bar { height: 6px; margin: 8px 0; background: var(--surface-3); border-radius: 3px; overflow: hidden; }
.bar i { display: block; height: 100%; background: var(--brand-red); }
.numbers { display: grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap: 8px; margin: 10px 0; }
.numbers div { display: flex; flex-direction: column-reverse; }
.numbers dt { color: var(--text-muted); font-size: 13px; }
.numbers dd { margin: 0; font-size: 20px; font-weight: 600; font-variant-numeric: tabular-nums; }
.row { flex-wrap: wrap; }
.form { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.form p { margin: 0; }
.field { display: grid; align-content: start; gap: 4px; }
.wide { grid-column: 1 / -1; }
.wait { color: var(--fms-3); }
@media (max-width: 560px) { .form { grid-template-columns: 1fr; } }
</style>
