<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useClinics } from '@/lists'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { ageText, DOCTOR, SEVERITY_TEXT, isAtScene, mayMeetDoctor, personStatus, treatmentProgress } from '@/lib/persons'
import type { CareCourse, PatientFile, TransportDestination } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import DestinationTable from './DestinationTable.vue'
import SeverityTag from './SeverityTag.vue'

/** Patientenakte: Befund lesen, Maßnahmen und Vorgehen wählen, Klinik anmelden. */
const props = defineProps<{ id: number; missionId: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const clinics = useClinics()
const file = ref<PatientFile>()
const busy = ref(false)
const chosen = ref<string[]>([])
const COUNT = 2
const COURSES: { key: CareCourse; title: string; text: string }[] = [
  { key: 'GO', title: 'Zügig in die Klinik', text: 'Nur das Nötigste, dann los. Halbiert die Zeit vor Ort.' },
  { key: 'STAY', title: 'Erst stabilisieren', text: 'In Ruhe vor Ort behandeln. Dauert etwas länger.' },
]

const mission = computed(() => game.missions.get(props.missionId))
const person = computed(() => mission.value?.persons.find((p) => p.id === props.id))
const patient = computed(() => person.value?.kind !== 'PRISONER')
const onSite = computed(() => (mission.value ? game.vehiclesAt(mission.value) : []).filter((v) => v.status === 4))
const doctorOnSite = computed(() => onSite.value.some((v) => game.typeOf(v)?.capabilities.roles?.includes(DOCTOR)))
const doctorsComing = computed(() => (mission.value ? game.vehiclesAt(mission.value) : []).filter((v) => v.status === 3 && game.isMine(v) && !game.typeOf(v)?.capabilities.air && game.typeOf(v)?.capabilities.roles?.includes(DOCTOR)))
const meets = computed(() => !!person.value && onSite.value.some((v) => game.isMine(v) && game.typeOf(v)?.capabilities.roles?.includes(person.value!.role) && !mission.value!.persons.some((p) => p.vehicleId === v.id)) && mayMeetDoctor(person.value, game.withoutForeignMeetings(mission.value!.persons), doctorOnSite.value, doctorsComing.value, game.limits?.rendezvousSeconds ?? 0, game.now))
const vehicle = computed(() => (person.value?.vehicleId ? game.vehicles.get(person.value.vehicleId) : undefined))
const worsensIn = computed(() => (person.value?.worsensAt ? Math.max(0, Math.round((new Date(person.value.worsensAt).getTime() - game.now) / 1000)) : undefined))
const taken = computed(() => person.value?.measures?.split(',') ?? [])
const leaves = computed(() => !!person.value?.needsTransport)
const VITALS = computed(() => {
  const v = file.value?.vitals
  if (!v) return []
  const none = v.pulse === 0
  return [
    { name: 'Puls', value: none ? 'nicht tastbar' : `${v.pulse}/min`, bad: v.pulse < 50 || v.pulse > 120 },
    { name: 'Blutdruck', value: none ? 'nicht messbar' : `${v.pressure[0]}/${v.pressure[1]}`, bad: v.pressure[0] < 100 || v.pressure[0] > 180 },
    { name: 'Sauerstoff', value: `${v.oxygen} %`, bad: v.oxygen < 92 },
    { name: 'Schmerz', value: `${v.pain} von 10`, bad: v.pain >= 7 },
  ]
})

async function load() {
  if (viewedPlayer) return
  const result = await game.attempt(() => api.patient(props.id))
  if (result) file.value = result
}
/** Was sich an der Akte ändert, ohne die laufende Zeit. */
const version = computed(() => person.value && JSON.stringify([person.value.state, person.value.severity, person.value.measures, person.value.course, person.value.targetId, person.value.urgent, person.value.needsDoctor, person.value.vehicleId, person.value.rendezvous, onSite.value.length, doctorsComing.value.map((v) => v.arriveAt)]))
watch(version, () => person.value && void load(), { immediate: true })
// Abmeldungen und die Belegung der Bereiche. In einer vollen Klinik ändert sich ständig etwas.
let timer: ReturnType<typeof setTimeout> | undefined
watch(() => file.value?.destinations?.map((d) => clinics.changes[d.buildingId]).join(), () => {
  timer ??= setTimeout(() => {
    timer = undefined
    if (person.value && !busy.value) void load()
  }, 1500)
})
onUnmounted(() => clearTimeout(timer))
// Abtransportiert, vor Ort entlassen oder Einsatz beendet.
watch(() => !person.value || !isAtScene(person.value), (gone) => gone && emit('close'), { immediate: true })

async function act(action: () => Promise<void>) {
  busy.value = true
  await game.attempt(action)
  busy.value = false
  await load()
}
const toggle = (key: string) => {
  chosen.value = chosen.value.includes(key) ? chosen.value.filter((k) => k !== key) : [...chosen.value, key].slice(-COUNT)
}
/** Die Lösung kommt erst mit der neu geladenen Akte. */
const mark = (key: string) => (!person.value?.measures || !file.value?.right.length ? '' : file.value.right.includes(key) ? 'good' : taken.value.includes(key) ? 'bad' : '')
const announce = (d?: TransportDestination) => act(() => api.patientDestination(props.id, d?.buildingId))
</script>

<template>
  <BaseDialog v-if="person" :title="patient ? 'Patientenakte' : 'Festnahme'" wide @close="emit('close')">
    <div class="file">
      <header class="head" :class="person.severity && `s${person.severity}`">
        <div class="who">
          <strong>{{ person.name }}</strong>
          <span><template v-if="person.age !== undefined">{{ ageText(person.age) }} · </template>{{ person.condition ?? (!patient ? 'Festgenommen' : person.assessed ? (['KTW', 'ITW'].includes(person.role) ? 'Geplanter Transport' : 'In Behandlung') : 'Noch nicht gesichtet') }}</span>
        </div>
        <span v-if="person.severity" class="grade"><SeverityTag :person="person" /> {{ SEVERITY_TEXT[person.severity] }}</span>
        <span v-if="person.score" class="score" :class="person.score > 0 ? 'good' : 'bad'">Vergütung {{ person.score > 0 ? '+' : '−' }}{{ Math.abs(person.score) }} %</span>
      </header>

      <div class="progress">
        <span>{{ personStatus(person, doctorOnSite) }}<template v-if="vehicle"> · {{ vehicle.callsign }}</template></span>
        <span class="bar" role="progressbar" aria-label="Versorgung" :aria-valuenow="Math.round(treatmentProgress(person, game.now) * 100)"><span :style="{ width: `${treatmentProgress(person, game.now) * 100}%` }" /></span>
      </div>

      <p v-if="patient && !person.assessed" class="note">Sobald Rettungsdienst vor Ort ist, siehst du hier Befund und Messwerte und kannst über die Behandlung entscheiden.</p>
      <p v-if="worsensIn !== undefined" class="note warn">Niemand kümmert sich um diesen Patienten. In {{ formatDuration(worsensIn) }} geht es ihm schlechter.</p>
      <p v-if="person.worsened" class="note">Der Zustand hat sich durch das Warten schon verschlechtert.</p>

      <div v-if="file?.mayHurry || file?.teleDoctor !== undefined" class="actions">
        <button v-if="file.mayHurry" class="btn" :disabled="busy" @click="act(() => api.patientUrgent(id))">Als Nächstes versorgen</button>
        <button v-if="file.teleDoctor !== undefined" class="btn btn-primary" :disabled="busy" @click="act(() => api.patientTeleDoctor(id))">Telenotarzt zuschalten ({{ formatNumber(file.teleDoctor) }} Credits)</button>
      </div>
      <section v-if="file?.rendezvous && person.state === 'WAITING'" class="meet">
        <h3>Notarzt-Rendezvous <span class="saved">spart etwa {{ formatDuration(file.rendezvous.savedSeconds) }}</span></h3>
        <p>{{ file.rendezvous.doctor }} braucht noch {{ formatDuration(file.rendezvous.doctorIn) }} bis zur Einsatzstelle. {{ file.rendezvous.carrier }} kann den Patienten schon versorgen<template v-if="file.rendezvous.place"> und ihm Richtung {{ file.rendezvous.clinic }} entgegenfahren. Unterwegs steigt der Notarzt um.</template><template v-else>, der Notarzt kommt dann gerade rechtzeitig dazu. Danach geht es ins {{ file.rendezvous.clinic }}.</template></p>
        <p v-if="file.rendezvous.place" class="muted">Treffpunkt: <strong>{{ file.rendezvous.place }}</strong><template v-if="file.rendezvous.meetIn">, in etwa {{ formatDuration(file.rendezvous.meetIn) }}</template></p>
        <button class="btn btn-primary" :disabled="busy" @click="act(() => api.patientRendezvous(id, file!.rendezvous!.clinicId))">Rendezvous vereinbaren</button>
      </section>
      <p v-else-if="file && meets" class="note">Ein Rendezvous mit dem Notarzt würde hier gerade keine Zeit sparen.</p>
      <p v-if="person.rendezvous" class="note">Rendezvous vereinbart: Nach der Versorgung fährt {{ vehicle?.callsign ?? 'der Rettungswagen' }} los und trifft den Notarzt unterwegs.</p>
      <p v-if="person.urgent" class="note">Vorgezogen: Das nächste freie Fahrzeug kümmert sich zuerst um diesen Patienten.</p>

      <template v-if="file?.findings">
        <section>
          <h3>Befund</h3>
          <p>{{ file.findings }}</p>
          <dl class="vitals">
            <div v-for="v in VITALS" :key="v.name" :class="{ off: v.bad }"><dt>{{ v.name }}</dt><dd>{{ v.value }}</dd></div>
          </dl>
        </section>

        <section v-if="file.decidable || person.measures">
          <h3>Maßnahmen <span class="muted">{{ person.measures ? 'festgelegt' : `wähle ${COUNT}` }}</span></h3>
          <div class="choices">
            <button
              v-for="m in file.choices" :key="m.key" class="choice" :class="[mark(m.key), { on: person.measures ? taken.includes(m.key) : chosen.includes(m.key) }]"
              :aria-pressed="person.measures ? taken.includes(m.key) : chosen.includes(m.key)" :disabled="busy || !!person.measures" @click="toggle(m.key)"
            >
              {{ m.name }}<small v-if="mark(m.key)">{{ mark(m.key) === 'bad' ? 'half hier nicht' : taken.includes(m.key) ? 'genau richtig' : 'wäre richtig gewesen' }}</small>
            </button>
          </div>
          <button v-if="!person.measures" class="btn btn-primary" :disabled="busy || chosen.length !== COUNT" @click="act(() => api.patientMeasures(id, chosen))">So behandeln</button>
        </section>

        <section v-if="leaves && (file.decidable || person.course)">
          <h3>Vorgehen <span v-if="person.course && file.bestCourse" class="muted">{{ person.course === file.bestCourse ? 'gute Wahl' : 'das andere wäre besser gewesen' }}</span></h3>
          <div class="courses">
            <button
              v-for="c in COURSES" :key="c.key" class="choice" :class="{ on: person.course === c.key, good: person.course && c.key === file.bestCourse, bad: file.bestCourse && person.course === c.key && c.key !== file.bestCourse }"
              :aria-pressed="person.course === c.key" :disabled="busy || !!person.course" @click="act(() => api.patientCourse(id, c.key))"
            >
              <strong>{{ c.title }}</strong><small>{{ c.text }}</small>
            </button>
          </div>
        </section>
      </template>

      <section v-if="file?.destinations.length">
        <h3>{{ patient ? 'Klinik vorab anmelden' : 'Zelle vorab anmelden' }}<span v-if="patient && person.department" class="muted"> benötigt: {{ person.department }}</span></h3>
        <p class="muted">Dann fährt {{ vehicle?.callsign ?? 'das Fahrzeug' }} nach der Versorgung ohne Sprechwunsch los. Reserviert ist der Platz damit nicht.</p>
        <DestinationTable :destinations="file.destinations" :patient="patient" :busy="busy" :chosen="person.targetId" verb="Anmelden" @choose="announce" />
        <button v-if="person.targetId" class="btn btn-small undo" :disabled="busy" @click="announce()">Anmeldung zurücknehmen</button>
      </section>

      <p v-if="person.condition && !person.measures" class="muted">Ohne Entscheidung behandelt die Besatzung selbst, das kostet dich nichts. Gute Entscheidungen bringen bis zu {{ leaves ? 20 : 10 }} % mehr.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.file { display: grid; gap: 14px; padding: 14px 16px 18px; }
.head { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; padding: 12px 14px; border-left: 5px solid var(--border); border-radius: var(--radius); background: var(--surface-3); }
.s1 { border-left-color: #e03131; }
.s2 { border-left-color: #f2c80f; }
.s3 { border-left-color: #2f9e44; }
.who { flex: 1 1 200px; min-width: 0; overflow-wrap: anywhere; }
.who strong { display: block; color: #fff; font-size: 17px; }
.score { padding: 2px 10px; border-radius: var(--radius); background: var(--track); font-weight: 600; }
.progress { display: grid; gap: 6px; }
.bar { height: 8px; background: var(--track); border-radius: var(--radius); overflow: hidden; }
.bar span { display: block; height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.note { padding: 8px 12px; border-radius: var(--radius); background: var(--surface-3); }
.warn { background: #54262f; color: #fff; }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
.meet { display: grid; gap: 8px; justify-items: start; padding: 12px 14px; border-left: 5px solid var(--brand-red); border-radius: var(--radius); background: var(--surface-3); }
.meet > * { margin: 0; }
.saved { color: #7bd88f; font-size: 14px; font-weight: 600; }
h3 { margin: 0 0 6px; }
h3 .muted { font-size: 13px; font-weight: 400; }
.vitals { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 8px; margin: 10px 0 0; }
.vitals div { padding: 8px 12px; border-radius: var(--radius); background: var(--track); }
.vitals dt { color: var(--text-muted); font-size: 12px; }
.vitals dd { margin: 0; font-size: 17px; font-weight: 600; }
.vitals .off dd { color: #ff9d9d; }
.choices, .courses { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 8px; margin-bottom: 10px; }
.courses { margin-bottom: 0; }
.choice { display: grid; gap: 2px; align-content: center; min-height: 48px; padding: 8px 12px; border: 1px solid var(--border); border-radius: var(--radius); background: var(--surface-2); color: var(--text); font: inherit; text-align: left; cursor: pointer; transition: background-color var(--quick), border-color var(--quick); }
.choice:hover:not(:disabled) { background: var(--hover); }
.choice:disabled { cursor: default; opacity: 1; }
.choice small { color: var(--text-muted); }
.choice.on { border-color: var(--accent); background: color-mix(in srgb, var(--accent-strong) 35%, var(--surface-2)); }
.choice.good { border-color: #2f9e44; }
.choice.good.on { background: color-mix(in srgb, #2f9e44 25%, var(--surface-2)); }
.choice.bad.on { border-color: #e03131; background: color-mix(in srgb, #e03131 22%, var(--surface-2)); }
.score.good { color: #7bd88f; }
.score.bad { color: #ff9d9d; }
.undo { margin-top: 8px; }
</style>
