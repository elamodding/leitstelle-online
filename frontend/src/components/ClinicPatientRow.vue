<script setup lang="ts">
import { computed, ref } from 'vue'
import { timeline, whereabouts } from '@/lib/clinic'
import { formatClock, formatDuration, formatNumber } from '@/lib/format'
import { ageText } from '@/lib/persons'
import type { ClinicPatient } from '@/lib/types'
import SeverityTag from './SeverityTag.vue'

/** Ein Patient mit seinem Weg durch die Klinik. */
const props = defineProps<{ patient: ClinicPatient; now: number; left?: boolean }>()
const open = ref(false)
const place = computed(() => whereabouts(props.patient, props.now))
const steps = computed(() => timeline(props.patient, props.now))
const seconds = (iso: string) => Math.max(0, (new Date(iso).getTime() - props.now) / 1000)
const status = computed(() => {
  if (props.left) return `entlassen ${formatClock(props.patient.endsAt)} Uhr`
  const step = place.value.step
  if (!step) return 'wird entlassen'
  return place.value.waiting ? `wartet auf ${step.room ?? step.station}, noch ${formatDuration(seconds(step.start))}` : step.text
})
const from = computed(() => (props.patient.transferred ? `${props.patient.origin === 'REHAB' ? 'zur Reha' : 'verlegt'} aus einer anderen Klinik` : props.patient.origin === 'RESCUE' ? 'mit dem Rettungsdienst' : props.patient.origin === 'REHAB' ? 'Anschlussreha nach der Behandlung' : 'von selbst gekommen'))
</script>

<template>
  <li :class="{ waiting: place.waiting && !left }">
    <button type="button" :aria-expanded="open" @click="open = !open">
      <SeverityTag :person="patient" />
      <span class="who"><strong>{{ patient.name }}</strong><small>{{ [ageText(patient.age), patient.diagnosis].filter(Boolean).join(' · ') }}</small></span>
      <span class="status">{{ status }}<small v-if="!left">fertig in {{ formatDuration(seconds(patient.endsAt)) }}</small><small v-else-if="patient.credits">+{{ formatNumber(patient.credits) }} Credits</small></span>
    </button>
    <div class="line" aria-hidden="true">
      <span v-for="(s, i) in steps" :key="i" :style="{ left: `${s.left}%`, width: `calc(${s.width}% - 2px)` }"><i :style="{ width: `${s.done}%` }" /></span>
    </div>
    <div v-if="open" class="more">
      <p class="muted">{{ [from, patient.department && `Fachabteilung ${patient.department}${patient.suitable ? '' : patient.origin === 'REHAB' ? ' (Platz in einer anderen Klinik)' : ' (fehlt hier)'}`, patient.waited >= 60 && `${formatDuration(patient.waited)} Wartezeit`].filter(Boolean).join(' · ') }}</p>
      <ol>
        <li v-for="(s, i) in steps" :key="i" :class="{ done: s.done >= 100, now: s.done > 0 && s.done < 100 }">
          <time>{{ formatClock(s.step.start) }}</time>
          <span>{{ s.step.text }}<small>{{ s.step.room ? `${s.step.room} springt ein für: ${s.step.station}` : s.step.station }}</small></span>
          <span class="muted">{{ formatDuration((new Date(s.step.end).getTime() - new Date(s.step.start).getTime()) / 1000) }}</span>
        </li>
      </ol>
    </div>
  </li>
</template>

<style scoped>
li { background: var(--surface-3); border-radius: var(--radius); }
.waiting { box-shadow: inset 3px 0 0 var(--accent); }
button { display: flex; align-items: center; gap: 10px; width: 100%; padding: 8px 10px 6px; background: none; border: 0; color: inherit; text-align: left; cursor: pointer; }
.who { flex: 1; min-width: 0; overflow-wrap: anywhere; }
small { display: block; color: var(--text-muted); font-size: 12px; }
.status { max-width: 48%; text-align: right; }
.line { position: relative; height: 5px; margin: 0 10px 8px; }
.line span { position: absolute; top: 0; height: 100%; border-radius: 2px; background: var(--hover); overflow: hidden; }
.line i { display: block; height: 100%; background: #b3aea4; }
.more { padding: 0 10px 10px; }
.more p { margin: 0 0 6px; }
ol { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
ol li { display: grid; grid-template-columns: 48px minmax(0, 1fr) auto; gap: 8px; padding: 3px 0; background: none; }
time { color: var(--text-muted); font-variant-numeric: tabular-nums; }
.done { opacity: 0.6; }
.now span:nth-child(2) { color: #fff; font-weight: 600; }
.now small { font-weight: 400; }
</style>
