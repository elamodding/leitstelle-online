<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { isRinging, isUnanswered } from '@/lib/call'
import { SPECIAL_LABEL, missingLines, phaseOf, progressOf, waitsForTransport } from '@/lib/mission'
import type { Mission } from '@/lib/types'
import MissionOwner from './MissionOwner.vue'
import OrgIcon from './OrgIcon.vue'
import PersonRows from './PersonRows.vue'

const props = defineProps<{ mission: Mission }>()
const game = useGame()
const PHASE_LABEL = { open: 'Wartet', enroute: 'Anfahrt', working: 'In Arbeit' }
const phase = computed(() => phaseOf(props.mission))
const ringing = computed(() => isRinging(props.mission))
const missing = computed(() => missingLines(props.mission.requirements))
/** Vor Ort fehlt noch etwas, mit den anfahrenden Fahrzeugen reicht es aber. */
const covered = computed(() => props.mission.withEnroute.every((r) => r.present >= r.required))
const progress = computed(() => progressOf(props.mission, game.now))
/** Wie weit das erste Fahrzeug auf seinem Weg ist, 0 bis 1. */
const drive = computed(() => {
  if (phase.value !== 'enroute') return undefined
  const first = game.vehiclesAt(props.mission).filter((v) => v.status === 3 && v.departAt && v.arriveAt)
    .sort((a, b) => a.arriveAt!.localeCompare(b.arriveAt!))[0]
  if (!first) return undefined
  const [from, to] = [new Date(first.departAt!).getTime(), new Date(first.arriveAt!).getTime()]
  return { share: Math.min(1, Math.max(0, (game.now - from) / Math.max(1, to - from))), left: Math.max(0, (to - game.now) / 1000), org: game.typeOf(first)?.org ?? 'fire' }
})
const interrupted = computed(() => progress.value > 0 && progress.value < 1 && !props.mission.workEndsAt)
</script>

<template>
  <article class="card" :class="[`phase-${phase}`, { ringing }]">
    <header>
      <span class="org"><OrgIcon :org="mission.org" :size="22" /></span>
      <button class="link title" title="Auf der Karte zeigen" @click="game.focusOn(mission.lat, mission.lon)">
        <s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s>
        <strong>{{ mission.keyword }}</strong>
        <span v-if="mission.address" class="address">{{ mission.address }}</span>
      </button>
      <button class="btn alarm" :class="{ 'btn-alarm': phase === 'open' }" data-guide="mission-open" :aria-label="ringing ? (isUnanswered(mission) ? 'Notruf öffnen' : 'Notrufabfrage fortsetzen') : `Alarm: ${mission.keyword}, ${mission.address}`" @click="game.dialog = { kind: 'mission', id: mission.id }">
        {{ ringing ? 'Notruf' : 'Alarm' }}
      </button>
    </header>
    <div class="state">
      <span class="phase">{{ PHASE_LABEL[phase] }}<template v-if="drive">, {{ formatDuration(drive.left) }}</template></span>
      <MissionOwner :mission="mission" />
      <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span>
      <span v-if="mission.dispatcher" class="special" :title="`Alarmiert von ${mission.dispatcher}, dafür gibt es ${Math.round(game.limits.dispatchCredits * 100)} % der Credits`">Automatisch</span>
      <p v-if="ringing" class="interrupted">{{ isUnanswered(mission) ? 'Es klingelt …' : `„${mission.description}“` }}</p>
      <div v-else-if="drive" class="road" role="img" :aria-label="`Erstes Fahrzeug in ${formatDuration(drive.left)} da`">
        <svg :class="`org-${drive.org}`" :style="{ left: `calc(${drive.share} * (100% - 26px))` }" viewBox="0 0 26 14" width="26" height="14" aria-hidden="true"><path class="body" d="M0 2h17v9H0zM18 4h4l4 4v3h-8z" /><path class="lamp" d="M18 1h4v2h-4z" /><circle cx="5" cy="11.5" r="2.2" /><circle cx="20.5" cy="11.5" r="2.2" /></svg>
      </div>
      <div v-else-if="phase !== 'open' || progress > 0" class="bar" :class="{ busy: mission.workEndsAt }" role="progressbar" :aria-valuenow="Math.round(progress * 100)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt">
        <div :style="{ width: `${progress * 100}%` }" />
      </div>
    </div>
    <p v-if="interrupted" class="interrupted">Abarbeitung unterbrochen</p>
    <p v-if="waitsForTransport(mission)" class="interrupted">Arbeit beendet, es warten noch Personen</p>
    <template v-if="missing.length">
      <p v-if="covered" class="box covered">{{ phase === 'open' ? 'Alle nötigen Kräfte sind vorgemerkt' : 'Alle nötigen Kräfte unterwegs' }}</p>
      <ul v-else class="box missing">
        <li v-for="line in missing" :key="line">{{ line }}</li>
      </ul>
    </template>
    <PersonRows :mission="mission" />
  </article>
</template>

<style scoped>
.card { display: grid; gap: 8px; padding: 11px 12px 12px; border-bottom: 1px solid var(--line); }
.card:hover { background: var(--surface-2); }
.ringing { background: color-mix(in srgb, var(--brand-red) 16%, var(--surface-2)); }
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
.alarm { flex: none; }
.state { display: flex; align-items: center; gap: 8px; min-width: 0; color: var(--text-muted); }
.state p { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.phase { flex: none; color: var(--text); font-weight: 600; font-variant-numeric: tabular-nums; }
.bar { flex: 1; height: 8px; background: var(--track); overflow: hidden; }
.bar div { height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.bar div { position: relative; overflow: hidden; }
.bar.busy div::after { content: ''; position: absolute; inset: 0 0 0 -20px; background: repeating-linear-gradient(90deg, transparent 0 10px, rgb(255 255 255 / 16%) 10px 20px); transform: skewX(-35deg); animation: work 0.9s linear infinite; }
@keyframes work { from { transform: translateX(0) skewX(-35deg); } to { transform: translateX(20px) skewX(-35deg); } }
.road { position: relative; flex: 1; height: 16px; border-bottom: 2px solid var(--border); }
.road::after { content: ''; position: absolute; right: 0; bottom: 0; width: 3px; height: 12px; background: var(--brand-red); }
.road svg { position: absolute; bottom: 0; transition: left 0.6s linear; }
.road .body { fill: var(--org); }
.road circle { fill: #000; stroke: #ddd; stroke-width: 0.8; }
.lamp { fill: #6ab7ff; animation: flash 0.7s steps(1) infinite; }
@keyframes flash { 50% { opacity: 0.15; } }
.interrupted { color: var(--text-muted); }
.box { margin: 0; padding: 0; overflow-wrap: anywhere; }
.missing { list-style: none; color: #ff9a9d; }
.covered { color: var(--mission-enroute); }
</style>
