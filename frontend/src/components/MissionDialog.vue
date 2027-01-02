<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { playEffect } from '@/lib/sound'
import { api, viewedPlayer } from '@/lib/api'
import { isPrealerted } from '@/lib/prealert'
import { usePrealert } from '@/lib/usePrealert'
import { formatMoment } from '@/lib/format'
import { isMajor, SPECIAL_LABEL } from '@/lib/mission'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import { canFollow, lackText, needRows, suggest } from '@/lib/needs'
import { chooseVehicles, describePreset } from '@/lib/aao'
import { missionDesk, type MissionDesk } from '@/lib/deck'
import type { AaoPreset, PlayerSettings, TravelTime, Vehicle } from '@/lib/types'
import { airlineMeters, ALL, availability, DISTANCES, inRange, inReach, partnersOf, type Availability } from '@/lib/vehicles'
import { useMissionList } from '@/missionList'
import AaoBar, { type AaoPreview } from './AaoBar.vue'
import AlarmTray from './AlarmTray.vue'
import BaseDialog from './BaseDialog.vue'
import DistanceFilter from './DistanceFilter.vue'
import FreeVehicles from './FreeVehicles.vue'
import MissionFireWatch from './MissionFireWatch.vue'
import MissionInfo from './MissionInfo.vue'
import MissionNeeds from './MissionNeeds.vue'
import MissionOwner from './MissionOwner.vue'
import MissionStaging from './MissionStaging.vue'
import MissionBoardEntry from './MissionBoardEntry.vue'
import MissionRelief from './MissionRelief.vue'
import MissionReports from './MissionReports.vue'
import MissionTrack from './MissionTrack.vue'
import MissionVehicles from './MissionVehicles.vue'
import OrgIcon from './OrgIcon.vue'
import PersonRows from './PersonRows.vue'
import UiIcon from './UiIcon.vue'

/** Spezialkräfte erscheinen erst, wenn sie da sind, sonst wird die Zeile zu lang. */
const shownOrgs = computed(() => ORG_KEYS.map((org) => ({ org, label: ORGS[org].short })).filter((o, i) => (i < 3 && !game.simple) || mission.value?.personnelOnSite[o.org]))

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
/** Gilt nur für diesen Einsatz, beim nächsten ist das Blaulicht wieder an. */
const lights = ref(true)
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
/** Wechselt mit dem Einsatz und sobald ein Fahrzeug frei wird, losfährt oder ankommt oder sein Voralarm endet. */
const timesKey = computed(() => `${props.id}|${candidates.value.map((v) => `${v.id}:${v.version}${isPrealerted(v, game.now) ? '!' : ''}`).sort().join()}`)

let request = 0
/** Einsatz und Fahrweise der laufenden Abfrage, `again`: Danach ist noch einmal zu fragen. */
let running: string | undefined
let again = false
/** Vorlagen und Alarme, die noch auf die Fahrzeiten warten. So geht bei schnellem Tippen keine Taste verloren. */
let queue: (() => void)[] = []

function runQueue() {
  const waiting = queue
  queue = []
  if (waiting.length && timesFailed.value) game.toast('Ohne Fahrzeiten kann die Vorlage keine Fahrzeuge auswählen.', 'error')
  else waiting.forEach((action) => action())
}

/**
 * Kurze Pause, damit schnelles Blättern oder mehrere Statuswechsel nur eine Abfrage auslösen. Ändert sich nur ein Fahrzeug,
 * läuft die Abfrage zu Ende und danach eine weitere. Sonst käme bei einer großen Flotte nie ein Ergebnis an.
 */
async function loadTimes() {
  const key = `${props.id}|${lights.value}`
  if (running === key) {
    again = true
    return
  }
  const current = ++request
  running = key
  let pause = 150
  try {
    do {
      again = false
      loadingTimes.value = true
      await new Promise((resolve) => setTimeout(resolve, pause))
      if (current !== request) return
      again = false
      const result = candidates.value.length ? await game.attempt(() => api.travelTimes(props.id, lights.value)) : []
      if (current !== request) return
      timesFailed.value = !result
      if (result) times.value = new Map(result.map((t) => [t.vehicleId, t]))
      loadingTimes.value = false
      runQueue()
      pause = 600
    } while (again)
  } finally {
    if (current === request) running = undefined
  }
}
onUnmounted(() => request++)

