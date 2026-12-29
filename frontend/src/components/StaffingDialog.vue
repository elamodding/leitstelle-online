<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { withBasics } from '@/lib/courseplan'
import { formatDuration, formatNumber } from '@/lib/format'
import { ORGS } from '@/lib/orgs'
import { allGaps, orderStations, stationNeeds, type Gap, type StaffingOrder, type StationNeed } from '@/lib/staffing'
import type { Org } from '@/lib/types'
import { useStaff } from '@/staff'
import BaseDialog from './BaseDialog.vue'
import CourseStarter from './CourseStarter.vue'
import OrgIcon from './OrgIcon.vue'

/** Alle Wachen auf einen Blick: Wie viele Leute da sind, wie viele es braucht und welche Ausbildungen fehlen. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const { members, loaded, reload } = useStaff()

const state = ref<StationNeed['state'] | 'all'>('all')
const org = ref<Org | ''>('')
const text = ref('')
const training = ref('')
const reserve = ref(false)
const order = ref<StaffingOrder>('missing')
const open = ref(new Set<number>())
/** Lehrgänge starten: für eine Wache oder für alle, die gerade in der Liste stehen. */
const starting = ref<{ station?: number; training?: string }>()

const all = computed(() => stationNeeds({
  buildings: [...game.buildings.values()].filter((b) => b.userId === game.me?.id && !b.allianceId),
  vehiclesOf: game.vehiclesOf, members: members.value, buildingType: (id) => game.buildingType.get(id), vehicleType: (id) => game.vehicleType.get(id),
  trainings: game.trainings, minBreathing: game.limits.minBreathing,
}, reserve.value))
const orgs = computed(() => (Object.keys(ORGS) as Org[]).filter((o) => all.value.some((s) => s.org === o)))
const matching = computed(() => {
  const search = text.value.trim().toLowerCase()
  return all.value.filter((s) => (!org.value || s.org === org.value) && s.building.name.toLowerCase().includes(search))
})
const gaps = computed(() => allGaps(matching.value))
const picked = computed(() => gaps.value.find((g) => g.key === training.value)?.key)
const shown = computed(() => orderStations(matching.value.filter((s) => (state.value === 'all' || s.state === state.value)
  && (!picked.value || s.gaps.some((g) => g.key === picked.value))), order.value))
const startStations = computed(() => (starting.value?.station ? all.value.filter((s) => s.id === starting.value!.station) : matching.value))
/** Was zuerst gelernt werden muss, weil es sonst niemand lernen kann. */
const basics = computed(() => new Map(withBasics(shown.value, members.value, game.trainings).map((s) => [s.id, s.gaps.filter((g) => g.pupils)])))
/** Ausbildungen, für die noch jemand in den Lehrgang müsste. */
const lacking = (list: Gap[]) => list.some((g) => g.missing > g.learning)
const count = (key: StationNeed['state'] | 'all') => (key === 'all' ? matching.value.length : matching.value.filter((s) => s.state === key).length)
const missing = computed(() => matching.value.reduce((sum, s) => sum + s.missing, 0))
const TABS = [
  { key: 'all', label: 'Alle Wachen' },
  { key: 'people', label: 'Leute fehlen' },
  { key: 'training', label: 'Ausbildung fehlt' },
  { key: 'full', label: 'Voll besetzt' },
] as const

const people = (n: number) => `${formatNumber(n)} ${n === 1 ? 'Person fehlt' : 'Leute fehlen'}`
const gapText = (g: Gap) => `${g.missing} ${g.name}${g.learning ? ` (${g.learning} im Lehrgang)` : ''}`
const requiredText = (required: Record<string, number>) => Object.entries(required).map(([key, n]) => `${n} ${game.trainings.find((t) => t.key === key)?.name ?? key}`).join(', ')
const campaignLeft = (s: StationNeed) => (s.building.campaign ? (Date.parse(s.building.campaign.endsAt) - game.now) / 1000 : 0)
function toggle(id: number) {
  if (!open.value.delete(id)) open.value.add(id)
}
</script>

