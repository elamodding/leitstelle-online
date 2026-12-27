<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { GOAL_KINDS, GRANT_STATE } from '@/lib/alliance'
import { api } from '@/lib/api'
import { formatDateTime, formatNumber } from '@/lib/format'
import type { GoalKind, VehicleGrant } from '@/lib/types'
import { useFunds } from '@/lists'

/** Startpaket, Zuschüsse für Fahrzeuge und das Wochenziel des Verbunds. */
const game = useGame()
const funds = useFunds()
onMounted(funds.load)
const busy = ref(false)
const treasury = computed(() => game.alliance?.treasury ?? 0)
async function act(action: Parameters<typeof funds.change>[0], done?: string) {
  busy.value = true
  const ok = await funds.change(action)
  busy.value = false
  if (ok && done) game.toast(done, 'success')
  return ok
}

const goalKinds = computed(() => (Object.keys(GOAL_KINDS) as GoalKind[]).filter((k) => k !== 'TASKS' || game.has('missionBoards')))
const running = computed(() => funds.data?.goals.find((g) => g.state === 'RUNNING'))
const last = computed(() => funds.data?.goals.find((g) => g.state === 'DONE'))
const goal = ref({ kind: 'MISSIONS' as GoalKind, minimum: 25, pool: 50_000, places: 3 })
async function startGoal() {
  const g = goal.value
  if (!confirm(`${formatNumber(g.pool)} Credits aus der Verbundskasse als Prämie zurücklegen?`)) return
  await act(() => api.startGoal(g.kind, g.minimum, g.pool, g.places), 'Das Wochenziel läuft')
}
const cancelGoal = (id: number) => confirm('Wochenziel abbrechen? Die Prämie geht zurück in die Kasse, niemand bekommt etwas.') && act(() => api.cancelGoal(id))

const own = computed(() => funds.data?.grants.find((g) => g.userId === game.me?.id && (g.state === 'OPEN' || g.state === 'APPROVED')))
const list = computed(() => funds.data?.grants.filter((g) => g.id !== own.value?.id) ?? [])
const mayDecide = (g: VehicleGrant) => funds.waiting.some((w) => w.id === g.id)
const types = computed(() => [...game.vehicleTypes].filter((t) => t.active && t.cost > 0).sort((a, b) => a.name.localeCompare(b.name, 'de')))
const wish = ref('')
const type = computed(() => types.value.find((t) => t.name === wish.value))
const most = computed(() => Math.min(funds.data?.grantPerWeek ?? 0, Math.floor(((type.value ? game.vehiclePrice(type.value) : 0) * (funds.data?.grantPercent ?? 0)) / 100)))
const amount = ref<number>()
const reason = ref('')
async function ask() {
  if (!type.value || !amount.value) return
  if (await act(() => api.askGrant(type.value!.key, amount.value!, reason.value), 'Antrag gestellt')) {
    wish.value = reason.value = ''
    amount.value = undefined
  }
}

const starter = ref<number>()
async function saveStarter() {
  if (await act(() => api.setStarter(starter.value ?? 0), 'Startpaket gespeichert')) starter.value = undefined
}
</script>

