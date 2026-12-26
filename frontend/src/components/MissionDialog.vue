<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatFactor, formatMoment } from '@/lib/format'
import { SPECIAL_LABEL, progressOf, waitsForTransport } from '@/lib/mission'
import { lackText, needRows, suggest } from '@/lib/needs'
import { chooseVehicles, describePreset } from '@/lib/aao'
import type { AaoPreset, Org, PlayerSettings, TravelTime, Vehicle } from '@/lib/types'
import { availability, DISTANCES, inRange, inReach, type Availability } from '@/lib/vehicles'
import { useMissionList } from '@/missionList'
import AaoBar from './AaoBar.vue'
import BaseDialog from './BaseDialog.vue'
import DistanceFilter from './DistanceFilter.vue'
import FreeVehicles from './FreeVehicles.vue'
import MissionInfo from './MissionInfo.vue'
import MissionNeeds from './MissionNeeds.vue'
import MissionOwner from './MissionOwner.vue'
import MissionReports from './MissionReports.vue'
import MissionVehicles from './MissionVehicles.vue'
import OrgIcon from './OrgIcon.vue'
import PersonRows from './PersonRows.vue'
import UiIcon from './UiIcon.vue'

const ORGS: { org: Org; label: string }[] = [
  { org: 'fire', label: 'Feuerwehr' },
  { org: 'ems', label: 'Rettung' },
  { org: 'police', label: 'Polizei' },
  { org: 'thw', label: 'Kat' },
  { org: 'water', label: 'Wasser' },
  { org: 'mountain', label: 'Berg' },
  { org: 'sea', label: 'See' },
]

/** Spezialkräfte erscheinen erst, wenn sie da sind, sonst wird die Zeile zu lang. */
const shownOrgs = computed(() => ORGS.filter((o, i) => (i < 3 && !game.simple) || mission.value?.personnelOnSite[o.org]))