<template>
  <BaseDialog :title="starting ? 'Lehrgänge starten' : 'Wachenübersicht'" wide @close="emit('close')">
    <p v-if="!loaded" class="hint muted">Personal wird geladen …</p>
    <CourseStarter v-else-if="starting" :stations="startStations" :members="members" :training="starting.training" :reload="reload" @close="starting = undefined" />
    <template v-else>
      <div class="tabs" role="group" aria-label="Auswahl">
        <button v-for="t in TABS" :key="t.key" :aria-pressed="state === t.key" @click="state = t.key"><strong>{{ formatNumber(count(t.key)) }}</strong>{{ t.label }}</button>
      </div>
      <div class="tools">
        <input v-model="text" class="input" type="search" placeholder="Wache suchen" aria-label="Wache suchen" />
        <select v-if="orgs.length > 1" v-model="org" class="input" aria-label="Organisation"><option value="">Alle Organisationen</option><option v-for="o in orgs" :key="o" :value="o">{{ ORGS[o].name }}</option></select>
        <select v-model="order" class="input" aria-label="Sortierung"><option value="missing">Meiste fehlende Leute zuerst</option><option value="trainings">Meiste fehlende Ausbildungen zuerst</option><option value="name">Nach Name</option></select>
        <label class="check"><input v-model="reserve" type="checkbox" />Reservefahrzeuge mitrechnen</label>
      </div>
      <section class="total">
        <p><b>{{ missing ? `Insgesamt ${people(missing)}.` : 'Überall sind genug Leute.' }}</b> Gerechnet wird, was alle Fahrzeuge zusammen brauchen, um gleichzeitig mit Mindestbesatzung auszurücken.</p>
        <div v-if="gaps.length" class="chips" role="group" aria-label="Fehlende Ausbildungen">
          <span class="muted">Ausbildungen:</span>
          <button v-for="g in gaps" :key="g.key" class="btn btn-small" :class="{ on: picked === g.key }" :aria-pressed="picked === g.key" :title="`Nur Wachen zeigen, denen ${g.name} fehlt`" @click="training = picked === g.key ? '' : g.key">{{ gapText(g) }}</button>
          <button v-if="lacking(picked ? gaps.filter((g) => g.key === picked) : gaps)" class="btn btn-small btn-primary" @click="starting = { training: picked }">{{ picked ? `${gaps.find((g) => g.key === picked)?.name}: Lehrgang für alle Wachen starten` : 'Alle fehlenden Lehrgänge starten' }}</button>
        </div>
      </section>
      <ul>
        <li v-for="s in shown" :key="s.id" :class="s.state">
          <div class="row">
            <OrgIcon :org="s.org" :size="22" />
            <div class="who">
              <h3>{{ s.building.name }}</h3>
              <small class="muted">{{ s.building.volunteer ? 'Ehrenamtlich, es fährt mit, wer kommt' : 'Feste Besatzungen' }}<template v-if="s.inCourse"> · {{ s.inCourse }} im Lehrgang</template></small>
            </div>
            <div class="amount">
              <span><b>{{ s.have }}</b> von {{ s.needed }} nötig</span>
              <span class="meter" aria-hidden="true"><i :style="{ width: `${s.needed ? Math.min(100, s.have / s.needed * 100) : 100}%` }" /></span>
            </div>
            <div class="buttons">
              <button class="btn btn-small" :aria-expanded="open.has(s.id)" @click="toggle(s.id)">Fahrzeuge ({{ s.vehicles.length }})</button>
              <button v-if="lacking(s.gaps)" class="btn btn-small" :class="{ 'btn-primary': !s.missing }" @click="starting = { station: s.id }">Lehrgang starten</button>
              <button class="btn btn-small" :class="{ 'btn-primary': s.missing }" @click="game.dialog = { kind: 'building', id: s.id, tab: 'staff' }">{{ s.missing && !s.building.campaign ? 'Personal werben' : 'Personal' }}</button>
            </div>
          </div>
          <p v-if="s.missing" class="lack"><b>{{ people(s.missing) }}.</b>
            <template v-if="s.tooSmall"> Die Wache hat nur {{ s.building.personnelCapacity }} Personalplätze. Baue sie aus, um genug Leute aufzunehmen.</template>
            <template v-if="campaignLeft(s) > 0"> Werbung läuft noch {{ formatDuration(campaignLeft(s)) }}.</template></p>
          <p v-if="s.gaps.length" class="lack"><b>Ausbildungen fehlen:</b> {{ s.gaps.map(gapText).join(', ') }}</p>
          <p v-for="g in basics.get(s.id)" :key="g.key" class="lack"><b>Zuerst nötig:</b> {{ g.pupils!.length }} {{ g.name }}, darauf baut {{ g.before!.join(', ') }} auf</p>
          <p v-if="!s.vehicles.length" class="muted">Hier steht kein Fahrzeug, das Personal braucht.</p>
          <table v-if="open.has(s.id) && s.vehicles.length" class="table">
            <thead><tr><th scope="col">Fahrzeug</th><th scope="col">Besatzung</th><th scope="col">Ausbildungen</th></tr></thead>
            <tbody>
              <tr v-for="v in s.vehicles" :key="v.id">
                <td><button class="link" @click="game.dialog = { kind: 'vehicle', id: v.id, from: s.id }">{{ v.callsign }}</button> <small class="muted">{{ v.type }}<template v-if="v.reserve"> · Reserve</template></small></td>
                <td :class="{ bad: v.assigned !== undefined && v.assigned < v.needed }">{{ v.assigned === undefined ? `braucht ${v.needed}` : `${v.assigned} von ${v.needed}` }}</td>
                <td :class="{ bad: v.gaps.length }">{{ v.gaps.length ? `Es fehlt: ${v.gaps.map(gapText).join(', ')}` : requiredText(v.required) || 'keine nötig' }}</td>
              </tr>
              <tr v-if="s.free"><td colspan="3" class="muted">{{ s.free === 1 ? '1 Person ist' : `${s.free} Leute sind` }} noch keinem Fahrzeug zugeteilt.</td></tr>
            </tbody>
          </table>
        </li>
      </ul>
      <p v-if="!shown.length" class="hint muted">{{ all.length ? 'Dazu gibt es keine Wache.' : 'Du hast noch keine Wache mit Personal.' }}</p>
    </template>
  </BaseDialog>
