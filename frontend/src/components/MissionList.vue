<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import type { MissionPhase, MissionScope } from '@/lib/mission'
import { motionShown } from '@/lib/motion'
import { quality } from '@/lib/quality'
import { openLimit, speedText } from '@/lib/tempo'
import type { PersonKind } from '@/lib/types'
import { useMissionList } from '@/missionList'
import BasePanel from './BasePanel.vue'
import CounterTile from './CounterTile.vue'
import MissionLimit from './MissionLimit.vue'
import MissionEntry from './MissionEntry.vue'
import UiIcon from './UiIcon.vue'

const ICON = {
  own: '<circle cx="12" cy="8" r="4"/><path d="M4.5 21c0-4.5 3.4-7 7.5-7s7.5 2.5 7.5 7"/>',
  alliance: '<circle cx="9" cy="9" r="3.5"/><path d="M2.5 20c0-4 2.9-6 6.5-6s6.5 2 6.5 6M16 5.8a3.5 3.5 0 0 1 0 6.4M18 14.5c2.2.8 3.5 2.7 3.5 5.5"/>',
  major: '<path d="M12 2l2.4 6 6.1-2-3 5.6 4.5 4.4-6.4.6.4 5.9-4-4.5-4 4.5.4-5.9L2 16l4.5-4.4-3-5.6 6.1 2z"/>',
  patients: '<path d="M9.5 4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5z"/>',
  persons: '<circle cx="12" cy="5" r="2.5"/><path d="M8 21l1-7-2-1 1.5-4h7l1.5 4-2 1 1 7"/>',
}
const SCOPES: { key: MissionScope; icon: string; caption: string; label: string }[] = [
  { key: 'own', icon: ICON.own, caption: 'Eigene', label: 'Eigene Einsätze' },
  { key: 'alliance', icon: ICON.alliance, caption: 'Verbund', label: 'Freigegebene Einsätze des Verbunds' },
  { key: 'major', icon: ICON.major, caption: 'Großlagen', label: 'Großlagen des Verbunds und für alle Spieler' },
]
const PHASES: { key: MissionPhase; caption: string; title: string }[] = [
  { key: 'open', caption: 'Wartend', title: 'Noch niemand alarmiert' },
  { key: 'short', caption: 'Verstärkung', title: 'Dort fehlt noch etwas, alarmiere nach' },
  { key: 'enroute', caption: 'Anfahrt', title: 'Alles Nötige ist unterwegs' },
  { key: 'working', caption: 'In Arbeit', title: 'Alles Nötige ist vor Ort' },
]

const PERSONS: { key: PersonKind; icon: string; caption: string; label: string }[] = [
  { key: 'PATIENT', icon: ICON.patients, caption: 'Patienten', label: 'Patienten an Einsatzstellen' },
  { key: 'PRISONER', icon: ICON.persons, caption: 'Personen', label: 'Gefangene an Einsatzstellen' },
]

const game = useGame()
const list = useMissionList()
/** Das Einsortieren misst jedes Mal alle Karten. Bei vielen Einsätzen und auf schwachen Geräten kostet das mehr, als es zeigt. */
const MANY = 25
const moving = computed(() => motionShown.value && quality.value === 'high' && list.all.length <= MANY)
/** Solange die Reihenfolge gleich bleibt, ist es dieselbe Liste. Dann entsteht sie nicht neu. */
const order = computed<number[]>((old) => {
  const ids = list.visible.map((m) => m.id)
  return old?.length === ids.length && old.every((id, i) => id === ids[i]) ? old : ids
})
const eventLeft = computed(() => {
  const end = game.alliance?.event?.endsAt
  return end ? formatDuration(Math.max(0, (Date.parse(end) - game.now) / 1000)) : ''
})

/** Weitere Filter sind erst auf Wunsch zu sehen. Der Knopf zeigt, wie viele davon gerade wirken. */
const more = ref(false)
/** Bei wenigen Einsätzen gibt es nichts zu filtern. */
const FEW = 4
const filters = computed(() => !game.simple || list.all.length >= FEW || list.phases.size > 0 || active.value > 0)
const active = computed(() => list.scopes.size + list.persons.size + (list.search ? 1 : 0))

function resetFilter() {
  list.scopes.clear()
  list.phases.clear()
  list.persons.clear()
  list.search = ''
}
/** Status 6 heißt außer Dienst oder ohne Besatzung, dafür entstehen keine Einsätze. */
const anyReady = computed(() => [...game.vehicles.values()].some((v) => v.status !== 6 && !v.offDuty))
const anyOffDuty = computed(() => [...game.vehicles.values()].some((v) => v.offDuty && !v.outOfService))
</script>