const props = defineProps<{ id: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const list = useMissionList()
const dialog = useTemplateRef<InstanceType<typeof BaseDialog>>('dialog')
interface Choice {
  state: Availability
  missionId?: number
}
/** Ausgewählte Fahrzeuge mit ihrer Bindung beim Anklicken. Ändert sie sich, fällt die Auswahl weg. */
const selected = ref(new Map<number, Choice>())
const times = ref(new Map<number, TravelTime>())
const loadingTimes = ref(true)
const timesFailed = ref(false)
const busy = ref(false)
const immediate = ref(false)
const full = ref(false)

const mission = computed(() => game.missions.get(props.id))
const vehicles = computed(() => [...game.vehicles.values()])
const assigned = computed(() => vehicles.value.filter((v) => v.missionId === props.id))
/** Auch die Fahrzeuge der anderen Mitglieder. */
const involved = computed(() => (mission.value ? game.vehiclesAt(mission.value) : []))
const onSite = computed(() => involved.value.filter((v) => v.status === 4 || v.status === 5))
const enroute = computed(() => involved.value.filter((v) => v.status === 3))
/** Eigene Fahrzeuge, die nach ihrem jetzigen Einsatz hierher fahren, auch noch auf Transportfahrt. */
const queued = computed(() => vehicles.value.filter((v) => v.nextMissionIds.includes(props.id)))
const queuedOthers = computed(() => mission.value?.queued.filter((v) => !game.isMine(v)) ?? [])
const ems = computed(() => assigned.value.filter((v) => game.vehicleType.get(v.typeId)?.org === 'ems'))
/** Zu globalen Großlagen dürfen Bodenfahrzeuge von weiter weg kommen. */
const roadLimit = computed(() => (mission.value?.global ? game.limits.globalMaxRoadKm || Infinity : game.limits.maxRoadKm))
const candidates = computed(() => vehicles.value.filter((v) =>
  mission.value && availability(v, props.id) && inReach(game.typeOf(v), v, mission.value, roadLimit.value)))
/** Zum Blättern braucht es mehr als einen Einsatz. */
const several = computed(() => !game.simple || list.neighbour(props.id, 1) !== undefined || list.neighbour(props.id, -1) !== undefined)
/** Die Entfernungsgrenze blendet Fahrzeuge aus, dann muss sie sich auch ändern lassen. */
const tooFar = computed(() => !loadingTimes.value && candidates.value.some((v) => game.me && !inRange(game.typeOf(v), times.value.get(v.id), game.me.settings)))
const chosen = computed(() => vehicles.value.filter((v) => selected.value.has(v.id)))
const progress = computed(() => (mission.value ? progressOf(mission.value, game.now) : 0))
/** Wechselt mit dem Einsatz und sobald ein Fahrzeug frei wird, losfährt oder ankommt. */
const timesKey = computed(() => `${props.id}|${candidates.value.map((v) => `${v.id}:${v.version}`).sort().join()}`)

let request = 0
/** Vorlagen und Alarme, die noch auf die Fahrzeiten warten. So geht bei schnellem Tippen keine Taste verloren. */
let queue: (() => void)[] = []

function runQueue() {
  const waiting = queue
  queue = []
  if (waiting.length && timesFailed.value) game.toast('Ohne Fahrzeiten kann die Vorlage keine Fahrzeuge auswählen.', 'error')
  else waiting.forEach((action) => action())
}

/** Kurze Pause, damit schnelles Blättern oder mehrere Statuswechsel nur eine Abfrage auslösen. */
async function loadTimes() {
  const current = ++request
  loadingTimes.value = true
  await new Promise((resolve) => setTimeout(resolve, 150))
  if (current !== request) return
  const result = candidates.value.length ? await game.attempt(() => api.travelTimes(props.id)) : []
  if (current !== request) return
  timesFailed.value = !result
  if (result) times.value = new Map(result.map((t) => [t.vehicleId, t]))
  loadingTimes.value = false
  runQueue()
}
onUnmounted(() => request++)

watch(() => props.id, () => {
  selected.value = new Map()
  times.value = new Map()
  queue = []
  immediate.value = false
})
watch(timesKey, () => {
  selected.value = new Map([...selected.value].filter(([id, was]) => {
    const vehicle = game.vehicles.get(id)
    return vehicle && availability(vehicle, props.id) === was.state && vehicle.missionId === was.missionId
  }))
  void loadTimes()
}, { immediate: true })

function toggle(vehicle: Vehicle) {
  const state = availability(vehicle, props.id)
  if (!selected.value.delete(vehicle.id) && state) {
    selected.value.set(vehicle.id, { state, missionId: vehicle.missionId })
  }
}

/** Ergänzt die Auswahl um die nächsten freien Fahrzeuge. Zweimal ausgelöst heißt doppelte Stärke. */
function choosePreset(preset: AaoPreset) {
  if (busy.value || !game.me) return
  if (loadingTimes.value) {
    queue.push(() => choosePreset(preset))
    return
  }
  const { settings } = game.me
  const free = candidates.value.filter((v) =>
    availability(v, props.id) === 'free' && !selected.value.has(v.id) && inRange(game.typeOf(v), times.value.get(v.id), settings))
  const { vehicles: found, missing: short } = chooseVehicles(preset, free, times.value, game.typeOf)
  found.forEach(toggle)
  if (short.length) {
    game.toast(`${preset.name}, nicht verfügbar: ${describePreset(short, game.vehicleRoles, game.vehicleTypes)}`, 'error')
  }
}

/** Hakt die nächsten freien Fahrzeuge an, die das Fehlende mitbringen. Alarmieren muss der Spieler selbst. */
function chooseSuitable() {
  if (busy.value || !game.me || !mission.value) return
  if (loadingTimes.value) {
    queue.push(chooseSuitable)
    return
  }
  const { settings } = game.me
  // Ohne Fahrzeiten kommt jedes freie Fahrzeug infrage, nur nicht nach Entfernung geordnet.
  const seconds = (v: Vehicle) => times.value.get(v.id)?.seconds ?? 0
  const pool = candidates.value.filter((v) => availability(v, props.id) === 'free' && (timesFailed.value || times.value.has(v.id)) && inRange(game.typeOf(v), times.value.get(v.id), settings))
    .sort((a, b) => seconds(a) - seconds(b) || a.id - b.id)
  suggest(mission.value, chosen.value, pool, game).forEach(toggle)
  const open = needRows(mission.value, chosen.value, game).filter((r) => r.missing > 0)
  if (open.length) game.toast(`Das haben deine freien Fahrzeuge nicht: ${lackText(open.map((r) => ({ ...r.need, label: r.label, required: r.missing, present: 0 })))}`, 'error')
}

function show(id: number | undefined) {
  if (id !== undefined) game.dialog = { kind: 'mission', id }
}

async function alarm(goOn = false) {
  if (queue.length) {
    queue.push(() => void alarm(goOn))
    return
  }
  if (!selected.value.size || busy.value) return
  const id = props.id
  const bound = [...selected.value.values()].some((choice) => choice.state === 'busy')
  busy.value = true
  const result = await game.attempt(() => api.alarm(id, [...selected.value.keys()],
    bound ? (immediate.value ? 'redirect' : 'followUp') : undefined))
  busy.value = false
  if (!result) return
  if (result.rejected.length) {
    game.toast(`${result.rejected.length} Fahrzeug(e) waren nicht mehr verfügbar.`, 'error')
  }
  // Inzwischen kann ein anderer Einsatz offen oder das Fenster geschlossen sein.
  if (game.dialog?.kind !== 'mission' || game.dialog.id !== id) return
  selected.value = new Map()
  if (!goOn || !(result.alarmed.length + result.queued.length)) return
  const next = list.nextOpen(id)
  if (next === undefined) {
    game.toast('Kein weiterer offener Einsatz.')
    emit('close')
  } else {
    show(next)
  }
}

const shareable = computed(() =>
  !!game.alliance && !!mission.value && !mission.value.allianceId && mission.value.ownerId === game.me?.id)

async function share() {
  if (!shareable.value || busy.value) return
  busy.value = true
  await game.attempt(() => api.share(props.id))
  busy.value = false
}

async function abortMajor() {
  if (!confirm('Großlage beenden? Alle Fahrzeuge rücken ein, niemand bekommt eine Vergütung.')) return
  busy.value = true
  await game.attempt(() => api.abortMajor(props.id))
  busy.value = false
}

async function recall(chosen: { id: number }[]) {
  busy.value = true
  await game.attempt(() => api.recall(props.id, chosen.map((v) => v.id)))
  busy.value = false
}

async function saveDistance(change: Partial<PlayerSettings>) {
  if (!game.me) return
  const before = game.me.settings
  const settings = { ...before, ...change }
  game.me.settings = settings
  // Was außerhalb der neuen Grenze liegt, ist nicht mehr zu sehen und darf nicht ausgewählt bleiben.
  selected.value = new Map([...selected.value].filter(([id]) => {
    const vehicle = game.vehicles.get(id)
    return vehicle && inRange(game.vehicleType.get(vehicle.typeId), times.value.get(id), settings)
  }))
  const profile = await game.attempt(() => game.saveSettings(change))
  if (!profile && game.me) game.me.settings = before
}

const isTextField = (target: HTMLElement) => target.matches('input:not([type="checkbox"]), select, textarea')

/** Tastenkürzel nach Abschnitt 4.5. Eingabefelder und mit Tab angesteuerte Knöpfe behalten ihre Tasten. */
function onKey(event: KeyboardEvent) {
  const target = event.target as HTMLElement
  if (event.defaultPrevented || event.ctrlKey || event.altKey || event.metaKey || isTextField(target)) return
  if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    event.preventDefault()
    show(list.neighbour(props.id, event.key === 'ArrowLeft' ? -1 : 1))
  } else if (/^[1-9]$/.test(event.key)) {
    const preset = game.aao.find((p) => p.hotkey === Number(event.key))
    if (preset && !event.repeat) choosePreset(preset)
  } else if (event.key === 'Enter' && !target.closest('button')) {
    event.preventDefault()
    if (!event.repeat) void alarm()
  } else if (event.key === ' ' && !target.closest('button, input')) {
    event.preventDefault()
    if (!event.repeat) void alarm(true)
  }
}

