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
const PHASE_LABEL = { open: 'nicht alarmiert', enroute: 'Anfahrt', working: 'Fahrzeuge vor Ort' }
const phase = computed(() => phaseOf(props.mission))
const ringing = computed(() => isRinging(props.mission))
const missing = computed(() => missingLines(props.mission.requirements))
/** Vor Ort fehlt noch etwas, mit den anfahrenden Fahrzeugen reicht es aber. */
const covered = computed(() => props.mission.withEnroute.every((r) => r.present >= r.required))
const progress = computed(() => progressOf(props.mission, game.now))
const interrupted = computed(() => progress.value > 0 && progress.value < 1 && !props.mission.workEndsAt)
</script>

<template>
  <article class="card" :class="`phase-${phase}`">
    <header>
      <button class="alarm" data-guide="mission-open" :aria-label="ringing ? (isUnanswered(mission) ? 'Notruf öffnen' : 'Notrufabfrage fortsetzen') : `Alarm: ${mission.keyword}, ${mission.address}`" @click="game.dialog = { kind: 'mission', id: mission.id }">
        {{ ringing ? 'Notruf' : 'Alarm' }}
      </button>
      <MissionOwner :mission="mission" />
      <button class="link title" title="Auf der Karte zeigen" @click="game.focusOn(mission.lat, mission.lon)">
        <span class="sr-only">Status {{ PHASE_LABEL[phase] }}: </span>
        <s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s>
        {{ ' ' }}<strong>{{ mission.keyword }}</strong><template v-if="mission.address">, {{ mission.address }}</template>
        <span v-if="mission.special" class="special">{{ SPECIAL_LABEL[mission.special] }}</span>
      </button>
    </header>
    <div class="body">
      <OrgIcon :org="mission.org" />
      <div class="info">
        <p v-if="ringing" class="interrupted">{{ isUnanswered(mission) ? 'Es klingelt …' : `„${mission.description}“` }}</p>
        <div v-else class="bar" role="progressbar" :aria-valuenow="Math.round(progress * 100)" aria-valuemin="0" aria-valuemax="100" aria-label="Fortschritt">
          <div :style="{ width: `${progress * 100}%`, background: `hsl(${progress * 120} 65% 40%)` }" />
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
      </div>
    </div>
  </article>
</template>

<style scoped>
.card { margin: 6px; border: 1px solid var(--line); border-radius: var(--radius); overflow: hidden; background: var(--surface-2); }
header { display: flex; gap: 6px; align-items: center; padding: 4px 6px; background: var(--phase); color: var(--phase-text); transition: background-color 0.3s; }
.alarm { flex: none; background: var(--brand-black); color: #fff; border: 1px solid rgb(255 255 255 / 40%); border-radius: 3px; padding: 3px 9px; font-weight: 600; transition: background-color var(--quick); }
.alarm:hover { background: #333; }
.title, .title:hover { color: inherit; flex: 1; min-width: 0; overflow-wrap: anywhere; }
header :focus-visible { outline-color: var(--phase-text); }
.body { display: flex; gap: 8px; padding: 8px; align-items: flex-start; }
.info { flex: 1; min-width: 0; display: grid; gap: 6px; }
.bar { height: 12px; background: #000; border-radius: 3px; overflow: hidden; }
.bar div { height: 100%; }
.interrupted { color: var(--text-muted); font-style: italic; }
.box { margin: 0; padding: 5px 8px; border: 1px solid; border-radius: 3px; color: #fff; overflow-wrap: anywhere; }
.missing { list-style: none; background: #4a1417; border-color: #8c2329; }
.covered { background: color-mix(in srgb, var(--mission-enroute) 14%, var(--surface-2)); border-color: color-mix(in srgb, var(--mission-enroute) 50%, var(--surface-2)); }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
</style>