<template>
  <BasePanel title="Einsätze" :count="`${list.ownCount}/${openLimit(game.maxMissions, game.me?.tempo.maxOpen ?? 0)}`">
    <template #actions>
      <button v-if="game.me" class="btn btn-small" :class="{ paused: !game.me.gameSpeed }" :title="game.me.gameSpeed ? 'Neue Einsätze anhalten' : 'Neue Einsätze wieder zulassen'" :aria-label="game.me.gameSpeed ? 'Neue Einsätze anhalten' : 'Neue Einsätze wieder zulassen'" @click="game.togglePause">
        <UiIcon :name="game.me.gameSpeed ? 'pause' : 'play'" />
      </button>
      <button v-if="game.me" class="btn btn-small" :class="{ paused: !game.me.gameSpeed }" data-guide="speed" title="Einsatztempo einstellen" :aria-label="`Einsatztempo ${speedText(game.me.gameSpeed)}, einstellen`" @click="game.dialog = { kind: 'tempo' }">{{ speedText(game.me.gameSpeed) }}</button>
      <button class="btn btn-small" :aria-pressed="game.sound" aria-label="Ton bei neuen Einsätzen" :title="game.sound ? 'Ton ist an' : 'Ton ist aus'" @click="game.toggleSound">
        <UiIcon :name="game.sound ? 'sound' : 'mute'" />
      </button>
      <button v-if="filters" class="btn btn-small" :aria-pressed="more" aria-controls="mission-filter" :aria-label="active ? `Weitere Filter, ${active} aktiv` : 'Weitere Filter'" title="Suchen, sortieren und filtern" @click="more = !more">
        <UiIcon name="filter" /><b v-if="active" class="active">{{ active }}</b>
      </button>
    </template>
    <template #toolbar>
      <MissionLimit v-if="game.me && game.maxMissions" class="limit" />
      <div v-if="filters" class="toolbar">
        <div class="phases" role="group" aria-label="Statusfilter">
          <button
            v-for="phase in PHASES" :key="phase.key" :class="`phase-${phase.key}`" :title="phase.title" :aria-label="`Filter ${phase.caption}: ${list.counts[phase.key]}`"
            :aria-pressed="list.phases.has(phase.key)" @click="list.togglePhase(phase.key)"
          >
            <i /><b>{{ list.counts[phase.key] }}</b> {{ phase.caption }}
          </button>
        </div>
        <div v-if="more" id="mission-filter" class="more">
          <div class="tiles">
            <CounterTile
              v-for="scope in SCOPES" :key="scope.key" :icon="scope.icon" :value="list.scopeCounts[scope.key]" :caption="scope.caption"
              :label="`Filter ${scope.label}`" :aria-pressed="list.scopes.has(scope.key)" @click="list.toggleScope(scope.key)"
            />
            <CounterTile
              v-for="person in PERSONS" :key="person.key" :icon="person.icon" :value="list.personCounts[person.key]" :caption="person.caption"
              :label="`Filter ${person.label}`" :aria-pressed="list.persons.has(person.key)" @click="list.togglePersons(person.key)"
            />
          </div>
          <div class="controls">
            <select v-model="list.sort" class="input sort" aria-label="Einsätze sortieren">
              <option value="urgent">Dringende zuerst</option>
              <option value="oldest">Älteste zuerst</option>
              <option value="newest">Neueste zuerst</option>
              <option value="distance">Nach Entfernung</option>
              <option value="credits">Nach Credits</option>
              <option value="shared">Freigegebene zuerst</option>
            </select>
            <input v-model="list.search" class="input search" type="search" placeholder="Einsatz suchen" aria-label="Einsatz suchen" />
          </div>
        </div>
      </div>
    </template>
    <button v-if="game.alliance?.event" class="event" @click="game.dialog = { kind: 'alliance', tab: 'events' }">
      <UiIcon name="bolt" :size="16" /><span>Verbandsevent „{{ game.alliance.event.name }}“</span>
      <b>{{ eventLeft }}</b>
    </button>
    <div v-if="list.hiddenMissions.length" class="hidden">
      <span>{{ list.showsHidden ? 'Du siehst nur ausgeblendete Einsätze.' : `${list.hiddenMissions.length} ${list.hiddenMissions.length === 1 ? 'Einsatz' : 'Einsätze'} ausgeblendet` }}</span>
      <button class="btn btn-small" :aria-pressed="list.showsHidden" @click="list.showsHidden = !list.showsHidden">{{ list.showsHidden ? 'Zurück zur Liste' : 'Anzeigen' }}</button>
    </div>
    <TransitionGroup v-if="moving" name="mission" tag="div" class="list">
      <MissionEntry v-for="id in order" :key="id" :id="id" />
    </TransitionGroup>
    <div v-else class="list">
      <MissionEntry v-for="id in order" :key="id" :id="id" />
    </div>
    <p v-if="!list.all.length" class="empty">
      <template v-if="list.hiddenMissions.length">Alle Einsätze sind ausgeblendet.</template>
      <template v-else-if="!game.maxMissions">Baue deine erste Wache, dann kommen Einsätze in ihrem Umkreis.</template>
      <template v-else-if="!game.vehicles.size">Kaufe dein erstes Fahrzeug unter „Details“, dann kommen passende Einsätze.</template>
      <template v-else-if="game.me?.gameSpeed === 0">Das Spiel ist pausiert. Es entstehen keine neuen Einsätze.</template>
      <template v-else-if="!anyReady && anyOffDuty">Gerade ist kein Fahrzeug im Dienst. Mit der nächsten Dienstzeit kommen wieder Einsätze.</template>
      <template v-else-if="!anyReady">Kein Fahrzeug ist einsatzbereit. Besetze eines unter „Details“, dann kommen Einsätze.</template>
      <template v-else>Alles ruhig. Der nächste Einsatz kommt bestimmt.</template>
      <button v-if="game.has('runGame') && game.vehicles.size && !list.hiddenMissions.length" class="btn btn-small run" @click="game.dialog = { kind: 'run' }"><UiIcon name="run" /> Zeit für einen Einsatzlauf?</button>
    </p>
    <div v-else-if="!list.visible.length" class="empty">
      <p>Kein Einsatz passt zum Filter.</p>
      <button class="btn reset" @click="resetFilter">Filter zurücksetzen</button>
    </div>
  </BasePanel>
