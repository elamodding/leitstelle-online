<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { closedFor, lastDays, ratingText, roomStates, type RoomState } from '@/lib/clinic'
import { formatDuration, formatNumber } from '@/lib/format'
import { ageText } from '@/lib/persons'
import type { ClinicDetail } from '@/lib/types'
import { useClinics } from '@/lists'
import BarChart from './BarChart.vue'
import BarList from './BarList.vue'
import ClinicPatientRow from './ClinicPatientRow.vue'
import SeverityTag from './SeverityTag.vue'

/** Klinikbetrieb eines Hauses. Er läuft von selbst, hier ist zu sehen, wo es klemmt. */
const props = defineProps<{ id: number }>()
const game = useGame()
const clinics = useClinics()
const data = ref<ClinicDetail>()
const failed = ref(false)
let request = 0
let timer: ReturnType<typeof setTimeout> | undefined

async function load() {
  clearTimeout(timer)
  timer = undefined
  const current = ++request
  try {
    const result = await api.clinic(props.id)
    if (current !== request) return
    data.value = result
    failed.value = false
  } catch {
    if (current === request) failed.value = !data.value
  }
}
watch(() => props.id, () => {
  data.value = undefined
  void load()
}, { immediate: true })
watch(() => [clinics.changes[props.id], game.connected], () => (timer ??= setTimeout(() => void load(), 500)))
onBeforeUnmount(() => {
  request++
  clearTimeout(timer)
})

const overview = computed(() => data.value?.overview)
const rooms = computed(() => (data.value ? roomStates(data.value, game.now) : []))
const waiting = computed(() => rooms.value.reduce((sum, r) => sum + r.waiting, 0))
const full = (r: RoomState) => r.places !== undefined && r.busy >= r.places
/** Womit sich der größte Engpass beheben lässt. */
const advice = computed(() => {
  const list: string[] = []
  const worst = rooms.value.filter((r) => r.waiting >= 2).sort((a, b) => b.waiting - a.waiting)[0]
  if (worst) list.push(`Vor ${worst.label} warten gerade ${worst.waiting} Patienten. Mehr Plätze gibt es über den Ausbau.`)
  const lack = data.value?.missing[0]
  if (lack) {
    list.push(`Die Fachabteilung ${lack.name} hat zuletzt ${lack.count === 1 ? 'einem Patienten' : `${lack.count} Patienten`} gefehlt. ${data.value!.ambulances
      ? 'Dein Verlegungsdienst bringt solche Patienten in ein anderes Haus von dir oder deinem Verbund, das sie hat.' : 'Baue sie hier oder richte einen Verlegungsdienst ein, der solche Patienten in ein anderes Haus bringt.'}`)
  }
  if (overview.value && overview.value.occupied >= overview.value.beds * 0.9) list.push('Fast alle Betten sind belegt. Deshalb nimmt die Klinik gerade nur Patienten vom Rettungsdienst auf.')
  return list
})
const extras = computed(() => (data.value ? [
  data.value.speed && `Behandlung ${data.value.speed} % schneller`, data.value.walkIns && `${data.value.walkIns} % mehr Patienten von selbst`,
  data.value.income && `${data.value.income} % mehr Credits für sie und die Reha`,
  data.value.ambulances && `${data.value.ambulances} Krankenwagen für Verlegungen`,
].filter(Boolean).join(' · ') : ''))
const METRICS = [
  { key: 'patients', label: 'Patienten', unit: 'Patienten', of: (d: ClinicDetail['days'][number]) => d.rescue + d.walkIns + d.transfersIn + d.rehab },
  { key: 'credits', label: 'Einnahmen', unit: 'Credits', of: (d: ClinicDetail['days'][number]) => d.credits },
  { key: 'waited', label: 'Wartezeit', unit: 'Minuten je Patient', of: (d: ClinicDetail['days'][number]) => (d.discharged ? Math.round(d.waited / d.discharged / 6) / 10 : 0) },
] as const
const metric = ref<(typeof METRICS)[number]['key']>('patients')
const chosen = computed(() => METRICS.find((m) => m.key === metric.value)!)
const bars = computed(() => (data.value ? lastDays(data.value, game.now, chosen.value.of) : []))
const sum = (key: 'rescue' | 'walkIns' | 'transfersIn' | 'transfersOut' | 'operations' | 'births' | 'rehab') => (data.value?.days ?? []).reduce((s, d) => s + d[key], 0)
const totals = computed(() => [
  { name: 'Mit dem Rettungsdienst', count: sum('rescue') }, { name: 'Von selbst gekommen', count: sum('walkIns') }, { name: 'Aus anderen Kliniken übernommen', count: sum('transfersIn') },
  { name: 'In andere Kliniken verlegt', count: sum('transfersOut') }, { name: 'In der Reha', count: sum('rehab') }, { name: 'Operationen', count: sum('operations') }, { name: 'Geburten', count: sum('births') },
].filter((t) => t.count))
const until = (iso?: string) => (iso ? formatDuration(Math.max(0, (new Date(iso).getTime() - game.now) / 1000)) : '')
const showLeft = ref(false)
const closed = computed(() => closedFor(overview.value?.closure, game.now))
const busy = ref(false)
/** `undefined` meldet die Klinik wieder an. */
async function setClosure(minutes?: number) {
  busy.value = true
  const result = await game.attempt(() => (minutes ? api.closeClinic(props.id, minutes) : api.openClinic(props.id)))
  if (result) data.value = result
  busy.value = false
}
</script>

