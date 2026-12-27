<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import { canPatrol, GUARDS, type GuardKey } from '@/lib/operations'
import type { PatrolRoute, PossibleMission } from '@/lib/types'
import ConfirmButton from '@/admin/components/ConfirmButton.vue'
import BaseDialog from './BaseDialog.vue'
import FmsBadge from './FmsBadge.vue'

/** Was man selbst ansetzt: Streifenfahrten, Kontrollstellen und Übungen. */
type Tab = 'patrol' | 'checkpoint' | 'exercise'
const props = defineProps<{ start?: Tab }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const busy = ref(false)
const tabs = computed(() => ([
  { key: 'patrol', label: 'Streifenfahrten', on: game.has('patrols') },
  { key: 'checkpoint', label: 'Kontrollstellen', on: game.has('checkpoints') },
  { key: 'exercise', label: 'Übungen', on: game.has('exercises') },
] as const).filter((t) => t.on))
const tab = ref<Tab>(props.start ?? tabs.value[0]?.key ?? 'patrol')

const stations = computed(() => [...game.buildings.values()].filter((b) => b.slots && b.userId === game.me?.id && game.buildingType.get(b.typeId))
  .sort((a, b) => a.name.localeCompare(b.name, 'de')))
const orgOf = (id: number) => game.buildingType.get(game.buildings.get(id)?.typeId ?? 0)?.org
const mine = (special: string) => [...game.missions.values()].filter((m) => m.special === special && m.ownerId === game.me?.id)

async function run(action: () => Promise<unknown>) {
  busy.value = true
  const ok = await game.attempt(() => action().then(() => true))
  busy.value = false
  return !!ok
}
const end = (id: number) => run(() => api.endOperation(id))
/** Der neue Einsatz kommt über die Live-Verbindung, danach wird wie gewohnt alarmiert. */
const waiting = ref<number>()
watch(() => waiting.value !== undefined && game.missions.has(waiting.value), (there) => {
  if (there) game.dialog = { kind: 'mission', id: waiting.value! }
})
async function create(action: () => Promise<{ id: number }>) {
  busy.value = true
  const made = await game.attempt(action)
  busy.value = false
  if (made) waiting.value = made.id
}

/* Streifenfahrten */
const cars = computed(() => [...game.vehicles.values()].filter((v) => canPatrol(game.typeOf(v))).sort((a, b) => a.callsign.localeCompare(b.callsign, 'de', { numeric: true })))
const patrolling = computed(() => new Map(game.patrols.running.map((r) => [r.vehicleId, r.name])))
const free = computed(() => cars.value.filter((v) => (v.status === 1 || v.status === 2) && !v.missionId && !v.offDuty && !v.stagingId && !patrolling.value.has(v.id)))
const chosen = ref<number[]>([])
const route = ref<number>()
const rounds = ref(2)
watch(() => game.patrols.routes, (list) => {
  if (!list.some((r) => r.id === route.value)) route.value = list[0]?.id
}, { immediate: true })
function draw(r?: PatrolRoute) {
  game.placing = { kind: 'patrol', id: r?.id ?? 0, name: r?.name ?? '', points: r ? r.points.map((p) => ({ ...p })) : [] }
  if (r) game.focusOn(r.points[0]!.lat, r.points[0]!.lon, 13)
  emit('close')
}
async function drive() {
  const ids = chosen.value.filter((id) => free.value.some((v) => v.id === id))
  if (route.value === undefined || !ids.length) return
  if (await run(() => api.startPatrol(route.value!, ids, rounds.value))) chosen.value = []
}

/* Kontrollstellen */
const guards = computed(() => (Object.keys(GUARDS) as GuardKey[]).filter((g) => stations.value.some((s) => orgOf(s.id) === GUARDS[g].org)
  && [...game.vehicles.values()].some((v) => game.typeOf(v)?.capabilities.roles?.includes(GUARDS[g].role))))
const guard = ref<GuardKey>(guards.value[0] ?? 'POLICE')
const guardStations = computed(() => stations.value.filter((s) => orgOf(s.id) === GUARDS[guard.value].org))
const guardStation = ref<number>()
watch(guardStations, (list) => {
  if (!list.some((s) => s.id === guardStation.value)) guardStation.value = list[0]?.id
}, { immediate: true })
const size = ref(2)
const minutes = ref(60)
const pay = computed(() => Math.round(minutes.value * size.value * game.limits.checkpointCredits))

