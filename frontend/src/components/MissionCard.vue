<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { isRinging, isUnanswered } from '@/lib/call'
import { PHASE_LABEL, phaseOf, progressOf, SPECIAL_LABEL, waitsForTransport } from '@/lib/mission'
import { lacking, lackText } from '@/lib/needs'
import type { Mission } from '@/lib/types'
import { useMissionBoards } from '@/lists'
import { useMissionList } from '@/missionList'
import MissionOwner from './MissionOwner.vue'
import OrgIcon from './OrgIcon.vue'
import PersonRows from './PersonRows.vue'
import UiIcon from './UiIcon.vue'

const props = defineProps<{ mission: Mission }>()
const game = useGame()
const list = useMissionList()
const boards = useMissionBoards()
/** Offene Aufgaben auf der Lagetafel, an denen ich mitarbeiten kann. */
const board = computed(() => (boards.available && !game.me?.social ? boards.byMission.get(props.mission.id) : undefined))
const hidden = computed(() => list.hidden.has(props.mission.id))
const phase = computed(() => phaseOf(props.mission))
const ringing = computed(() => isRinging(props.mission))
/** Was auch mit den anfahrenden Fahrzeugen noch fehlt. */
const missing = computed(() => lackText(lacking(props.mission)))
const urgent = computed(() => phase.value === 'open' || phase.value === 'short')
const label = computed(() => {
  if (ringing.value) return 'Notruf'
  if (waitsForTransport(props.mission) && phase.value === 'working') return 'Arbeit fertig'
  if (phase.value === 'enroute' && !props.mission.vehiclesEnroute) return 'Vorgemerkt'
  return PHASE_LABEL[phase.value]
})
const progress = computed(() => progressOf(props.mission, game.now))
const first = computed(() => (props.mission.workEndsAt || !props.mission.vehiclesEnroute ? undefined
  : game.vehiclesAt(props.mission).filter((v) => v.status === 3 && v.departAt && v.arriveAt).sort((a, b) => a.arriveAt!.localeCompare(b.arriveAt!))[0]))
/** Wie weit das erste Fahrzeug auf seinem Weg ist, 0 bis 1. */
const drive = computed(() => {
  if (!first.value) return undefined
  const [from, to] = [new Date(first.value.departAt!).getTime(), new Date(first.value.arriveAt!).getTime()]
  return { share: Math.min(1, Math.max(0, (game.now - from) / Math.max(1, to - from))), left: Math.max(0, (to - game.now) / 1000), org: game.typeOf(first.value)?.org ?? 'fire' }
})
/** Woran man Einsätze erkennt, bei denen der Verbund oder alle mithelfen. Eigene ohne Freigabe bleiben schlicht. */
const tag = computed(() => {
  const { global, major, special, allianceId, ownerId, ownerName } = props.mission
  if (global) return { kind: 'foreign', text: 'Für alle Spieler' }
  if (major) return { kind: 'foreign', text: special === 'ALLIANCE_EVENT' ? 'Für den ganzen Verbund' : 'Großlage des Verbunds' }
  if (ownerId !== game.me?.id) return { kind: 'foreign', text: `Verbund: ${ownerName}` }
  return allianceId ? { kind: 'given', text: 'Von dir freigegeben' } : undefined
})
const interrupted = computed(() => progress.value > 0 && progress.value < 1 && !props.mission.workEndsAt)
</script>