<template>
  <div class="clinic">
    <p v-if="failed" class="muted">Der Klinikbetrieb ließ sich nicht laden. <button class="btn btn-small" @click="load">Noch einmal</button></p>
    <p v-else-if="!data" class="muted">Lädt …</p>
    <template v-else-if="overview">
      <dl class="tiles">
        <div><dt>Ruf</dt><dd>{{ overview.rating }} <small>von 100, {{ ratingText(overview.rating) }}</small></dd></div>
        <div><dt>In Behandlung</dt><dd>{{ data.patients.length }} <small>{{ waiting ? `${waiting} warten` : 'niemand wartet' }}</small></dd></div>
        <div><dt>Betten für Einsätze</dt><dd>{{ overview.occupied }} <small>von {{ overview.beds }} belegt</small></dd></div>
        <div><dt>Nächste Abrechnung</dt><dd>{{ formatNumber(overview.pending) }} <small>{{ overview.settleAt ? `Credits in ${until(overview.settleAt)}` : 'Credits' }}</small></dd></div>
      </dl>
      <p v-if="overview.group">Gehört zur Klinikgruppe <strong>{{ overview.group }}</strong>.</p>
      <p v-if="extras" class="muted">{{ extras }}</p>
      <ul v-if="advice.length" class="advice"><li v-for="a in advice" :key="a">{{ a }}</li></ul>

      <section v-if="closed || overview.mayClose" class="desk" :class="{ closed }">
        <h3>Notfälle</h3>
        <p v-if="closed"><strong>Abgemeldet, noch {{ closed }}</strong><br />{{ overview.closure!.reason }}. Der Rettungsdienst fährt möglichst ein anderes Haus an.</p>
        <p v-else class="muted">Die Klinik nimmt Notfälle an. Wird es zu voll, kannst du sie eine Zeit lang abmelden. Dann fährt der Rettungsdienst möglichst ein anderes Haus an.</p>
        <p v-if="overview.mayClose" class="choices">
          <button v-if="closed" class="btn btn-small btn-primary" :disabled="busy" @click="setClosure()">Wieder anmelden</button>
          <template v-else><button v-for="m in [30, 60, 120]" :key="m" class="btn btn-small" :disabled="busy" @click="setClosure(m)">{{ m === 30 ? '30 Minuten abmelden' : m === 60 ? '1 Stunde abmelden' : '2 Stunden abmelden' }}</button></template>
        </p>
      </section>

      <section>
        <h3>Bereiche</h3>
        <ul class="rooms">
          <li v-for="r in rooms" :key="r.key">
            <strong>{{ r.label }}</strong>
            <span>{{ r.places === undefined ? r.busy : `${r.busy} von ${r.places}` }}</span>
            <span v-if="r.places !== undefined" class="track" aria-hidden="true"><i :class="{ full: full(r) }" :style="{ width: `${Math.min(100, (100 * r.busy) / r.places)}%` }" /></span>
            <small>{{ r.waiting ? `${r.waiting} ${r.waiting === 1 ? 'wartet' : 'warten'}` : r.places === undefined ? 'hier ist immer Platz' : full(r) ? 'voll' : 'frei' }}</small>
          </li>
        </ul>
      </section>

      <section v-if="data.incoming.length">
        <h3>Unterwegs hierher</h3>
        <ul class="list">
          <li v-for="p in data.incoming" :key="p.id" class="row"><SeverityTag :person="p" /><span class="who"><strong>{{ p.name }}</strong><small>{{ [ageText(p.age), p.vehicle, p.department, p.room && `${p.room} steht bereit`].filter(Boolean).join(' · ') }}</small></span><span>{{ p.arriveAt ? `noch ${until(p.arriveAt)}` : 'wird übergeben' }}</span></li>
        </ul>
      </section>
      <section v-if="overview.trips.length">
        <h3>Verlegungen</h3>
        <ul class="list">
          <li v-for="t in overview.trips" :key="t.id" class="row"><span class="who"><strong>{{ t.back ? 'Krankenwagen auf dem Rückweg' : t.patient }}</strong><small>{{ t.back ? `von ${t.toName}` : `von ${t.fromName} nach ${t.toName}` }}</small></span><span>noch {{ until(t.arriveAt) }}</span></li>
        </ul>
      </section>

      <section>
        <h3>Patienten <span class="muted">{{ data.patients.length }}</span></h3>
        <ul v-if="data.patients.length" class="list"><ClinicPatientRow v-for="p in data.patients" :key="p.id" :patient="p" :now="game.now" /></ul>
        <p v-else class="muted">Gerade ist niemand in Behandlung.</p>
        <button v-if="data.discharged.length" class="btn btn-small" :aria-expanded="showLeft" @click="showLeft = !showLeft">{{ showLeft ? 'Entlassene ausblenden' : 'Zuletzt entlassene zeigen' }}</button>
        <ul v-if="showLeft" class="list"><ClinicPatientRow v-for="p in data.discharged" :key="p.id" :patient="p" :now="game.now" left /></ul>
      </section>

      <section>
        <nav aria-label="Was die Grafik zeigt"><button v-for="m in METRICS" :key="m.key" class="btn btn-small" :aria-pressed="metric === m.key" @click="metric = m.key">{{ m.label }}</button></nav>
        <BarChart :title="`${chosen.label}, letzte 14 Tage`" :unit="chosen.unit" :bars="bars" />
      </section>
      <div class="lists">
        <BarList title="Die letzten 14 Tage" :rows="totals" empty="Noch war niemand hier." />
        <BarList title="Häufigste Diagnosen" :rows="data.diagnoses" empty="Noch keine Diagnosen." />
        <BarList v-if="data.missing.length" title="Diese Fachabteilungen fehlten" :rows="data.missing" empty="" />
      </div>
      <p class="muted">Schwere Fälle kommen zuerst an die Reihe. Kurze Wartezeiten und passende Fachabteilungen verbessern den Ruf, und mit besserem Ruf kommen mehr Patienten von selbst. Sie belegen keine Betten für deine Einsätze. Nach schweren Krankheiten und Verletzungen geht es oft in die Reha, hier im Haus oder mit dem Krankenwagen in eine deiner anderen Kliniken.</p>
    </template>
  </div>