/* Übungen */
const drillStation = ref(stations.value[0]?.id)
const text = ref('')
const drills = ref<PossibleMission[]>([])
let search = 0
let timer: ReturnType<typeof setTimeout> | undefined
async function find() {
  const id = ++search
  const org = drillStation.value === undefined ? '' : orgOf(drillStation.value) ?? ''
  const page = await game.attempt(() => api.possibleMissions('READY', org, text.value.trim(), 0))
  if (page && id === search) drills.value = page.entries
}
watch([tab, drillStation], () => tab.value === 'exercise' && drillStation.value !== undefined && void find(), { immediate: true })
watch(text, () => {
  clearTimeout(timer)
  timer = setTimeout(() => void find(), 300)
})
onBeforeUnmount(() => {
  search++
  clearTimeout(timer)
})
</script>

<template>
  <BaseDialog title="Selbst ansetzen" wide @close="emit('close')">
    <div class="tabs" role="group" aria-label="Was ansetzen?">
      <button v-for="t in tabs" :key="t.key" :aria-pressed="tab === t.key" @click="tab = t.key">{{ t.label }}</button>
    </div>

    <section v-if="tab === 'patrol'">
      <p class="muted">Streifenwagen fahren deine Strecke auf echten Straßen ab. Sie bleiben im Status 1 und sind von dort alarmierbar, wo sie gerade sind. Ab und zu fällt ihnen etwas auf.</p>
      <h3>Strecken</h3>
      <ul v-if="game.patrols.routes.length">
        <li v-for="r in game.patrols.routes" :key="r.id">
          <label><input v-model="route" type="radio" :value="r.id" /> <strong>{{ r.name }}</strong> <span class="muted">{{ r.points.length }} Punkte</span></label>
          <button class="btn btn-small" @click="draw(r)">Ändern</button>
          <ConfirmButton small title="Strecke löschen" :text="`„${r.name}“ wird gelöscht. Wer sie gerade fährt, fährt sie zu Ende.`" :disabled="busy" @confirm="run(() => api.deletePatrol(r.id))">Löschen</ConfirmButton>
        </li>
      </ul>
      <button class="btn" @click="draw()">Neue Strecke auf der Karte zeichnen</button>
      <template v-if="game.patrols.routes.length">
        <h3>Losschicken</h3>
        <p v-if="!free.length" class="muted">Gerade ist kein geeignetes Fahrzeug frei.</p>
        <ul v-else class="cars">
          <li v-for="v in free" :key="v.id"><label><input v-model="chosen" type="checkbox" :value="v.id" /> <FmsBadge :status="v.status" /> {{ v.callsign }} <span class="muted">{{ game.buildings.get(v.buildingId)?.name }}{{ v.reserve ? ' · Reserve' : '' }}</span></label></li>
        </ul>
        <div class="row">
          <label>Runden <input v-model.number="rounds" class="input small" type="number" min="1" max="10" /></label>
          <button class="btn btn-primary" :disabled="busy || !chosen.length || route === undefined || !(rounds >= 1 && rounds <= 10)" @click="drive">Auf Streife schicken</button>
        </div>
      </template>
      <template v-if="patrolling.size">
        <h3>Unterwegs</h3>
        <ul>
          <li v-for="[id, name] in patrolling" :key="id">
            <button class="link" @click="game.vehicles.has(id) && game.locate(game.vehicles.get(id)!); emit('close')">{{ game.vehicles.get(id)?.callsign }}</button> <span class="muted">{{ name }}</span>
            <button class="btn btn-small" :disabled="busy" @click="run(() => api.stopPatrol([id]))">Zurück zur Wache</button>
          </li>
        </ul>
      </template>
    </section>

    <section v-else-if="tab === 'checkpoint'">
      <p class="muted">Du richtest an einer Straße bei deiner Wache eine Kontrolle ein. Solange genug Fahrzeuge dastehen, geht sie immer wieder ins Netz: Dann entsteht dort ein kleiner Einsatz.</p>
      <form v-if="guards.length" class="form" @submit.prevent="create(() => api.createCheckpoint(guardStation!, guard, size, minutes))">
        <label>Wer kontrolliert<select v-model="guard" class="input"><option v-for="g in guards" :key="g" :value="g">{{ GUARDS[g].label }}</option></select></label>
        <label>Wache<select v-model="guardStation" class="input"><option v-for="s in guardStations" :key="s.id" :value="s.id">{{ s.name }}</option></select></label>
        <label>Fahrzeuge<input v-model.number="size" class="input" type="number" min="2" max="6" required /></label>
        <label>Dauer in Minuten<input v-model.number="minutes" class="input" type="number" min="30" :max="game.limits.checkpointMinutes" step="10" required /></label>
        <p>Vergütung: <strong>{{ formatNumber(pay) }} Credits</strong>, dazu alles, was gefunden wird.</p>
        <button class="btn btn-primary" :disabled="busy || waiting !== undefined || guardStation === undefined">Einrichten und Fahrzeuge wählen</button>
      </form>
      <p v-else>Dafür brauchst du eine Wache und Fahrzeuge der Polizei, der Bundespolizei, des Zolls oder der Güterverkehrskontrolle.</p>
      <template v-if="mine('CHECKPOINT').length">
        <h3>Deine Kontrollstellen</h3>
        <ul><li v-for="m in mine('CHECKPOINT')" :key="m.id"><button class="link" @click="game.dialog = { kind: 'mission', id: m.id }">{{ m.keyword }}</button> <span class="muted">{{ m.address }}</span>
          <ConfirmButton small title="Kontrolle beenden" text="Die Fahrzeuge rücken ein. Bezahlt wird die Zeit bis jetzt." :disabled="busy" @confirm="end(m.id)">Beenden</ConfirmButton></li></ul>
      </template>
    </section>

    <section v-else>
      <p class="muted">Bei einer Übung rücken deine Leute zu einer angenommenen Lage aus. Credits gibt es keine, dafür sammeln sie Erfahrung. {{ game.limits.exercisesPerDay }} Übungen am Tag sind möglich.</p>
      <div class="row">
        <label>Wache <select v-model="drillStation" class="input"><option v-for="s in stations" :key="s.id" :value="s.id">{{ s.name }}</option></select></label>
        <input v-model="text" class="input grow" type="search" placeholder="Lage suchen" aria-label="Lage suchen" />
      </div>
      <ul>
        <li v-for="m in drills" :key="m.key">
          <div><strong>{{ m.keyword }}</strong><span class="muted">{{ m.needs.join(' · ') }}</span></div>
          <button class="btn btn-small" :disabled="busy || waiting !== undefined || drillStation === undefined" :aria-label="`${m.keyword} üben`" @click="create(() => api.createExercise(drillStation!, m.key))">Üben</button>
        </li>
      </ul>
      <p v-if="!drills.length" class="muted">Üben kannst du, was dein Fuhrpark schafft.</p>
      <template v-if="mine('EXERCISE').length">
        <h3>Laufende Übungen</h3>
        <ul><li v-for="m in mine('EXERCISE')" :key="m.id"><button class="link" @click="game.dialog = { kind: 'mission', id: m.id }">{{ m.keyword }}</button> <span class="muted">{{ m.address }}</span>
          <ConfirmButton small title="Übung abbrechen" text="Die Fahrzeuge rücken ein, Erfahrung gibt es dann keine." :disabled="busy" @confirm="end(m.id)">Abbrechen</ConfirmButton></li></ul>
      </template>
    </section>
  </BaseDialog>
</template>

<style scoped>
.tabs { display: grid; grid-auto-flow: column; grid-auto-columns: minmax(0, 1fr); border-bottom: 1px solid var(--line); }
.tabs button { padding: 12px 6px 10px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); font: 600 17px var(--font-head); }
.tabs button:hover { background: var(--surface-2); }
.tabs [aria-pressed='true'] { border-bottom-color: var(--brand-red); color: #fff; }
section { display: grid; justify-items: start; gap: 10px; padding: 14px; }
section > * { max-width: 100%; }
h3 { margin: 8px 0 0; font-size: 17px; }
p { margin: 0; }
ul { display: grid; gap: 4px; width: 100%; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; padding: 8px 10px; background: var(--surface-2); border-radius: var(--radius); }
li > :first-child { flex: 1 1 200px; min-width: 0; text-align: left; }
li div { display: grid; }
.cars { max-height: 260px; overflow: auto; }
.row { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; width: 100%; }
.small { width: 74px; }
.grow { flex: 1 1 200px; }
.form { width: 100%; }
@media (max-width: 560px) { .tabs button { font-size: 15px; } }
</style>