<template>
  <div v-if="funds.data && game.alliance" class="pane">
    <p>In der Kasse: <strong>{{ formatNumber(treasury) }} Credits</strong></p>

    <h3>Wochenziel</h3>
    <section v-if="running" class="card">
      <header><h4>{{ running.label }}</h4><span class="muted">bis {{ formatDateTime(running.endsAt) }}</span></header>
      <p>{{ formatNumber(running.pool) }} Credits für {{ running.places === 1 ? 'den besten Platz' : `die besten ${running.places} Plätze` }}, ab {{ formatNumber(running.minimum) }} {{ GOAL_KINDS[running.kind].unit }}. Weiter oben gibt es mehr.</p>
      <ol v-if="running.standings.length" class="standings">
        <li v-for="s in running.standings" :key="s.userId" :class="{ me: s.userId === game.me?.id }"><b>{{ s.place ? `${s.place}.` : '–' }}</b><span>{{ s.name }}</span><span>{{ formatNumber(s.count) }}</span><span class="muted">{{ s.amount ? `${formatNumber(s.amount)} Credits` : s.place ? 'ohne Prämie' : `noch ${formatNumber(running.minimum - s.count)}` }}</span></li>
      </ol>
      <p v-else class="muted">Noch hat niemand etwas geschafft.</p>
      <p v-if="game.can('FINANCE')"><button class="btn btn-small" :disabled="busy" @click="cancelGoal(running.id)">Abbrechen</button></p>
    </section>
    <form v-else-if="game.can('FINANCE')" class="card" @submit.prevent="startGoal">
      <p>Leg eine Prämie zurück. Nach {{ funds.data.goalDays }} Tagen teilen sie sich die fleißigsten Mitglieder. Was niemand erreicht, geht zurück in die Kasse.</p>
      <div class="row">
        <label class="field">Ziel <select v-model="goal.kind" class="input"><option v-for="k in goalKinds" :key="k" :value="k">{{ GOAL_KINDS[k].label }}</option></select></label>
        <label class="field">Mindestens <input v-model.number="goal.minimum" class="input short" type="number" :min="funds.data.goalMinimum" max="100000" required /></label>
        <label class="field">Prämie in Credits <input v-model.number="goal.pool" class="input" type="number" min="100" :max="funds.data.goalMaxPool" required /></label>
        <label class="field">Plätze <select v-model="goal.places" class="input short"><option v-for="n in [1, 3, 5, 10]" :key="n" :value="n">{{ n }}</option></select></label>
        <button class="btn btn-primary" :disabled="busy || goal.pool > treasury">Wochenziel starten</button>
      </div>
      <p v-if="goal.pool > treasury" class="muted" role="status">In der Verbundskasse ist nicht genug Geld.</p>
    </form>
    <p v-else class="muted">Gerade läuft keins. Starten kann es, wer im Verbund die Kasse verwaltet.</p>
    <details v-if="last" class="card">
      <summary>Letztes Wochenziel: {{ last.label }}</summary>
      <ol v-if="last.standings.length" class="standings"><li v-for="s in last.standings" :key="s.userId" :class="{ me: s.userId === game.me?.id }"><b>{{ s.place }}.</b><span>{{ s.name }}</span><span>{{ formatNumber(s.count) }}</span><span class="muted">{{ formatNumber(s.amount) }} Credits</span></li></ol>
      <p v-else class="muted">Niemand hat das Ziel erreicht, die Prämie ging zurück in die Kasse.</p>
    </details>

    <h3>Zuschuss für ein Fahrzeug</h3>
    <section v-if="own" class="card">
      <h4>{{ own.vehicle }}: {{ formatNumber(own.amount) }} Credits</h4>
      <p v-if="own.state === 'OPEN'">Dein Antrag wartet auf eine Entscheidung.</p>
      <p v-else>Zugesagt. Kauf das Fahrzeug bis {{ formatDateTime(own.validUntil!) }}, dann werden die Credits vom Preis abgezogen. Danach geht das Geld zurück in die Kasse.</p>
      <p class="row"><button v-if="mayDecide(own)" class="btn btn-small btn-primary" :disabled="busy || own.amount > treasury" @click="act(() => api.decideGrant(own!.id, true), 'Zugesagt')">Selbst zusagen</button> <button class="btn btn-small" :disabled="busy" @click="act(() => api.withdrawGrant(own!.id))">{{ own.state === 'OPEN' ? 'Antrag zurückziehen' : 'Verzichten' }}</button></p>
    </section>
    <form v-else class="card" @submit.prevent="ask">
      <p>Dir fehlt Geld für ein bestimmtes Fahrzeug? Frag deinen Verbund. Bei einer Zusage liegt der Betrag {{ funds.data.grantDays }} Tage für dich bereit und wird beim Kauf abgezogen. Beantragen kannst du ihn ab {{ funds.data.grantMinDays }} Tagen im Verbund, höchstens {{ formatNumber(funds.data.grantPerWeek) }} Credits in 7 Tagen.</p>
      <div class="row">
        <label class="field grow">Fahrzeug <input v-model="wish" class="input" list="grant-types" placeholder="Name eingeben" required /></label>
        <datalist id="grant-types"><option v-for="t in types" :key="t.id" :value="t.name" /></datalist>
        <label class="field">Credits <input v-model.number="amount" class="input" type="number" min="1" :max="most || undefined" required /></label>
      </div>
      <label class="field">Begründung <input v-model="reason" class="input" maxlength="300" placeholder="Wofür brauchst du es?" /></label>
      <p class="muted">{{ type ? `Es kostet ${formatNumber(game.vehiclePrice(type))} Credits, möglich sind bis zu ${formatNumber(most)}.` : wish ? 'Wähle ein Fahrzeug aus der Liste.' : '' }}</p>
      <p><button class="btn btn-primary" :disabled="busy || !type || !amount || amount > most">Antrag stellen</button></p>
    </form>
    <ul v-if="list.length" class="grants">
      <li v-for="g in list" :key="g.id">
        <span><b>{{ g.name }}</b>: {{ g.vehicle }}, {{ formatNumber(g.amount) }} Credits<small v-if="g.reason">„{{ g.reason }}“</small></span>
        <span v-if="mayDecide(g)" class="row">
          <button class="btn btn-small btn-primary" :disabled="busy || g.amount > treasury" @click="act(() => api.decideGrant(g.id, true), 'Zugesagt')">Zusagen</button>
          <button class="btn btn-small" :disabled="busy" @click="act(() => api.decideGrant(g.id, false))">Ablehnen</button>
        </span>
        <span v-else class="muted">{{ GRANT_STATE[g.state] }}{{ g.decidedBy && g.state !== 'WITHDRAWN' ? ` von ${g.decidedBy}` : '' }}</span>
      </li>
    </ul>

    <h3>Startpaket für neue Mitglieder</h3>
    <p>{{ funds.data.starter ? `Neue Mitglieder bekommen beim ersten Beitritt ${formatNumber(funds.data.starter)} Credits aus der Kasse geschenkt.` : 'Zurzeit bekommen neue Mitglieder nichts.' }} <span class="muted">Höchstens {{ funds.data.startersPerDay }} in 24 Stunden und nur, solange genug in der Kasse ist.</span></p>
    <form v-if="game.can('FINANCE')" class="row" @submit.prevent="saveStarter">
      <label class="field">Credits, 0 = keins <input v-model.number="starter" class="input" type="number" min="0" :max="funds.data.starterMax" :placeholder="String(funds.data.starter)" required /></label>
      <button class="btn" :disabled="busy || starter === undefined">Speichern</button>
    </form>
  </div>
</template>

<style scoped>
h4 { margin: 0; font: 600 20px/1.1 var(--font-head); }
.card header { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: 8px; }
.row { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; }
.grow { flex: 1 1 240px; }
.short { width: 100px; }
.standings, .grants { display: grid; gap: 3px; margin: 0; padding: 0; list-style: none; }
.standings li { display: grid; grid-template-columns: 36px minmax(0, 1fr) auto minmax(110px, auto); gap: 10px; padding: 6px 10px; background: var(--surface-3); font-variant-numeric: tabular-nums; }
.standings li > :nth-child(n + 3) { text-align: right; }
.standings .me { box-shadow: inset 3px 0 0 var(--own, var(--brand-red)); }
.grants li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; padding: 8px 12px; background: var(--surface-2); }
.grants small { display: block; color: var(--text-muted); overflow-wrap: anywhere; }
</style>
