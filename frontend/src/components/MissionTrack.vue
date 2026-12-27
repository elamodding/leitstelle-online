<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration, formatFactor } from '@/lib/format'
import { currentStage, phaseOf, progressOf, STAGE_LABEL, stageProgress, stepsOf, waitsForTransport } from '@/lib/mission'
import type { Mission } from '@/lib/types'

/** Weg des Einsatzes als Band. Der Abschnitt „Arbeit“ füllt sich mit dem Fortschritt. */
const props = defineProps<{ mission: Mission }>()
const game = useGame()
const phase = computed(() => phaseOf(props.mission))
const track = computed(() => stepsOf(props.mission))
const progress = computed(() => progressOf(props.mission, game.now))
const stage = computed(() => currentStage(props.mission))
const waits = computed(() => waitsForTransport(props.mission))
/** Steht beim Abschnitt, um den es gerade geht. */
const note = computed(() => {
  const { workEndsAt, workSpeed } = props.mission
  if (stage.value && track.value.now >= 2) {
    if (stage.value.endsAt) return `noch ${formatDuration((new Date(stage.value.endsAt).getTime() - game.now) / 1000)}`
    return stage.value.kind === 'DEFUSE' ? 'es fehlen noch Kräfte' : 'ruht'
  }
  if (workEndsAt) return `noch ${formatDuration((new Date(workEndsAt).getTime() - game.now) / 1000)}${workSpeed > 1 ? ` (${formatFactor(workSpeed)}-mal so schnell)` : ''}`
  if (waits.value) return 'es warten noch Personen'
  return progress.value > 0 ? 'unterbrochen' : ''
})
const fill = (name: string, i: number) => {
  if (i < track.value.now) return 1
  if (name === 'Arbeit') return progress.value
  return i === track.value.now && stage.value && name === STAGE_LABEL[stage.value.kind] ? stageProgress(stage.value, game.now) : 0
}
</script>

<template>
  <ol class="track" :class="`phase-${phase}`" data-guide="mission-progress" aria-label="Ablauf des Einsatzes">
    <li v-for="(name, i) in track.steps" :key="name" :class="{ done: i < track.now, now: i === track.now, work: name === 'Arbeit' }" :aria-current="i === track.now ? 'step' : undefined">
      <span class="name">{{ name }}<small v-if="note && (i === track.now)">{{ note }}</small></span>
      <span v-if="name === 'Arbeit'" class="fill" role="progressbar" aria-label="Fortschritt" :aria-valuenow="Math.round(fill(name, i) * 100)"><i :style="{ width: `${fill(name, i) * 100}%` }" /></span>
      <span v-else class="fill" aria-hidden="true"><i :style="{ width: `${fill(name, i) * 100}%` }" /></span>
    </li>
  </ol>
</template>

<style scoped>
.track { display: flex; gap: 3px; margin: 0; padding: 0; background: var(--brand-black); list-style: none; }
li { position: relative; flex: 1 1 0; min-width: 0; background: var(--surface-2); color: var(--text-muted); }
/* Die Arbeit dauert am längsten und bekommt den meisten Platz. */
.work { flex-grow: 1.8; }
.name { display: flex; flex-wrap: wrap; align-items: baseline; gap: 0 8px; padding: 6px 12px 8px; font: 600 15px/1.25 var(--font-head); }
small { font: 13px/1.3 var(--font-body); font-variant-numeric: tabular-nums; }
.fill { position: absolute; inset: auto 0 0; height: 4px; background: var(--surface-3); }
.fill i { display: block; height: 100%; background: #6f6f73; transition: width 0.5s linear; }
.done { color: var(--text); }
.now { background: var(--phase); color: var(--phase-text); }
.now .fill { background: rgb(0 0 0 / 35%); }
.now .fill i { background: #fff; }
@media (max-width: 600px) {
  .track { flex-wrap: wrap; }
  li, .work { flex: 1 1 auto; }
  .name { padding-inline: 7px; font-size: 13px; }
  small { flex-basis: 100%; font-size: 11px; }
}
</style>