<template>
  <article class="card" :class="[`phase-${phase}`, tag?.kind, { ringing }]">
    <p v-if="tag" class="tag"><MissionOwner :mission="mission" :size="14" /><span>{{ tag.text }}</span></p>
    <header>
      <span class="org"><OrgIcon :org="mission.org" :size="22" /></span>
      <button class="link title" title="Auf der Karte zeigen" @click="game.focusOn(mission.lat, mission.lon)">
        <s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s>
        <strong>{{ mission.keyword }}</strong>
        <span v-if="mission.address" class="address">{{ mission.address }}</span>
      </button>
      <button v-if="hidden || !ringing && !game.me?.settings.tutorial" class="btn btn-small hide" :title="hidden ? 'Wieder in der Einsatzliste zeigen' : 'Aus der Einsatzliste ausblenden'" :aria-label="`${hidden ? 'Einblenden' : 'Ausblenden'}: ${mission.keyword}, ${mission.address}`" @click="list.toggleHidden(mission.id)"><UiIcon :name="hidden ? 'show' : 'hide'" /></button>
      <button class="btn alarm" :class="{ 'btn-alarm': urgent }" data-guide="mission-open" :aria-label="ringing ? (isUnanswered(mission) ? 'Notruf öffnen' : 'Notrufabfrage fortsetzen') : `${phase === 'open' ? 'Alarm' : phase === 'short' ? 'Nachalarmieren' : 'Ansehen'}: ${mission.keyword}, ${mission.address}`" @click="game.dialog = { kind: 'mission', id: mission.id }">
        {{ ringing ? 'Notruf' : phase === 'open' ? 'Alarm' : phase === 'short' ? 'Nachalarmieren' : 'Ansehen' }}
      </button>
    </header>
    <div class="state">
      <span class="phase">{{ label }}<template v-if="drive">, {{ formatDuration(drive.left) }}</template></span>
      <MissionOwner v-if="!tag" :mission="mission" />
      <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span>
      <span v-if="mission.dispatcher" class="special" :title="`Alarmiert von ${mission.dispatcher}, dafür gibt es nur einen Teil der Credits`">Automatisch</span>
      <p v-if="ringing" class="interrupted">{{ isUnanswered(mission) ? 'Es klingelt …' : `„${mission.description}“` }}</p>
      <div v-else-if="drive" class="road" role="img" :aria-label="`Erstes Fahrzeug in ${formatDuration(drive.left)} da`">
        <span class="ride" :style="{ transform: `translateX(${drive.share * 100}%)` }"><svg :class="`org-${drive.org}`" viewBox="0 0 40 20" width="40" height="20" aria-hidden="true">
          <path class="body" d="M2 4.5h23.5V6H31q1.6 0 2.5 1.3l3.8 5.2q.7 1 .7 2.2V16H2z" /><path class="stripe" d="M2 11.6h23.5v1.7H2z" />
          <path class="glass" d="M27.5 7.8h3.3l3.3 4.4h-6.6z" /><path class="lamp" d="M26.5 3.2q0-1.2 1.2-1.2h2.6q1.2 0 1.2 1.2V6h-5z" />
          <circle cx="9" cy="16" r="3" /><circle cx="31" cy="16" r="3" />
        </svg></span>
      </div>
      <div v-else-if="phase === 'working' || progress > 0" class="bar" :class="{ busy: mission.workEndsAt }" role="progressbar" :aria-valuenow="Math.round(progress * 100)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt">
        <div :style="{ transform: `translateX(${(progress - 1) * 100}%)` }" />
      </div>
    </div>
    <p v-if="interrupted" class="interrupted">Abarbeitung unterbrochen</p>
    <p v-if="waitsForTransport(mission) && phase !== 'short'" class="interrupted">Die Personen werden noch versorgt oder abtransportiert</p>
    <p v-if="missing" class="missing"><b>{{ phase === 'open' ? 'Gebraucht:' : 'Es fehlen noch:' }}</b> {{ missing }}</p>
    <p v-if="board && mission.vehiclesOnSite" class="board">
      <button class="btn btn-small" @click="game.dialog = { kind: 'missionBoard', id: mission.id }">Lagetafel<b v-if="board.tasks">{{ board.tasks }} {{ board.tasks === 1 ? 'Aufgabe' : 'Aufgaben' }}</b></button>
      <span v-if="board.rate < 1" class="muted">Abschnitte zu {{ Math.round(board.rate * 100) }} % besetzt</span>
    </p>
    <p v-if="game.noteOf('MISSION', mission.id)" class="interrupted">Notiz: {{ game.noteOf('MISSION', mission.id) }}</p>
    <PersonRows :mission="mission" />
  </article>
</template>