</template>

<style scoped>
.clinic { display: grid; gap: 18px; padding: 14px 16px 18px; }
.clinic > p, section > p { margin: 0; }
section { display: grid; gap: 8px; min-width: 0; }
h3 { font-size: 16px; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 8px; margin: 0; }
.tiles div { padding: 9px 12px; border-radius: var(--radius); background: var(--surface-3); }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; color: #fff; font-size: 21px; font-weight: 600; }
dd small { color: var(--text-muted); font-size: 12px; font-weight: 400; }
ul { display: grid; gap: 5px; margin: 0; padding: 0; list-style: none; }
.advice li { padding: 8px 12px; border-left: 3px solid var(--accent); background: var(--surface-3); }
.rooms { grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); gap: 8px; }
.rooms li { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-content: start; gap: 4px 8px; padding: 8px 12px; border-radius: var(--radius); background: var(--surface-3); }
.rooms small { grid-column: 1 / -1; color: var(--text-muted); font-size: 12px; }
.track { grid-column: 1 / -1; height: 6px; border-radius: var(--radius); background: var(--hover); overflow: hidden; }
.track i { display: block; height: 100%; background: #b3aea4; }
.track .full { background: var(--accent); }
.desk { padding: 10px 12px; border-left: 3px solid var(--line); background: var(--surface-3); }
.desk.closed { border-color: var(--brand-red); }
.choices { display: flex; flex-wrap: wrap; gap: 6px; }
.row { display: flex; align-items: center; gap: 10px; padding: 7px 10px; border-radius: var(--radius); background: var(--surface-3); }
.who { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.who small { display: block; color: var(--text-muted); font-size: 12px; }
nav { display: flex; flex-wrap: wrap; gap: 6px; }
nav [aria-pressed='true'] { background: var(--surface-3); border-color: #888; color: #fff; }
section > .btn { justify-self: start; }
.lists { display: grid; grid-template-columns: repeat(auto-fit, minmax(230px, 1fr)); gap: 18px; }
</style>
