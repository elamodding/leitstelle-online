<script setup lang="ts">
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { neededTrainings, offersFor, planCourses, tripsOf, withBasics, type CoursePlan, type Offer } from '@/lib/courseplan'
import { courseSeconds } from '@/lib/courses'
import { formatClock, formatDuration, formatNumber } from '@/lib/format'
import { factorOf } from '@/lib/rewards'
import type { StationNeed } from '@/lib/staffing'
import type { Member, School } from '@/lib/types'

/** Startet alle fehlenden Lehrgänge der gewählten Wachen auf einmal. Teilnehmer, Fahrzeuge und Schule sucht das Spiel aus. */
const props = defineProps<{ stations: StationNeed[]; members: Member[]; training?: string; reload: () => Promise<boolean> }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const schools = shallowRef<School[]>([])
const loaded = ref(!game.alliance)
const busy = ref(false)
/** Läuft gerade: Bis zum Ende bleibt der Plan stehen, sonst würde er sich unter der Hand ändern. */
const frozen = shallowRef<CoursePlan[]>()
const choice = reactive({ school: {} as Record<string, string>, off: new Set<string>() })

let request = 0
watch(() => game.schoolsVersion, async () => {
  if (!game.alliance) return
  const current = ++request
  const result = await game.attempt(() => api.allianceSchools())
  if (current !== request) return
  if (result) schools.value = result
  loaded.value = true
}, { immediate: true })

const sources = computed(() => ({
  own: [...game.buildings.values()].filter((b) => b.classrooms > 0 && (b.allianceId || b.userId === game.me?.id)),
  members: schools.value, global: game.me?.practice ? [] : game.world.globalSchools,
}))
/** Nur Termine, die noch kommen. Einmal je Minute reicht dafür. */
const minute = computed(() => Math.floor(game.now / 60_000) * 60_000 + 60_000)
const stations = computed(() => withBasics(props.stations, props.members, game.trainings, props.training))
const trainings = computed(() => neededTrainings(stations.value, game.trainings))
/** Worauf dieser Lehrgang vorbereitet. */
const before = (key: string) => [...new Set(stations.value.flatMap((s) => s.gaps.find((g) => g.key === key)?.before ?? []))].join(', ')
const planned = computed(() => planCourses(stations.value, trainings.value, {
  members: props.members, vehicles: game.vehicles.values(), vehicleType: (id) => game.vehicleType.get(id), trainings: game.trainings,
  offers: (t) => offersFor(t, sources.value, (id) => game.buildingType.get(id), minute.value),
}, choice))
const plans = computed(() => frozen.value ?? planned.value)
const courses = computed(() => plans.value.flatMap((p) => p.courses.map((course) => ({ plan: p, course }))))
const cost = computed(() => plans.value.reduce((n, p) => n + p.cost, 0))
const people = computed(() => plans.value.reduce((n, p) => n + p.people, 0))
const ORIGIN = { own: '', member: 'Schule eines Mitglieds', global: 'Schule für alle' } as const
const offerText = (o: Offer) => `${o.name}${ORIGIN[o.kind] ? ` (${ORIGIN[o.kind]})` : ''}: ${formatNumber(o.price)} Credits je Person`
const persons = (n: number) => `${n} ${n === 1 ? 'Person' : 'Leute'}`
const seconds = (p: CoursePlan) => courseSeconds(p.training, game.limits.courseFactor, factorOf(game.world.rewards, 'TRAINING', game.now))
const stationsOf = (p: CoursePlan) => p.courses.flatMap((c, i) => c.groups.map((g) => ({ ...g, course: i })))
/** Abgewählte Wachen, damit man sie wieder anhaken kann. */
const skipped = (p: CoursePlan) => props.stations.filter((s) => choice.off.has(`${p.training.key}|${s.id}`))
function toggle(key: string) {
  if (!choice.off.delete(key)) choice.off.add(key)
}

async function start() {
  const jobs = courses.value.flatMap(({ plan, course }) => tripsOf(course).map((groups) => ({ plan, course, groups })))
  frozen.value = plans.value
  busy.value = true
  let done = 0
  let sent = 0
  for (const { plan, course, groups } of jobs) {
    const ids = groups.flatMap((g) => g.people.map((m) => m.id))
    const vehicleIds = groups.flatMap((g) => g.carriers.map((v) => v.id))
    // Ein Lehrgang, der nicht klappt, hält die anderen nicht auf. Den Grund zeigt die Meldung.
    const ok = await game.attempt(async () => {
      const building = await (course.room.courseId ? api.joinCourse(course.room.courseId, ids, vehicleIds)
        : api.startCourse(course.offer.schoolId, { training: plan.training.key, ids, vehicleIds, waitMinutes: 0, shared: false, fee: course.offer.fee }))
      if (building) game.apply({ type: 'building.updated', at: '', data: building })
      return true
    })
    if (ok) {
      done++
      sent += ids.length
    }
  }
  if (done) game.toast(`${sent === 1 ? '1 Person ist' : `${sent} Leute sind`} unterwegs zum Lehrgang`)
  // Mit dem alten Stand würde das Spiel für dieselbe Lücke noch jemanden anmelden.
  const fresh = await props.reload()
  if (done === jobs.length || !fresh) return emit('close')
  busy.value = false
  frozen.value = undefined
}
</script>