</template>

<style scoped>
.tabs { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); border-bottom: 1px solid var(--line); }
.tabs button { display: grid; gap: 1px; padding: 10px 6px 8px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); font-size: 13px; }
.tabs strong { color: #fff; font: 600 21px var(--font-head); }
.tabs button:hover { background: var(--surface-2); }
.tabs [aria-pressed='true'] { border-bottom-color: var(--brand-red); color: #fff; }
.tools { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 10px; padding: 12px 14px 4px; }
.tools input[type='search'] { flex: 1 1 180px; }
.tools select { flex: 0 1 220px; }
.check { display: flex; align-items: center; gap: 6px; font-size: 14px; }
.total { padding: 8px 14px 4px; }
p { margin: 0; }
.hint { padding: 10px 14px; }
.chips { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 8px; }
.chips .on { border-color: var(--brand-red); color: #fff; }
ul { display: grid; gap: 6px; margin: 8px 14px 12px; padding: 0; list-style: none; }
li { display: grid; gap: 6px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid #69db7c; border-radius: var(--radius); content-visibility: auto; contain-intrinsic-size: auto 72px; }
.people { border-left-color: var(--brand-red); }
.training { border-left-color: #e0a526; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 12px; }
.who { flex: 1 1 190px; min-width: 0; overflow-wrap: anywhere; }
h3 { font-size: 16px; }
.amount { flex: 0 0 130px; font-size: 14px; }
.amount span { display: block; }
.meter { height: 5px; margin-top: 4px; overflow: hidden; background: var(--surface-3); border-radius: 3px; }
.meter i { display: block; height: 100%; background: #69db7c; }
.people .meter i { background: var(--brand-red); }
.buttons { display: flex; flex-wrap: wrap; gap: 6px; }
.lack { font-size: 14px; }
.lack b { color: #ffb3a8; }
.training .lack b { color: #f0c36a; }
.bad { color: #ffb3a8; }
@media (max-width: 560px) {
  .tabs button { font-size: 12px; }
  .tools select, .check { flex: 1 1 100%; }
  .buttons { flex: 1 1 100%; }
  .buttons .btn { flex: 1; }
}
</style>