watch(() => props.id, () => {
  selected.value = new Map()
  times.value = new Map()
  queue = []
  immediate.value = false
  lights.value = true
})
watch(lights, () => void loadTimes())
watch(timesKey, () => {
  selected.value = new Map([...selected.value].filter(([id, was]) => {
    const vehicle = game.vehicles.get(id)
    return vehicle && availability(vehicle, props.id) === was.state && vehicle.missionId === was.missionId
  }))
  void loadTimes()
}, { immediate: true })

/** Wählt Fahrzeuge aus. Fest gekoppelte kommen mit, solange sie frei sind, und lassen sich einzeln wieder abwählen. */
function add(wanted: Vehicle[]) {
  for (const vehicle of [...wanted, ...partnersOf(wanted, candidates.value, props.id)]) {
    const state = availability(vehicle, props.id)
    if (state && !selected.value.has(vehicle.id)) selected.value.set(vehicle.id, { state, missionId: vehicle.missionId })
  }
}
function toggle(vehicle: Vehicle) {
  if (!selected.value.delete(vehicle.id)) add([vehicle])
}

/** Was für diesen Einsatz schon eingeplant ist. */
const planned = computed(() => [...chosen.value, ...onSite.value, ...enroute.value, ...queued.value, ...queuedOthers.value])
const freeOnes = computed(() => candidates.value.filter((v) => game.me && !v.reserve && availability(v, props.id) === 'free' && !selected.value.has(v.id)
  && inRange(game.typeOf(v), times.value.get(v.id), game.me.settings)))
const pickFor = (preset: AaoPreset) => chooseVehicles(preset, freeOnes.value, times.value, game.typeOf, preset.fillUp ? planned.value : [])

function preview(preset: AaoPreset): AaoPreview | undefined {
  if (loadingTimes.value || timesFailed.value) return undefined
  const { vehicles: found, missing } = pickFor(preset)
  return {
    found: found.length,
    missing: missing.reduce((sum, i) => sum + i.count, 0),
    last: found.length ? Math.max(...found.map((v) => times.value.get(v.id)?.seconds ?? 0)) : undefined,
  }
}

/** Ergänzt die Auswahl um die nächsten freien Fahrzeuge. Ohne Auffüllen heißt zweimal ausgelöst doppelte Stärke. */
function choosePreset(preset: AaoPreset) {
  if (busy.value || !game.me) return
  if (loadingTimes.value) {
    queue.push(() => choosePreset(preset))
    return
  }
  const untouched = !selected.value.size
  const { vehicles: found, missing: short } = pickFor(preset)
  add(found)
  if (short.length) {
    game.toast(`${preset.name}, nicht verfügbar: ${describePreset(short, game.vehicleRoles, game.vehicleTypes, (id) => game.buildings.get(id)?.name)}`, 'error')
  } else if (!found.length) {
    game.toast(`${preset.name}: Dafür ist schon alles eingeplant.`)
  } else if (preset.direct && untouched) {
    // Fehlt etwas oder war schon etwas ausgewählt, entscheidet der Spieler selbst.
    void alarm()
  }
}

/**
 * Hakt die nächsten freien Fahrzeuge an, die das Fehlende mitbringen. Reichen sie nicht, kommen beschäftigte dazu, die nach ihrem
 * jetzigen Einsatz hierher fahren. Alarmieren muss der Spieler selbst.
 */