</template>

<style scoped>
.paused { background: #6b4a00; border-color: #a87400; color: #fff; }
.active { margin-left: 5px; }
.limit { padding: 2px 10px 10px; }
.toolbar { display: grid; gap: 8px; padding: 2px 10px 10px; }
.phases { display: flex; flex-wrap: wrap; gap: 6px; }
.phases button { display: flex; flex: 1 1 auto; align-items: center; justify-content: center; gap: 6px; padding: 5px 6px; background: var(--surface-2); border: 1px solid transparent; border-radius: var(--radius); color: var(--text-muted); font-size: 13px; white-space: nowrap; transition: background-color var(--quick), border-color var(--quick); }
.phases button:hover { background: var(--surface-3); }
.phases button[aria-pressed='true'] { border-color: var(--accent); background: var(--surface-3); color: #fff; }
.phases i { width: 9px; height: 9px; border-radius: 50%; background: var(--phase); }
.phases b { color: #fff; font-variant-numeric: tabular-nums; }
.more { display: grid; gap: 8px; }
.tiles { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 6px; }
.controls { display: flex; flex-wrap: wrap; gap: 6px; }
.controls .input { padding: 5px 8px; }
.sort { flex: 0 1 auto; width: auto; }
.search { flex: 1 1 130px; min-width: 0; }
.event { display: flex; align-items: center; gap: 8px; width: 100%; padding: 8px 12px; background: var(--surface-2); border: 0; border-left: 3px solid var(--brand-red); border-bottom: 1px solid var(--line); text-align: left; }
.event span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event b { margin-left: auto; flex: none; font-variant-numeric: tabular-nums; }
.event:hover { background: var(--hover); }
.hidden { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 7px 12px; border-bottom: 1px solid var(--line); color: var(--text-muted); font-size: 13px; }
.reset { margin-top: 8px; }
.run { display: block; margin: 10px auto 0; }
.list { position: relative; display: grid; }
.mission-enter-active { transition: opacity 0.3s, transform 0.35s var(--ease); animation: arrive 1.6s; }
.mission-move { transition: transform 0.35s var(--ease); }
.mission-enter-from { opacity: 0; transform: translateX(-30px); }
.mission-leave-active { position: absolute; left: 0; right: 0; transition: opacity 0.35s, transform 0.35s var(--ease); }
.mission-leave-to { opacity: 0; transform: translateX(40px); }
@keyframes arrive { 0%, 40% { background: #5a1c20; } }
</style>