/** Ein gesperrter oder verschwundener Knopf verliert den Fokus, dann kämen Tastenkürzel nicht mehr an. */
watch([busy, () => props.id], async () => {
  await nextTick()
  if (document.activeElement === document.body) dialog.value?.focus()
})

/** Nach einem Mausklick geht der Fokus zurück an das Fenster, damit Enter und Leertaste alarmieren. */
function onClick(event: MouseEvent) {
  if (event.detail > 0 && !(document.activeElement && isTextField(document.activeElement as HTMLElement))) {
    dialog.value?.focus()
  }
}
</script>

<template>
  <BaseDialog v-if="mission" ref="dialog" wide :fit="game.simple" :full="full" :title="mission.keyword" @close="emit('close')" @keydown="onKey" @click.capture="onClick">
    <template #title>
      <OrgIcon :org="mission.org" :size="26" />
      <MissionOwner class="owner" :mission="mission" :size="20" />
      <div class="head">
        <h2><s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s> {{ mission.keyword }} <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span> <span v-if="mission.dispatcher" class="special" :title="`Alarmiert von ${mission.dispatcher}, dafür gibt es ${Math.round(game.limits.dispatchCredits * 100)} % der Credits`">Automatisch</span></h2>
        <p class="muted">{{ mission.address }} | {{ formatMoment(mission.createdAt, game.now) }}</p>
      </div>
      <div v-if="!game.simple || progress > 0 || mission.workEndsAt || shownOrgs.length" class="status" data-guide="mission-progress">
        <div v-if="progress > 0 || mission.workEndsAt" class="bar" role="progressbar" aria-label="Fortschritt" :aria-valuenow="Math.round(progress * 100)"><div :style="{ width: `${progress * 100}%` }" /></div>
        <p>
          <span v-if="mission.workEndsAt">Noch {{ formatDuration((new Date(mission.workEndsAt).getTime() - game.now) / 1000) }}<template v-if="mission.workSpeed > 1"> ({{ formatFactor(mission.workSpeed) }}-mal so schnell)</template></span>
          <span v-else-if="waitsForTransport(mission)">Es warten noch Personen</span>
          <span v-else-if="progress > 0">Abarbeitung unterbrochen</span>
          <span v-for="{ org, label } in shownOrgs" :key="org" class="staff" :class="[`org-${org}`, { none: !mission.personnelOnSite[org] }]" :title="`Kräfte vor Ort: ${label}`">
            {{ label }} <b>{{ mission.personnelOnSite[org] ?? 0 }}</b>
          </span>
        </p>
      </div>
    </template>

    <MissionNeeds :mission="mission" :chosen="chosen" :busy="busy" @suggest="chooseSuitable" />

    <div class="columns" :class="{ simple: game.simple }">
      <div>
        <MissionInfo v-if="game.simple" :mission="mission" :full="full" :shareable="shareable && !busy" @share="share" @refresh="loadTimes" @toggle-full="full = !full" />
        <template v-if="mission.persons.length">
          <h3>Patienten und Gefangene</h3>
          <PersonRows :mission="mission" all />
        </template>

        <h3 v-if="!game.simple || onSite.length">Fahrzeuge an der Einsatzstelle</h3>
        <MissionVehicles v-if="onSite.length" :mission-id="id" :vehicles="onSite" :busy="busy" :dismissable="mission.ownerId === game.me?.id && !mission.major" @recall="recall" />
        <p v-else-if="!game.simple" class="empty">Noch kein Fahrzeug vor Ort.</p>
        <p v-if="!game.simple || assigned.length > 1" class="all">
          <button class="btn" :disabled="busy || !assigned.length" @click="recall(assigned)">Alle eigenen Fahrzeuge rückalarmieren</button>
          <button v-if="!game.simple" class="btn" :disabled="busy || !ems.length" @click="recall(ems)">Eigenen Rettungsdienst rückalarmieren</button>
        </p>

        <h3 v-if="!game.simple || enroute.length">Fahrzeuge auf Anfahrt</h3>
        <MissionVehicles v-if="enroute.length" data-guide="mission-enroute" :mission-id="id" :vehicles="enroute" enroute :busy="busy" :dismissable="mission.ownerId === game.me?.id && !mission.major" @recall="recall" />
        <p v-else-if="!game.simple" class="empty">Kein Fahrzeug auf Anfahrt.</p>

        <template v-if="queued.length || queuedOthers.length">
          <h3>Weiteralarmiert</h3>
          <MissionVehicles v-if="queued.length" :mission-id="id" :vehicles="queued" queued :busy="busy" @recall="recall" />
          <p v-for="vehicle in queuedOthers" :key="vehicle.id" class="other">
            {{ vehicle.callsign }} <span class="muted">({{ game.vehicleType.get(vehicle.typeId)?.shortName }}) · {{ mission.helpers[vehicle.userId] ?? game.memberName(vehicle.userId) }}</span>
            <button v-if="mission.ownerId === game.me?.id && !mission.major" class="btn btn-small" :disabled="busy" @click="recall([vehicle])">Entlassen</button>
          </p>
        </template>

        <template v-if="game.me && (!game.simple || tooFar)">
          <DistanceFilter label="Maximale Entfernung der Bodenfahrzeuge, Luftfahrzeuge und THW kommen von überall" :options="DISTANCES" :model-value="game.me.settings.maxDistanceKm" @update:model-value="saveDistance({ maxDistanceKm: $event })" />
        </template>
      </div>

      <div>
        <MissionReports v-if="!game.simple || mission.reports.length" :key="mission.id" :mission="mission" />
        <MissionInfo v-if="!game.simple" :mission="mission" :full="full" :shareable="shareable && !busy" @share="share" @refresh="loadTimes" @toggle-full="full = !full" />

        <div class="free-head" data-guide="mission-free">
          <h3>{{ game.simple ? 'Wen schickst du hin?' : 'Freie Fahrzeuge' }}</h3>
          <template v-if="!game.simple">
          <button class="btn btn-small btn-alarm" :disabled="!selected.size || busy" @click="alarm()">Alarmieren</button>
          <button class="btn btn-small" :disabled="!selected.size || busy" aria-label="Alarmieren und zum nächsten Einsatz" title="Alarmieren und zum nächsten Einsatz" @click="alarm(true)"><UiIcon name="next" /></button>
          <button class="btn btn-small" :disabled="list.neighbour(id, -1) === undefined" aria-label="Vorheriger Einsatz" title="Vorheriger Einsatz" @click="show(list.neighbour(id, -1))"><UiIcon name="left" /></button>
          <button class="btn btn-small" :disabled="list.neighbour(id, 1) === undefined" aria-label="Nächster Einsatz" title="Nächster Einsatz" @click="show(list.neighbour(id, 1))"><UiIcon name="right" /></button>
          </template>
        </div>
        <AaoBar :disabled="busy" @choose="choosePreset" />
        <FreeVehicles v-model:immediate="immediate" :mission="mission" :candidates="candidates" :selected="selected" :times="times" :loading="loadingTimes" :failed="timesFailed" @toggle="toggle" />
      </div>
    </div>

    <template #footer>
      <button class="btn btn-alarm" data-guide="alarm-send" title="Enter" :disabled="!selected.size || busy" @click="alarm()">Alarmieren ({{ selected.size }})</button>
      <button v-if="several" class="btn" title="Alarmieren und zum nächsten offenen Einsatz (Leertaste)" aria-label="Alarmieren und zum nächsten offenen Einsatz" :disabled="!selected.size || busy" @click="alarm(true)"><UiIcon name="next" /></button>
      <button v-if="several" class="btn" title="Vorheriger Einsatz (Pfeil links)" aria-label="Vorheriger Einsatz" :disabled="list.neighbour(id, -1) === undefined" @click="show(list.neighbour(id, -1))"><UiIcon name="left" /></button>
      <button v-if="several" class="btn" title="Nächster Einsatz (Pfeil rechts)" aria-label="Nächster Einsatz" :disabled="list.neighbour(id, 1) === undefined" @click="show(list.neighbour(id, 1))"><UiIcon name="right" /></button>
      <button v-if="mission.major && !mission.global && game.can('MAJOR')" class="btn" :disabled="busy" @click="abortMajor">Großlage beenden</button>
      <button v-else-if="!mission.major && (!game.simple || game.alliance)" class="btn" :class="{ share: !game.simple }" :disabled="!shareable || busy" :title="game.alliance ? 'Der ganze Verbund kann dann mithelfen' : 'Dafür brauchst du einen Verbund'" @click="share">{{ mission.allianceId ? 'Freigegeben' : 'Freigeben' }}</button>
      <span v-if="!game.simple" class="keys muted">1–9: AAO-Vorlage · Enter: alarmieren · Leertaste: alarmieren + weiter · ←/→: Einsatz wechseln · Esc: schließen</span>
    </template>
  </BaseDialog>