function chooseSuitable() {
  if (busy.value || !game.me || !mission.value) return
  if (loadingTimes.value) {
    queue.push(chooseSuitable)
    return
  }
  const { settings } = game.me
  // Ohne Fahrzeiten kommt jedes freie Fahrzeug infrage, nur nicht nach Entfernung geordnet.
  const seconds = (v: Vehicle) => times.value.get(v.id)?.seconds ?? 0
  const suitable = (state: Availability) => candidates.value.filter((v) => !v.reserve && availability(v, props.id) === state && (state === 'busy' || timesFailed.value || times.value.has(v.id) && inRange(game.typeOf(v), times.value.get(v.id), settings)))
  add(suggest(mission.value, chosen.value, suitable('free').sort((a, b) => seconds(a) - seconds(b) || a.id - b.id), game))
  const rest = () => needRows(mission.value!, chosen.value, game).filter((r) => r.missing > 0)
  let later = ''
  // Hat der Spieler selbst jemanden zum sofortigen Abziehen gewählt, kommt keiner dazu. Er würde seinen Einsatz auch verlassen.
  const pulling = immediate.value && [...selected.value.values()].some((choice) => choice.state === 'busy')
  if (rest().length && !pulling) {
    const { lat, lon } = mission.value
    const lastStop = (v: Vehicle) => game.missions.get(v.nextMissionIds.at(-1) ?? v.missionId!)
    // Zuerst, wer am wenigsten vor sich hat und am frühesten hier sein kann. Er fährt von seinem letzten Einsatz aus los.
    const ready = (v: Vehicle) => {
      const now = game.missions.get(v.missionId!)
      const work = now?.workEndsAt ? Math.max(0, Date.parse(now.workEndsAt) - game.now) : (now?.workRemainingMs ?? 0) / (now?.workSpeed || 1)
      return work / 1000 + airlineMeters(lastStop(v)!, { lat, lon }) / 15
    }
    // Auch die eigene Höchstentfernung zählt ab dem letzten Einsatz, die Straße ist etwa 1,3-mal so lang wie die Luftlinie.
    const reach = Math.min(roadLimit.value, settings.maxDistanceKm >= ALL ? Infinity : settings.maxDistanceKm / 1.3)
    const rank = new Map(suitable('busy').filter((v) => v.nextMissionIds.length < game.limits.followUps && canFollow(v, props.id, game.missions, game.vehicles)
      && inReach(game.typeOf(v), lastStop(v)!, { lat, lon }, reach)).map((v) => [v, ready(v)]))
    const more = suggest(mission.value, chosen.value, [...rank.keys()]
      .sort((a, b) => a.nextMissionIds.length - b.nextMissionIds.length || rank.get(a)! - rank.get(b)! || a.id - b.id), game)
    if (more.length) {
      immediate.value = false
      add(more)
      later = `Frei ist nicht genug. Nach dem jetzigen Einsatz ${more.length === 1 ? 'kommt' : 'kommen'} dazu: ${more.map((v) => `${game.typeOf(v)?.shortName} ${v.callsign}`).join(', ')}. `
    }
  }
  const open = lackText(rest().map((r) => ({ ...r.need, label: r.label, required: r.missing, present: 0 })))
  if (open) game.toast(later ? `${later}Weiter fehlt: ${open}` : `Das haben deine ${pulling ? 'freien Fahrzeuge' : 'Fahrzeuge gerade'} nicht: ${open}`, 'error')
  else if (later) game.toast(later)
}

function show(id: number | undefined) {
  if (id !== undefined) game.dialog = { kind: 'mission', id }
}

const { prealerting, ready: prealertable, prealert } = usePrealert()
async function alarm(goOn = false) {
  if (queue.length) {
    queue.push(() => void alarm(goOn))
    return
  }
  if (!selected.value.size || busy.value) return
  const id = props.id
  const bound = [...selected.value.values()].some((choice) => choice.state === 'busy')
  busy.value = true
  const asked = Date.now()
  const result = await game.attempt(() => api.alarm(id, [...selected.value.keys()],
    bound ? (immediate.value ? 'redirect' : 'followUp') : undefined, lights.value))
  busy.value = false
  if (!result) return
  if (result.alarmed.length) {
    game.expectLive(asked)
    if (game.sound) playEffect('alarm')
  }
  if (result.rejected.length) {
    game.toast(`${result.rejected.length} Fahrzeug(e) waren nicht mehr verfügbar.`, 'error')
  }
  // Inzwischen kann ein anderer Einsatz offen oder das Fenster geschlossen sein.
  if (game.dialog?.kind !== 'mission' || game.dialog.id !== id) return
  selected.value = new Map()
  if (!(result.alarmed.length + result.queued.length)) return
  if (!goOn) {
    if (game.closeAfterAlarm) emit('close')
    return
  }
  const next = list.nextOpen(id)
  if (next === undefined) {
    game.toast('Kein weiterer offener Einsatz.')
    emit('close')
  } else {
    show(next)
  }
}

