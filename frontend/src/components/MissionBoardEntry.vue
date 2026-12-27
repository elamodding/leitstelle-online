<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import type { Mission } from '@/lib/types'
import { useMissionBoards } from '@/lists'

/** Weg aus dem Einsatzfenster zur Lagetafel. */
const props = defineProps<{ mission: Mission }>()
const game = useGame()
const boards = useMissionBoards()
const board = computed(() => boards.byMission.get(props.mission.id))
/** Kürzere Absicherungen haben keine Lagetafel. */
const long = computed(() => (props.mission.major || props.mission.guard && props.mission.durationSeconds >= 1200) && !props.mission.call && !props.mission.special?.match(/TEST|EXERCISE/))
</script>

<template>
  <section v-if="boards.available && long" class="entry">
    <h3>Lagetafel</h3>
    <template v-if="board">
      <p>Die Abschnitte sind gerade zu <b>{{ Math.round(board.rate * 100) }} %</b> besetzt.<template v-if="board.tasks"> <b>{{ board.tasks }}</b> {{ board.tasks === 1 ? 'Aufgabe wartet' : 'Aufgaben warten' }}.</template></p>
      <button class="btn btn-primary" @click="game.dialog = { kind: 'missionBoard', id: mission.id }">Lagetafel öffnen</button>
    </template>
    <p v-else class="muted">Sobald das erste Fahrzeug vor Ort ist, verteilst du hier die Kräfte auf die Abschnitte.</p>
  </section>
</template>

<style scoped>
.entry { display: grid; gap: 8px; justify-items: start; }
h3, p { margin: 0; }
h3 { font-size: 20px; }
</style>
