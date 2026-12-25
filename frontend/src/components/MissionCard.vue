<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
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
const interrupted = computed(() => progress.value > 0 && progress.value < 1 && !props.mission.workEndsAt)
</script>

<template>
  <article class="card" :class="[`phase-${phase}`, { ringing }]">
    <header>
      <span class="org"><OrgIcon :org="mission.org" /></span>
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
      <span class="phase">{{ PHASE_LABEL[phase] }}</span>
      <MissionOwner :mission="mission" />
      <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span>
      <p v-if="ringing" class="interrupted">{{ isUnanswered(mission) ? 'Es klingelt …' : `„${mission.description}“` }}</p>
      <div v-else class="bar" role="progressbar" :aria-valuenow="Math.round(progress * 100)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt">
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
.card { display: grid; gap: 8px; padding: 10px; border: 1px solid var(--line); border-left: 4px solid var(--phase); border-radius: var(--radius); background: var(--surface-2); transition: border-color 0.3s; }
.ringing { background: color-mix(in srgb, var(--brand-red) 16%, var(--surface-2)); }
header { display: flex; gap: 10px; align-items: flex-start; }
.org { flex: none; padding-top: 2px; }
.title { flex: 1; min-width: 0; color: var(--text); overflow-wrap: anywhere; }
.title strong { color: #fff; font-size: 15px; }
.title s { margin-right: 6px; color: var(--text-muted); }
.address { display: block; color: var(--text-muted); font-size: 13px; }
.alarm { flex: none; }
.state { display: flex; align-items: center; gap: 8px; min-width: 0; color: var(--text-muted); }
.state p { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.phase { flex: none; padding: 1px 9px; border-radius: 10px; background: var(--phase); color: var(--phase-text); font-size: 12px; font-weight: 600; transition: background-color 0.3s; }
.bar { flex: 1; height: 8px; background: var(--track); border-radius: 4px; overflow: hidden; }
.bar div { height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.interrupted { color: var(--text-muted); }
.box { margin: 0; padding: 6px 10px; border-radius: 6px; color: #fff; overflow-wrap: anywhere; }
.missing { list-style: none; background: #54262f; }
.covered { background: color-mix(in srgb, var(--mission-enroute) 18%, var(--surface-2)); }
</style>