const desk: MissionDesk = {
  get selected() { return selected.value.size },
  get missing() { return mission.value ? needRows(mission.value, chosen.value, game).reduce((sum, r) => sum + Math.max(0, r.missing), 0) : 0 },
  suitable: chooseSuitable,
  preset(id) {
    const preset = game.aao.find((p) => p.id === id)
    if (preset) choosePreset(preset)
    else game.toast('Diese AAO-Vorlage gibt es nicht mehr.', 'error')
  },
  alarm(next) {
    if (excluded.value) return
    if (!selected.value.size && !queue.length) game.toast('Wähle zuerst Fahrzeuge aus.')
    else void alarm(next)
  },
  share() {
    if (shareable.value) void share()
    else game.toast(mission.value?.allianceId ? 'Dieser Einsatz ist schon freigegeben.' : 'Diesen Einsatz kannst du nicht freigeben.')
  },
  recall() {
    if (assigned.value.length > 1 && !mission.value?.call && !busy.value) void recallSurplus()
    else game.toast('Hier gibt es niemanden zum Heimschicken.')
  },
}
onMounted(() => (missionDesk.value = desk))
onUnmounted(() => missionDesk.value === desk && (missionDesk.value = undefined))

const excluded = computed(() => !!mission.value?.global && !!game.me?.social)
const shareable = computed(() =>
  !!game.alliance && !!mission.value && !mission.value.allianceId && mission.value.ownerId === game.me?.id
  && mission.value.special !== 'TEST' && mission.value.special !== 'EXERCISE')

async function share() {
  if (!shareable.value || busy.value) return
  busy.value = true
  await game.attempt(() => api.share(props.id))
  busy.value = false
}

const withdrawable = computed(() => !!mission.value?.allianceId && !mission.value.major && mission.value.ownerId === game.me?.id)

async function unshare() {
  if (!mission.value) return
  const helped = [...game.vehiclesAt(mission.value), ...mission.value.queued].some((v) => v.userId !== game.me?.id)
  if (helped && !confirm('Einsatz wieder privat stellen? Fahrzeuge anderer Mitglieder rücken dann ein.')) return
  busy.value = true
  await game.attempt(() => api.unshare(props.id))
  busy.value = false
}

async function abortMajor() {
  if (!confirm(`${mission.value && isMajor(mission.value) ? 'Großlage' : 'Einsatz'} beenden? Alle Fahrzeuge rücken ein, niemand bekommt eine Vergütung.`)) return
  busy.value = true
  await game.attempt(() => api.abortMajor(props.id))
  busy.value = false
}

async function recall(chosen: { id: number }[]) {
  busy.value = true
  await game.attempt(() => api.recall(props.id, chosen.map((v) => v.id)))
  busy.value = false
}

