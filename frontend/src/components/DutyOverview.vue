<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { dutyDay, secondsText } from '@/lib/duties'
import { formatClock, formatDuration } from '@/lib/format'
import type { Building, Duty, Watch } from '@/lib/types'

/** Dienstplan einer Wache mit Ehrenamtlichen: Während des Dienstes rückt sie am schnellsten aus. */
const props = defineProps<{ building: Building }>()
const game = useGame()
const duties = ref<Duty[]>([])
watch(() => [props.building.id, props.building.duty], async () => {
  duties.value = (await game.attempt(() => api.duties(props.building.id))) ?? []
}, { immediate: true })

const watches = ref<Watch[]>([])
const loadWatch = async () => { watches.value = (await game.attempt(() => api.watch(props.building.id))) ?? [] }
/** Neu laden, wenn jemand ausrückt oder zurückkommt und wenn der Dienst wechselt. */
const moved = computed(() => [...game.vehicles.values()].filter((v) => v.buildingId === props.building.id).map((v) => `${v.id}${v.status}`).join())
const changes = computed(() => !!watches.value[0] && time(watches.value[0].until) <= game.now)
watch([() => props.building.id, moved], loadWatch, { immediate: true })
watch(changes, (due) => { if (due) void loadWatch() })

const time = (iso: string) => new Date(iso).getTime()
const coming = computed(() => duties.value.filter((d) => time(d.to) > game.now))
const next = computed(() => coming.value[0])
const running = computed(() => !!next.value && time(next.value.from) <= game.now)
</script>

<template>
  <div v-if="next" class="duties">
    <h3>Dienstzeiten</h3>
    <p>
      <strong v-if="running" class="on">Gerade ist Dienst, noch {{ formatDuration((time(next.to) - game.now) / 1000) }}</strong>
      <strong v-else>Nächster Dienst in {{ formatDuration((time(next.from) - game.now) / 1000) }}</strong>
    </p>
    <dl>
      <div :class="{ now: running }"><dt>Ausrücken im Dienst</dt><dd>{{ secondsText(game.limits.dutyMin, game.limits.dutyMax) }}</dd></div>
      <div :class="{ now: !running }"><dt>Ausrücken außerhalb</dt><dd>{{ secondsText(game.limits.turnoutMin, game.limits.turnoutMax) }}</dd></div>
    </dl>
    <ul>
      <li v-for="(duty, i) in coming" :key="duty.from" :class="{ on: running && !i }">
        <span>{{ dutyDay(duty.from, game.now) }}</span>
        <span>{{ formatClock(duty.from) }} bis {{ formatClock(duty.to) }} Uhr</span>
      </li>
    </ul>
    <template v-if="watches.length">
      <h3>Führungsdienst</h3>
      <p class="muted">Eine Führungskraft ist immer auf der Wache, reihum. Ihr Führungsfahrzeug rückt so schnell aus wie im Dienst.</p>
      <ul class="watch">
        <li v-for="w in watches" :key="w.training">
          <span><strong :class="{ on: w.name }">{{ w.name ?? 'Niemand mit dieser Ausbildung frei' }}</strong><small>{{ w.training }} für {{ w.vehicles.join(', ') }}</small></span>
          <span>bis {{ dutyDay(w.until, game.now) }}, {{ formatClock(w.until) }} Uhr<small v-if="w.next">danach {{ w.next }}</small></span>
        </li>
      </ul>
    </template>
  </div>
</template>

<style scoped>
.duties { flex-basis: 100%; display: grid; gap: 8px; }
h3 { padding: 6px 0 0; }
.on { color: var(--fms-2-text, #7bc47f); }
dl { display: flex; flex-wrap: wrap; gap: 8px 28px; margin: 0; }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; }
.now dd { font-weight: 600; color: #fff; }
ul { max-width: 460px; margin: 0; padding: 0; list-style: none; }
li { display: flex; justify-content: space-between; gap: 12px; padding: 6px 0; border-top: 1px solid var(--line); font-variant-numeric: tabular-nums; }
.watch { max-width: 620px; }
.watch span { min-width: 0; overflow-wrap: anywhere; }
.watch span + span { text-align: right; }
.watch small { display: block; color: var(--text-muted); }
</style>