<template>
  <div class="starter">
    <header>
      <button class="btn btn-small" :disabled="busy" @click="emit('close')">Zurück zur Übersicht</button>
      <p class="muted">Leute, Fahrzeuge und Schule sind schon ausgesucht. Du kannst alles abwählen oder ändern. Wer im Lehrgang ist, und das Fahrzeug dorthin, fehlt so lange für Einsätze.</p>
    </header>
    <p v-if="!loaded" class="empty">Schulen werden geladen …</p>
    <p v-else-if="!plans.length" class="empty">Hier fehlt gerade kein Lehrgang, oder es sitzen schon genug Leute darin.</p>
    <section v-for="p in loaded ? plans : []" :key="p.training.key" class="card">
      <div class="top">
        <label class="name"><input type="checkbox" :checked="!choice.off.has(p.training.key)" :disabled="busy" @change="toggle(p.training.key)" /><strong>{{ p.training.name }}</strong></label>
        <span class="muted">Dauer {{ formatDuration(seconds(p)) }}</span>
        <span v-if="p.people" class="sum">{{ persons(p.people) }}, {{ formatNumber(p.cost) }} Credits</span>
      </div>
      <p v-if="before(p.training.key)" class="basis">Grundlage für {{ before(p.training.key) }}. Ist der Lehrgang vorbei, startest du hier den nächsten.</p>
      <template v-if="!choice.off.has(p.training.key)">
        <label v-if="p.offer" class="school">Schule
          <select class="input" :value="p.offer.key" :disabled="busy" @change="choice.school[p.training.key] = ($event.target as HTMLSelectElement).value">
            <option v-for="o in p.offers" :key="o.key" :value="o.key">{{ offerText(o) }}</option>
          </select>
        </label>
        <p v-else class="lack">Dafür hat gerade keine Schule Platz. Baue eine passende Schule, warte auf einen freien Lehrsaal oder frage deinen Verbund.</p>
        <ul v-if="p.people || skipped(p).length">
          <li v-for="g in stationsOf(p)" :key="`${g.course}-${g.station.id}`">
            <label><input type="checkbox" checked :disabled="busy" @change="toggle(`${p.training.key}|${g.station.id}`)" /><b>{{ g.station.building.name }}</b></label>
            <span>{{ g.people.map((m) => m.name).join(', ') }}</span>
            <span class="muted">mit {{ g.carriers.map((v) => v.callsign).join(', ') }}<template v-if="p.courses[g.course]?.room.startsAt"> · Beginn {{ formatClock(p.courses[g.course]!.room.startsAt!) }} Uhr</template></span>
          </li>
          <li v-for="s in skipped(p)" :key="s.id"><label class="muted"><input type="checkbox" :disabled="busy" @change="toggle(`${p.training.key}|${s.id}`)" />{{ s.building.name }}</label></li>
        </ul>
        <template v-if="p.offer"><p v-for="o in p.open" :key="o.station.id" class="lack"><b>{{ o.station.building.name }}:</b> {{ o.missing === 1 ? '1 Platz bleibt' : `${o.missing} Plätze bleiben` }} offen, {{ o.reason }}.</p></template>
      </template>
    </section>
    <footer v-if="loaded && plans.length">
      <span v-if="game.funds < cost" class="lack">Dir fehlen {{ formatNumber(cost - game.funds) }} Credits.</span>
      <button class="btn btn-primary" :disabled="busy || !courses.length || game.funds < cost" @click="start">
        {{ busy ? 'Wird gestartet …' : `${courses.length === 1 ? '1 Lehrgang' : `${courses.length} Lehrgänge`} für ${persons(people)} starten (${formatNumber(cost)} Credits)` }}
      </button>
    </footer>
  </div>
</template>

<style scoped>
.starter { display: grid; gap: 8px; padding: 12px 14px 0; }
p { margin: 0; }
header { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; }
header p { flex: 1 1 280px; font-size: 14px; }
.card { display: grid; gap: 8px; padding: 10px 12px; background: var(--surface-2); border-radius: var(--radius); }
.top { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 12px; }
.name { display: flex; align-items: center; gap: 8px; }
.name strong { color: #fff; font: 600 18px/1.2 var(--font-head); }
.sum { margin-left: auto; font-variant-numeric: tabular-nums; }
.basis { font-size: 14px; }
.school { display: grid; gap: 4px; }
.school .input { width: 100%; }
ul { display: grid; margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: minmax(150px, 1fr) minmax(0, 2fr) minmax(0, 1.4fr); gap: 2px 12px; padding: 6px 0; border-top: 1px solid var(--line); font-size: 14px; }
li label { display: flex; align-items: baseline; gap: 8px; min-width: 0; overflow-wrap: anywhere; }
li span { overflow-wrap: anywhere; }
.lack { color: #f0c36a; font-size: 14px; }
footer { position: sticky; bottom: 0; display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 8px 14px; padding: 10px 0; background: var(--surface); border-top: 1px solid var(--line); }
@media (max-width: 560px) {
  li { grid-template-columns: 1fr; }
  .sum { margin-left: 0; flex-basis: 100%; }
  footer .btn { width: 100%; }
}
</style>