</template>

<style scoped>
.other { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding: 4px 8px; }
.owner { flex: none; margin-top: 6px; }
.head { min-width: 0; }
.head h2 { font-size: 24px; overflow-wrap: anywhere; }
.head s { opacity: 0.6; }
.status { flex: 1; max-width: 560px; margin-left: auto; text-align: right; display: grid; gap: 6px; }
.status p { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 4px 6px; }
.bar { height: 16px; background: var(--track); border-radius: var(--radius); overflow: hidden; }
.bar div { height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.staff { padding: 1px 7px; border-radius: var(--radius); background: var(--org); color: #fff; font-size: 11px; }
.none { background: var(--surface-1); color: var(--text-muted); }
.columns { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; padding: 12px; }
.columns > div { min-width: 0; }
.simple { grid-template-columns: minmax(0, 2fr) minmax(0, 3fr); gap: 28px; padding: 18px; }
.simple .info { margin-top: 0; }
.simple h3 { font-size: 20px; }
h3 { margin: 14px 0 6px; font-size: 17px; }
.columns > div > h3:first-child { margin-top: 0; }
.all { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.free-head { display: flex; align-items: center; gap: 4px; margin: 14px 0 6px; }
.free-head h3 { margin: 0 auto 0 0; }
.keys { margin-left: auto; align-self: center; }
@media (max-width: 1100px) { .keys { display: none; } }
@media (max-width: 900px) {
  .columns { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  /* Lage und freie Fahrzeuge zuerst, sonst liegt das Alarmieren weit unten. */
  .columns:not(.simple) > div:last-child { order: -1; }
  .head { flex: 1; }
  .status { order: 1; flex: 1 0 100%; max-width: none; text-align: left; }
  .status p { justify-content: flex-start; }
}
@media (max-width: 480px) { .share { display: none; } }
</style>