<style scoped>
/* Was gerade nicht zu sehen ist, zeichnet und bewegt der Browser nicht. */
.card { content-visibility: auto; contain-intrinsic-size: auto 190px; display: grid; gap: 8px; padding: 11px 12px 12px; border-bottom: 1px solid var(--line); }
.card:hover { background: var(--surface-2); }
/* Hell statt farbig, denn die Farben sagen schon, wie es um den Einsatz steht. */
.foreign, .given { box-shadow: inset 4px 0 0 var(--shared); padding-left: 16px; }
.foreign { --shared: #eae8e4; background: var(--surface-2); }
.foreign:hover { background: var(--surface-3); }
.given { --shared: #7d7a75; }
.tag { display: flex; align-items: center; gap: 6px; justify-self: start; max-width: 100%; margin: 0; padding: 2px 9px 2px 6px; border: 1px solid var(--shared); border-radius: var(--radius); font-size: 13px; font-weight: 600; }
.tag span:last-child { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.foreign .tag { background: var(--shared); color: #1c1c1d; }
.ringing, .ringing:hover { background: color-mix(in srgb, var(--brand-red) 16%, var(--surface-2)); }
header { display: flex; gap: 10px; align-items: flex-start; }
/* Die Farbe des Kastens sagt, wie es um den Einsatz steht. */
.org { flex: none; }
.org :deep(.icon) { padding: 7px; background: var(--phase); color: var(--phase-text); transition: background-color 0.3s; }
.phase-open .org :deep(.icon) { animation: wait 1.6s ease-in-out infinite; }
@keyframes wait { 50% { opacity: 0.65; } }
.title { flex: 1; min-width: 0; color: var(--text); overflow-wrap: anywhere; }
.title strong { color: #fff; font: 700 18px/1.2 var(--font-head); }
.title s { margin-right: 6px; color: var(--text-muted); }
.address { display: block; color: var(--text-muted); font-size: 13px; }
.alarm, .hide { flex: none; }
.hide { padding-block: 8px; color: var(--text-muted); }
.hide:hover { color: #fff; }
.state { display: flex; align-items: center; gap: 8px; min-width: 0; color: var(--text-muted); }
.state p { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.phase { flex: none; color: var(--text); font-weight: 600; font-variant-numeric: tabular-nums; }
.bar { flex: 1; height: 8px; background: var(--track); overflow: hidden; }
.bar div { height: 100%; background: var(--mission-working); transition: transform 0.5s linear; }
.bar div { position: relative; overflow: hidden; }
.bar.busy div::after { content: ''; position: absolute; inset: 0 0 0 -20px; background: repeating-linear-gradient(90deg, transparent 0 10px, rgb(255 255 255 / 16%) 10px 20px); transform: skewX(-35deg); animation: work 0.9s linear infinite; }
@keyframes work { from { transform: translateX(0) skewX(-35deg); } to { transform: translateX(20px) skewX(-35deg); } }
.road { position: relative; flex: 1; min-width: 56px; height: 22px; border-bottom: 2px solid var(--border); }
.road::after { content: ''; position: absolute; right: 0; bottom: 0; width: 3px; height: 12px; background: var(--brand-red); }
/* Verschoben statt mit left bewegt, sonst rechnet der Browser bei jedem Bild die ganze Liste neu. */
.ride { position: absolute; inset: 0 46px 0 0; transition: transform 0.6s linear; }
.road svg { position: absolute; bottom: 0; left: 0; }
.road .body { fill: var(--org); }
.road .stripe { fill: #fff; opacity: 0.85; }
.road .glass { fill: #17212b; }
.road circle { fill: #111; stroke: #cfcdc8; stroke-width: 1.4; }
.lamp { fill: #6ab7ff; animation: flash 0.7s steps(1) infinite; }
@keyframes flash { 50% { fill: #2f5d8c; } }
.interrupted { color: var(--text-muted); }
.board { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 10px; margin: 0; }
.board b { margin-left: 7px; padding: 0 6px; background: var(--brand-red); color: #fff; }
.missing { margin: 0; padding: 5px 9px; border-left: 3px solid var(--phase); background: var(--surface-3); overflow-wrap: anywhere; }
/* Zweites Zeichen neben der Farbe. */
.org { position: relative; }
.phase-short .org::after { content: '!'; position: absolute; top: -6px; right: -6px; width: 17px; height: 17px; border-radius: 50%; background: #fff; color: #111; font: 800 13px/17px var(--font-body); text-align: center; }
</style>
