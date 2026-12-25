<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import type { MissionPhase, MissionScope } from '@/lib/mission'
import type { PersonKind } from '@/lib/types'
import { useMissionList } from '@/missionList'
import BasePanel from './BasePanel.vue'
import CounterTile from './CounterTile.vue'
import MissionCard from './MissionCard.vue'

const SPEED = ['Pause', '1x', '2x']
const ICON = {
  play: '<path d="M7 4.5l12 7.5-12 7.5z"/>',
  pause: '<path d="M8 5v14M16 5v14"/>',
  own: '<circle cx="12" cy="8" r="4"/><path d="M4.5 21c0-4.5 3.4-7 7.5-7s7.5 2.5 7.5 7"/>',
  alliance: '<circle cx="9" cy="9" r="3.5"/><path d="M2.5 20c0-4 2.9-6 6.5-6s6.5 2 6.5 6M16 5.8a3.5 3.5 0 0 1 0 6.4M18 14.5c2.2.8 3.5 2.7 3.5 5.5"/>',
  major: '<path d="M12 2l2.4 6 6.1-2-3 5.6 4.5 4.4-6.4.6.4 5.9-4-4.5-4 4.5.4-5.9L2 16l4.5-4.4-3-5.6 6.1 2z"/>',
  planned: '<path d="M4 5.5h16V20H4zM4 10h16M8.5 3v5M15.5 3v5"/>',
  open: '<path d="M12 3.5L22 20.5H2zM12 10v4.5M12 17.5v.01"/>',
  enroute: '<path d="M2.5 6h11v10h-11zM13.5 9.5h4.5l3.5 3.5v3h-8"/><circle cx="7" cy="17.5" r="2"/><circle cx="17" cy="17.5" r="2"/>',
  working: '<path d="M14.5 4a5 5 0 0 0-5 6.5L3.5 17a2.1 2.1 0 0 0 3 3l6.5-6a5 5 0 0 0 6.5-6.5l-3 3-3-1-1-3 3-3z"/>',
  patients: '<path d="M9.5 4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5z"/>',
  persons: '<circle cx="12" cy="5" r="2.5"/><path d="M8 21l1-7-2-1 1.5-4h7l1.5 4-2 1 1 7"/>',
}
const SCOPES: { key: MissionScope; icon: string; label: string }[] = [
  { key: 'own', icon: ICON.own, label: 'Eigene Einsätze, aktiv und maximal' },
  { key: 'alliance', icon: ICON.alliance, label: 'Freigegebene Einsätze des Verbunds' },
  { key: 'major', icon: ICON.major, label: 'Großlagen des Verbunds und für alle Spieler' },
]
const PHASES: { key: MissionPhase; caption: string }[] = [
  { key: 'open', caption: 'nicht alarmiert' },
  { key: 'enroute', caption: 'Anfahrt' },
  { key: 'working', caption: 'in Arbeit' },
]

const PERSONS: { key: PersonKind; icon: string; caption: string; label: string }[] = [
  { key: 'PATIENT', icon: ICON.patients, caption: 'Patienten', label: 'Patienten an Einsatzstellen' },
  { key: 'PRISONER', icon: ICON.persons, caption: 'Personen', label: 'Gefangene an Einsatzstellen' },
]