async function recallSurplus() {
  busy.value = true
  const result = await game.attempt(() => api.recallSurplus(props.id))
  busy.value = false
  if (result) game.toast(result.vehicles ? `${result.vehicles} ${result.vehicles === 1 ? 'Fahrzeug rückt' : 'Fahrzeuge rücken'} ein.` : 'Hier wird jedes deiner Fahrzeuge gebraucht.')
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
  } else if (event.key === '0') {
    if (!event.repeat) chooseSuitable()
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
watch([busy, () => props.id, () => selected.value.size], async () => {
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
        <h2><s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s> {{ mission.keyword }} <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span> <span v-if="mission.dispatcher" class="special" :title="`Alarmiert von ${mission.dispatcher}, dafür gibt es nur einen Teil der Credits`">Automatisch</span></h2>
        <p class="muted">{{ mission.address }} | {{ formatMoment(mission.createdAt, game.now) }}</p>
      </div>
    </template>

    <div class="desk" :class="{ simple: game.simple }">
      <MissionTrack class="track" :mission="mission" />

      <div class="situation">
        <MissionInfo class="info" :mission="mission" :full="full" :shareable="shareable && !busy" @share="share" @refresh="loadTimes" @toggle-full="full = !full" />
        <MissionNeeds class="needs" :mission="mission" :chosen="chosen" :busy="busy" @suggest="chooseSuitable" />
        <MissionFireWatch v-if="mission.fireWatch && mission.ownerId === game.me?.id && !viewedPlayer" :mission="mission" />
        <p v-if="excluded" class="excluded" role="status">Social-Media-Accounts nehmen nicht an globalen Einsätzen teil. Du kannst die Lage ansehen, aber keine Fahrzeuge schicken.</p>
        <MissionBoardEntry v-if="!excluded && !viewedPlayer" :mission="mission" />
        <MissionStaging v-if="isMajor(mission) && !excluded" :mission="mission" />
        <MissionRelief v-if="!excluded && !viewedPlayer && (mission.guard || mission.major)" :key="mission.id" :mission="mission" />
      </div>

      <section class="fleet">
        <h3 data-guide="mission-free">{{ game.simple ? 'Wen schickst du hin?' : 'Freie Fahrzeuge' }}</h3>
        <AaoBar :mission="mission" :chosen="chosen" :disabled="busy" :preview="preview" @choose="choosePreset" />
        <FreeVehicles v-model:immediate="immediate" :mission="mission" :candidates="candidates" :selected="selected" :times="times" :loading="loadingTimes" :failed="timesFailed" @toggle="toggle" />
        <DistanceFilter v-if="game.me && (!game.simple || tooFar)" label="Maximale Entfernung der Bodenfahrzeuge, Luftfahrzeuge, THW, Bundeswehr und Kampfmittelräumdienst kommen von überall" :options="DISTANCES" :model-value="game.me.settings.maxDistanceKm" @update:model-value="saveDistance({ maxDistanceKm: $event })" />
      </section>

      <section v-if="!game.simple || involved.length || queued.length || queuedOthers.length || mission.persons.length || mission.reports.length" class="scene">
        <h3>Einsatzstelle</h3>
        <p v-if="shownOrgs.length" class="crews">
          <span v-for="{ org, label } in shownOrgs" :key="org" :class="{ none: !mission.personnelOnSite[org] }" :title="`Kräfte vor Ort: ${label}`"><b>{{ mission.personnelOnSite[org] ?? 0 }}</b> {{ label }}</span>
        </p>

        <template v-if="mission.persons.length">
          <h4>Patienten und Gefangene</h4>
          <PersonRows :mission="mission" all />
        </template>

        <h4 v-if="!game.simple || onSite.length">Vor Ort <b>{{ onSite.length }}</b></h4>
        <MissionVehicles v-if="onSite.length" :mission-id="id" :vehicles="onSite" :busy="busy" :dismissable="mission.ownerId === game.me?.id && !mission.major" @recall="recall" />
        <p v-else-if="!game.simple" class="muted">Noch kein Fahrzeug vor Ort.</p>

        <template v-if="mission.containers.length">
          <h4>Abgesetzte Abrollbehälter <b>{{ mission.containers.length }}</b></h4>
          <p v-for="container in mission.containers" :key="container.id" class="other">
            {{ game.equipmentType.get(container.typeId)?.name }} <span v-if="container.userId !== game.me?.id" class="muted">{{ mission.helpers[container.userId] ?? game.memberName(container.userId) }}</span>
            <span v-else-if="game.containers.get(container.id)?.fetchedBy" class="muted">wird abgeholt</span>
            <button v-if="game.containers.has(container.id)" class="btn btn-small" @click="game.dialog = { kind: 'container', id: container.id }">{{ game.containers.get(container.id)?.fetchedBy ? 'Details' : 'Abholen' }}</button>
          </p>
        </template>

        <h4 v-if="!game.simple || enroute.length">Auf Anfahrt <b>{{ enroute.length }}</b></h4>
        <MissionVehicles v-if="enroute.length" data-guide="mission-enroute" :mission-id="id" :vehicles="enroute" enroute :busy="busy" :dismissable="mission.ownerId === game.me?.id && !mission.major" @recall="recall" />
        <p v-else-if="!game.simple" class="muted">Kein Fahrzeug auf Anfahrt.</p>

        <template v-if="queued.length || queuedOthers.length">
          <h4>Weiteralarmiert <b>{{ queued.length + queuedOthers.length }}</b></h4>
          <MissionVehicles v-if="queued.length" :mission-id="id" :vehicles="queued" queued :busy="busy" @recall="recall" />
          <p v-for="vehicle in queuedOthers" :key="vehicle.id" class="other">
            {{ vehicle.callsign }} <span class="muted">({{ game.vehicleType.get(vehicle.typeId)?.shortName }}) · {{ mission.helpers[vehicle.userId] ?? game.memberName(vehicle.userId) }}</span>
            <button v-if="mission.ownerId === game.me?.id && !mission.major" class="btn btn-small" :disabled="busy" @click="recall([vehicle])">Entlassen</button>
          </p>
        </template>

        <p v-if="!game.simple || assigned.length > 1" class="all">
          <button class="btn btn-small" title="Schickt alle eigenen Fahrzeuge heim, ohne die nichts fehlt" :disabled="busy || assigned.length < 2 || !!mission.call" @click="recallSurplus">Nicht benötigte heimschicken</button>
          <button class="btn btn-small" :disabled="busy || !assigned.length" @click="recall(assigned)">Alle eigenen Fahrzeuge rückalarmieren</button>
          <button v-if="!game.simple" class="btn btn-small" :disabled="busy || !ems.length" @click="recall(ems)">Eigenen Rettungsdienst rückalarmieren</button>
        </p>

        <MissionReports v-if="!game.simple || mission.reports.length" :key="mission.id" class="reports" :mission="mission" />
      </section>
    </div>

    <template #footer>
      <AlarmTray v-if="chosen.length" :immediate="immediate" :vehicles="chosen" :times="times" @remove="toggle" @clear="selected = new Map()" />
      <button class="btn btn-alarm" data-guide="alarm-send" title="Enter" :disabled="!selected.size || busy || excluded" @click="alarm()">Alarmieren ({{ selected.size }})</button>
      <button v-if="game.limits.prealertMinutes" class="btn" :title="`Die ausgewählten Besatzungen machen sich fertig und warten höchstens ${game.limits.prealertMinutes} Minuten am Fahrzeug. Beim Alarm fahren sie sofort los.`" :disabled="prealerting || busy || !prealertable(chosen).length" @click="prealert(prealertable(chosen))">Voralarmieren<template v-if="chosen.length"> ({{ prealertable(chosen).length }})</template></button>
      <button v-if="several" class="btn" title="Alarmieren und zum nächsten offenen Einsatz (Leertaste)" :disabled="!selected.size || busy || excluded" @click="alarm(true)"><UiIcon name="next" /> Alarmieren und nächster</button>
      <label class="stay" title="Ohne Blaulicht fahren sie wie der übrige Verkehr"><input v-model="lights" type="checkbox" /> Blaulicht</label>
      <label class="stay"><input type="checkbox" :checked="game.closeAfterAlarm" @change="game.toggleCloseAfterAlarm" /> Danach schließen</label>
      <button v-if="several" class="btn" title="Vorheriger Einsatz (Pfeil links)" aria-label="Vorheriger Einsatz" :disabled="list.neighbour(id, -1) === undefined" @click="show(list.neighbour(id, -1))"><UiIcon name="left" /></button>
      <button v-if="several" class="btn" title="Nächster Einsatz (Pfeil rechts)" aria-label="Nächster Einsatz" :disabled="list.neighbour(id, 1) === undefined" @click="show(list.neighbour(id, 1))"><UiIcon name="right" /></button>
      <button v-if="mission.major && !mission.global && game.can(isMajor(mission) ? 'MAJOR' : 'EVENTS')" class="btn" :disabled="busy" @click="abortMajor">{{ isMajor(mission) ? 'Großlage' : 'Einsatz' }} beenden</button>
      <button v-else-if="withdrawable" class="btn" :class="{ share: !game.simple }" :disabled="busy" title="Nur noch du siehst den Einsatz, Fahrzeuge anderer rücken ein" @click="unshare">Wieder privat stellen</button>
      <button v-else-if="!mission.major && (!game.simple || game.alliance)" class="btn" :class="{ share: !game.simple }" :disabled="!shareable || busy" :title="game.alliance ? 'Der ganze Verbund kann dann mithelfen' : 'Dafür brauchst du einen Verbund'" @click="share">{{ mission.allianceId ? 'Freigegeben' : 'Freigeben' }}</button>
      <span v-if="!game.simple" class="keys muted">1–9: AAO-Vorlage · 0: Passende auswählen · Enter: alarmieren · Leertaste: alarmieren + weiter · ←/→: Einsatz wechseln · Esc: schließen</span>
    </template>
  </BaseDialog>
</template>

<style scoped>
.owner { flex: none; margin-top: 6px; }
.head { min-width: 0; }
.head h2 { font-size: 26px; line-height: 1.15; overflow-wrap: anywhere; }
.head s { opacity: 0.6; }
/* Leitpult: Lage, Fahrzeuge und Einsatzstelle nebeneinander, jeder Teil rollt für sich. */
.desk { display: grid; grid-template: auto minmax(0, 1fr) / minmax(260px, 3fr) minmax(420px, 6fr) minmax(300px, 4fr); height: 100%; }
.track { grid-column: 1 / -1; }
.situation, .fleet, .scene { min-width: 0; padding: 14px 16px 20px; overflow-y: auto; }
.situation, .scene { background: var(--surface-1); }
.fleet { background: var(--brand-black); }
.situation { display: grid; gap: 22px; align-content: start; }
h3 { margin-bottom: 8px; font-size: 20px; }
h4 { margin: 16px 0 6px; color: #fff; font: 600 16px/1.2 var(--font-head); }
h4 b { margin-left: 4px; color: var(--text-muted); }
.crews { display: flex; flex-wrap: wrap; gap: 4px 16px; }
.crews b { color: #fff; font: 700 20px/1 var(--font-head); }
.crews .none { color: var(--text-muted); }
.crews .none b { color: inherit; }
.other { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding: 4px 8px; }
.all { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 12px; }
.reports { margin-top: 22px; }
.stay { display: flex; align-items: center; gap: 6px; }
.keys { margin-left: auto; align-self: center; }
.simple { grid-template: auto auto 1fr / minmax(0, 2fr) minmax(0, 3fr); height: auto; }
.simple .situation { grid-row: 2; }
.simple .scene { grid-area: 3 / 1; }
.simple .fleet { grid-row: 2 / span 2; grid-column: 2; }
.simple .situation, .simple .fleet, .simple .scene { overflow: visible; }
@media (max-width: 1350px) { .keys { display: none; } }
/* Zwei Spalten: links die Lage und die Einsatzstelle, rechts die Fahrzeuge. */
@media (min-width: 901px) and (max-width: 1199px) {
  .desk:not(.simple) { grid-template: auto auto 1fr / minmax(0, 2fr) minmax(0, 3fr); height: auto; }
  .desk:not(.simple) > .scene { grid-area: 3 / 1; }
  .desk:not(.simple) > .fleet { grid-row: 2 / span 2; grid-column: 2; }
  .desk > * { overflow: visible; }
}
@media (max-width: 900px) {
  /* Zuerst Bedarf und Fahrzeuge, sonst liegt das Alarmieren weit unten. */
  .desk, .desk.simple { display: flex; flex-direction: column; height: auto; }
  .desk > * { flex: none; overflow: visible; }
  .needs { order: -1; }
  .situation, .fleet, .scene { padding: 12px; }
  .head { flex: 1; }
}
@media (max-width: 480px) { .share { display: none; } }
.excluded { margin: 0; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--brand-red); }
</style>
