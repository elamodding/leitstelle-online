<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { phaseOf } from '@/lib/mission'
import BasePanel from './BasePanel.vue'
import MissionCard from './MissionCard.vue'

const SPEED = ['Pause', '1x', '2x']
const game = useGame()
const missions = computed(() => [...game.missions.values()].sort((a, b) => a.id - b.id))
const count = computed(() => {
  const result = { open: 0, enroute: 0, working: 0 }
  missions.value.forEach((m) => result[phaseOf(m)]++)
  return result
})
</script>

<template>
  <BasePanel title="Einsätze">
    <template #actions>
      <button class="btn btn-small" :aria-pressed="game.sound" @click="game.toggleSound">
        Ton {{ game.sound ? 'an' : 'aus' }}
      </button>
      <button class="btn btn-small" title="Spielgeschwindigkeit: 1x, 2x, Pause" @click="game.cycleSpeed">
        {{ game.me?.gameSpeed ? '▶' : '⏸' }} {{ SPEED[game.me?.gameSpeed ?? 1] }}
      </button>
    </template>
    <template #toolbar>
      <div class="counters">
        <span title="Eigene Einsätze, aktiv und maximal"><b>{{ missions.length }}/{{ game.maxMissions }}</b> eigene</span>
        <span><i class="dot phase-open" /><b>{{ count.open }}</b> nicht alarmiert</span>
        <span><i class="dot phase-enroute" /><b>{{ count.enroute }}</b> Anfahrt</span>
        <span><i class="dot phase-working" /><b>{{ count.working }}</b> vor Ort</span>
      </div>
    </template>
    <TransitionGroup name="mission">
      <MissionCard v-for="mission in missions" :key="mission.id" :mission="mission" />
    </TransitionGroup>
    <p v-if="!missions.length" class="empty">
      <template v-if="!game.buildings.size">Baue deine erste Feuerwache, dann kommen Einsätze in ihrem Umkreis.</template>
      <template v-else-if="game.me?.gameSpeed === 0">Das Spiel ist pausiert. Es entstehen keine neuen Einsätze.</template>
      <template v-else>Alles ruhig. Der nächste Einsatz kommt bestimmt.</template>
    </p>
  </BasePanel>
</template>

<style scoped>
.counters { display: flex; flex-wrap: wrap; gap: 4px 14px; padding: 6px 10px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
b { color: #fff; }
.dot { display: inline-block; width: 10px; height: 10px; margin-right: 5px; border-radius: 50%; background: var(--phase); }
.mission-enter-active { transition: opacity 0.4s, transform 0.4s; }
.mission-enter-from { opacity: 0; transform: translateX(30px); }
</style>
