<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration, formatNumber } from '@/lib/format'
import { PHASE_LABEL, phaseOf, waitsForTransport } from '@/lib/mission'
import { needRows } from '@/lib/needs'
import type { Mission, Vehicle } from '@/lib/types'

/** Was der Einsatz braucht, was davon da oder unterwegs ist und was der Spieler als Nächstes tun kann. */
const props = defineProps<{ mission: Mission; chosen: Vehicle[]; busy: boolean }>()
const emit = defineEmits<{ suggest: [] }>()
const game = useGame()

const phase = computed(() => phaseOf(props.mission))
const waits = computed(() => waitsForTransport(props.mission))
const rows = computed(() => needRows(props.mission, props.chosen, game))
const missing = computed(() => rows.value.filter((r) => r.missing > 0))
/** Vor der Auswahl fehlte etwas. Nur dann gibt es etwas auszuwählen. */
const wanting = computed(() => phase.value === 'open' || phase.value === 'short')
const list = computed(() => missing.value.map((r) => `${formatNumber(r.missing)} ${r.label}`).join(', '))
const next = computed(() => game.vehiclesAt(props.mission).filter((v) => v.status === 3 && v.arriveAt).map((v) => new Date(v.arriveAt!).getTime()).sort((a, b) => a - b)[0])

const advice = computed(() => {
  if (props.chosen.length && wanting.value) {
    return missing.value.length ? `Deine Auswahl reicht noch nicht. Danach fehlen: ${list.value}` : 'Mit deiner Auswahl ist alles dabei. Jetzt nur noch alarmieren.'
  }
  switch (phase.value) {
    case 'open': return 'Wähle Fahrzeuge aus, die das Fehlende mitbringen, und alarmiere sie.'
    case 'short': return waits.value ? 'Die Arbeit ist fertig, aber für die Personen fehlen noch Fahrzeuge. Alarmiere sie nach.' : 'Was du bisher geschickt hast, reicht nicht. Alarmiere das Fehlende nach, vorher geht es nicht weiter.'
    case 'enroute': return next.value === undefined ? 'Die Fahrzeuge kommen nach ihrem jetzigen Einsatz. Du musst nichts weiter tun.' : `Du musst nichts weiter tun. Das nächste Fahrzeug ist in ${formatDuration((next.value - game.now) / 1000)} da.`
    default: return waits.value ? 'Die Arbeit ist fertig. Jetzt werden noch die Personen versorgt oder abtransportiert.' : 'Deine Leute arbeiten. Danach bekommst du die Credits, und alle fahren zurück.'
  }
})

/** Weg eines Einsatzes. Der Transport erscheint nur, wenn jemand weggebracht werden muss. */
const steps = computed(() => ['Alarmieren', 'Anfahrt', 'Arbeit', ...props.mission.persons.some((p) => p.needsTransport || p.kind === 'PRISONER') ? ['Transport'] : [], 'Fertig'])
const step = computed(() => {
  if (waits.value) return Math.min(3, steps.value.length - 2)
  if (props.mission.vehiclesOnSite || props.mission.workEndsAt) return 2
  return props.mission.vehiclesEnroute || props.mission.queued.length ? 1 : 0
})
const share = (part: number, whole: number) => `${(part / Math.max(1, whole)) * 100}%`
</script>

<template>
  <section class="needs" :class="`phase-${phase}`" data-guide="mission-needs">
    <ol class="steps" aria-label="Ablauf des Einsatzes">
      <li v-for="(name, i) in steps" :key="name" :class="{ done: i < step, now: i === step }" :aria-current="i === step ? 'step' : undefined">{{ name }}</li>
    </ol>
    <div class="head">
      <div role="status">
        <h3>{{ PHASE_LABEL[phase] }}</h3>
        <p>{{ advice }}</p>
      </div>
      <button v-if="wanting" class="btn" :disabled="busy" title="Sucht deine nächsten freien Fahrzeuge heraus, die das Fehlende mitbringen" @click="emit('suggest')">Passende auswählen</button>
    </div>
    <ul v-if="rows.length">
      <li v-for="row in rows" :key="`${row.need.type}-${row.need.key}`" :class="{ lacks: row.missing, full: row.here >= row.required }">
        <span class="what">{{ formatNumber(row.required) }} {{ row.label }}</span>
        <span class="bar" aria-hidden="true">
          <i class="here" :style="{ width: share(row.here, row.required) }" /><i class="coming" :style="{ width: share(row.coming, row.required) }" /><i class="chosen" :style="{ width: share(row.chosen, row.required) }" />
        </span>
        <span class="state">
          <template v-if="row.here >= row.required">✓ vor Ort</template>
          <template v-else>
            <b v-if="row.missing">{{ formatNumber(row.missing) }} {{ row.missing === 1 ? 'fehlt' : 'fehlen' }}</b>
            <span v-if="row.here">{{ formatNumber(row.here) }} vor Ort</span>
            <span v-if="row.coming">{{ formatNumber(row.coming) }} unterwegs</span>
            <span v-if="row.chosen">{{ formatNumber(row.chosen) }} ausgewählt</span>
          </template>
        </span>
      </li>
    </ul>
    <p v-if="rows.length" class="legend"><i class="here" /> vor Ort <i class="coming" /> unterwegs <i class="chosen" /> ausgewählt <i class="gap" /> fehlt</p>
  </section>
</template>

<style scoped>
.needs { display: grid; gap: 10px; padding: 10px 12px 12px; background: var(--surface-2); border-left: 6px solid var(--phase); transition: border-color 0.3s; }
.steps { display: flex; flex-wrap: wrap; gap: 2px 0; margin: 0; padding: 0; list-style: none; color: var(--text-muted); font-size: 13px; }
.steps li + li::before { content: '›'; margin: 0 8px; color: var(--text-muted); font-weight: 400; }
.steps .done { color: var(--text); }
.steps .now { color: #fff; font-weight: 700; }
.head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px 16px; }
.head > div { flex: 1 1 260px; min-width: 0; }
h3 { font-size: 20px; color: #fff; }
p { margin: 0; overflow-wrap: anywhere; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 8px 20px; margin: 0; padding: 0; list-style: none; }
ul li { display: grid; gap: 3px; align-content: start; min-width: 0; }
.what { color: #fff; font-weight: 600; overflow-wrap: anywhere; }
.full .what { color: var(--text-muted); font-weight: 400; }
.bar { display: flex; height: 8px; overflow: hidden; background: #6d1b1f; }
.full .bar { opacity: 0.6; }
.bar i { transition: width 0.4s var(--ease); }
.here { background: #37a651; }
.coming { background: var(--mission-enroute); }
.chosen { background: #fff; }
.gap { background: #6d1b1f; }
.state { display: flex; flex-wrap: wrap; gap: 0 10px; color: var(--text-muted); font-size: 13px; font-variant-numeric: tabular-nums; }
.state b { color: #ff9a9d; }
.legend { color: var(--text-muted); font-size: 12px; }
.legend i { display: inline-block; width: 10px; height: 10px; margin: 0 3px 0 10px; }
.legend i:first-child { margin-left: 0; }
</style>