const game = useGame()
const list = useMissionList()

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
  <BasePanel title="Einsätze">
    <template #actions>
      <button class="btn btn-small" :aria-pressed="game.sound" @click="game.toggleSound">
        Ton {{ game.sound ? 'an' : 'aus' }}
      </button>
    </template>
    <template #toolbar>
      <div class="toolbar">
        <div class="tiles">
          <CounterTile
            data-guide="speed"
            :icon="game.me?.gameSpeed === 0 ? ICON.pause : ICON.play"
            :value="SPEED[game.me?.gameSpeed ?? 1] ?? ''"
            label="Spielgeschwindigkeit wechseln (1x, 2x, Pause)"
            @click="game.cycleSpeed"
          />
          <CounterTile
            v-for="scope in SCOPES"
            :key="scope.key"
            :icon="scope.icon"
            :value="scope.key === 'own' ? `${list.scopeCounts.own}/${game.maxMissions}` : list.scopeCounts[scope.key]"
            :label="`Filter ${scope.label}`"
            :aria-pressed="list.scopes.has(scope.key)"
            @click="list.toggleScope(scope.key)"
          />
          <CounterTile :icon="ICON.planned" value="0/0" label="Geplante Einsätze (kommen später)" disabled />
        </div>
        <div class="tiles" role="group" aria-label="Statusfilter">
          <CounterTile
            v-for="phase in PHASES"
            :key="phase.key"
            :class="`phase-${phase.key} status`"
            :icon="ICON[phase.key]"
            :value="list.counts[phase.key]"
            :caption="phase.caption"
            :label="`Filter ${phase.caption}`"
            :aria-pressed="list.phases.has(phase.key)"
            @click="list.togglePhase(phase.key)"
          />
          <CounterTile
            v-for="person in PERSONS"
            :key="person.key"
            :icon="person.icon"
            :value="list.personCounts[person.key]"
            :caption="person.caption"
            :label="`Filter ${person.label}`"
            :aria-pressed="list.persons.has(person.key)"
            @click="list.togglePersons(person.key)"
          />
        </div>
        <div class="controls">
          <select v-model="list.sort" class="input sort" aria-label="Einsätze sortieren">
            <option value="oldest">Älteste</option>
            <option value="newest">Neueste</option>
            <option value="distance">Entfernung</option>
            <option value="credits">Credits</option>
            <option value="shared">Freigegebene zuerst</option>
          </select>
          <input v-model="list.search" class="input search" type="search" placeholder="Einsatz suchen" aria-label="Einsatz suchen" />
        </div>
      </div>
    </template>
    <TransitionGroup name="mission" tag="div" class="list">
      <MissionCard v-for="mission in list.visible" :key="mission.id" :mission="mission" />
    </TransitionGroup>
    <p v-if="!list.all.length" class="empty">
      <template v-if="!game.maxMissions">Baue deine erste Wache, dann kommen Einsätze in ihrem Umkreis.</template>
      <template v-else-if="!game.vehicles.size">Kaufe dein erstes Fahrzeug unter „Details“, dann kommen passende Einsätze.</template>
      <template v-else-if="game.me?.gameSpeed === 0">Das Spiel ist pausiert. Es entstehen keine neuen Einsätze.</template>
      <template v-else-if="!anyReady && anyOffDuty">Gerade ist kein Fahrzeug im Dienst. Mit der nächsten Dienstzeit kommen wieder Einsätze.</template>
      <template v-else-if="!anyReady">Kein Fahrzeug ist einsatzbereit. Besetze eines unter „Details“, dann kommen Einsätze.</template>
      <template v-else>Alles ruhig. Der nächste Einsatz kommt bestimmt.</template>
    </p>
    <div v-else-if="!list.visible.length" class="empty">
      <p>Kein Einsatz passt zum Filter.</p>
      <button class="btn reset" @click="resetFilter">Filter zurücksetzen</button>
    </div>
  </BasePanel>
</template>

<style scoped>
.toolbar { display: grid; gap: 4px; padding: 6px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.tiles { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 4px; }
.status { --tile-icon: var(--phase); }
.phase-open { --tile-icon: var(--fms-5); }
.controls { display: flex; flex-wrap: wrap; gap: 4px; }
.controls .input { padding: 4px 6px; }
.sort { flex: 0 1 auto; width: auto; }
.search { flex: 1 1 130px; min-width: 0; }
.reset { margin-top: 8px; }
.list { position: relative; }
.mission-enter-active, .mission-move { transition: opacity 0.3s, transform 0.3s var(--ease); }
.mission-enter-from { opacity: 0; transform: translateX(24px); }
.mission-leave-active { position: absolute; left: 0; right: 0; transition: opacity 0.18s; }
.mission-leave-to { opacity: 0; }
</style>
