<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useId, useTemplateRef } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { formatAxis, nearest, ticksFor, timeTicks, type Datum } from '@/lib/scale'

/** Eine Messgröße über die Zeit: Linie für Bestände, Säulen für Mengen je Zeitraum. */
const props = defineProps<{ title: string; unit: string; data: Datum[]; kind: 'line' | 'bars'; zero?: boolean }>()

const HEIGHT = 190
const PAD = { left: 56, right: 12, top: 10, bottom: 22 }

const frame = useTemplateRef<HTMLDivElement>('frame')
const titleId = useId()
const width = ref(500)
const active = ref<number>()
const table = ref(false)
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => (width.value = Math.max(240, entry!.contentRect.width)))
  observer.observe(frame.value!)
})
onBeforeUnmount(() => observer?.disconnect())

const times = computed(() => props.data.map((d) => Date.parse(d.at)))
const values = computed(() => props.data.map((d) => d.value))
const ticks = computed(() => {
  const fromZero = props.zero || props.kind === 'bars'
  return ticksFor(fromZero ? 0 : Math.min(...values.value), Math.max(...values.value))
})
/** Säulen stehen mittig über ihrem Zeitpunkt und brauchen deshalb links und rechts eine halbe Breite. */
const step = computed(() => (props.kind === 'bars' && times.value.length > 1 ? times.value[1]! - times.value[0]! : 0))
const range = computed(() => {
  const start = times.value[0]! - step.value / 2
  const end = times.value.at(-1)! + step.value / 2
  return { start, end: end > start ? end : start + 1 }
})

const x = (time: number) =>
  PAD.left + ((time - range.value.start) / (range.value.end - range.value.start)) * (width.value - PAD.left - PAD.right)
const y = (value: number) => {
  const low = ticks.value[0]!
  return PAD.top + (1 - (value - low) / (ticks.value.at(-1)! - low)) * (HEIGHT - PAD.top - PAD.bottom)
}
const line = computed(() => props.data.map((d, i) => `${i ? 'L' : 'M'}${x(times.value[i]!).toFixed(1)} ${y(d.value).toFixed(1)}`).join(''))
const baseline = HEIGHT - PAD.bottom
const area = computed(() => `${line.value}L${x(times.value.at(-1)!)} ${baseline}L${x(times.value[0]!)} ${baseline}Z`)
const barWidth = computed(() => Math.min(24, Math.max(2, (width.value - PAD.left - PAD.right) / props.data.length - 2)))

/** Oben abgerundet, unten gerade. */
function bar(i: number): string {
  const top = y(values.value[i]!)
  const w = barWidth.value
  const r = Math.min(4, w / 2, baseline - top)
  const left = x(times.value[i]!) - w / 2
  return `M${left} ${baseline}V${top + r}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}V${baseline}Z`
}

const hours = computed(() => timeTicks(range.value.start, range.value.end))
const manyDays = computed(() => range.value.end - range.value.start > 48 * 3_600_000)
const dayFormat = new Intl.DateTimeFormat('de-DE', { day: '2-digit', month: '2-digit' })
const hourFormat = new Intl.DateTimeFormat('de-DE', { hour: '2-digit', minute: '2-digit' })
const timeLabel = (time: number) => (manyDays.value ? dayFormat : hourFormat).format(time)

function point(event: PointerEvent) {
  const box = (event.currentTarget as Element).getBoundingClientRect()
  const share = (event.clientX - box.left - PAD.left) / (width.value - PAD.left - PAD.right)
  active.value = nearest(props.data, range.value.start + share * (range.value.end - range.value.start))
}
function move(delta: number) {
  const last = props.data.length - 1
  active.value = Math.min(last, Math.max(0, (active.value ?? last) + delta))
}
/** Nach einem Neuladen kann die Reihe kürzer sein. */
const shown = computed(() => (active.value === undefined ? undefined : props.data[active.value]))
</script>

<template>
  <figure class="box">
    <figcaption class="actions">
      <h2 :id="titleId">{{ title }}</h2>
      <button class="btn btn-small" :aria-pressed="table" @click="table = !table">Tabelle</button>
    </figcaption>
    <div ref="frame" class="frame">
      <p v-if="data.length < 2" class="empty">Noch nicht genug Messwerte. Alle fünf Minuten kommt einer dazu.</p>
      <div v-else-if="table" class="table-view">
        <table class="table"><thead><tr><th>Zeit</th><th class="num">{{ unit }}</th></tr></thead>
          <tbody><tr v-for="d in [...data].reverse()" :key="d.at"><td>{{ formatDateTime(d.at) }}</td><td class="num">{{ formatNumber(d.value) }}</td></tr></tbody></table>
      </div>
      <template v-else>
        <svg
          :width="width" :height="HEIGHT" role="group" :aria-labelledby="titleId" tabindex="0" @pointermove="point"
          @pointerleave="active = undefined" @blur="active = undefined" @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)"
        >
          <g v-for="tick in ticks" :key="tick">
            <line class="grid" :x1="PAD.left" :x2="width - PAD.right" :y1="y(tick)" :y2="y(tick)" />
            <text :x="PAD.left - 8" :y="y(tick) + 4" text-anchor="end">{{ formatAxis(tick, ticks.at(-1)!) }}</text>
          </g>
          <text v-for="time in hours" :key="time" :x="x(time)" :y="HEIGHT - 6" text-anchor="middle">{{ timeLabel(time) }}</text>
          <template v-if="kind === 'line'">
            <path class="area" :d="area" /><path class="line" :d="line" />
          </template>
          <template v-else>
            <path v-for="(d, i) in data" :key="d.at" class="bar" :class="{ lifted: i === active }" :d="bar(i)" />
          </template>
          <template v-if="shown">
            <line v-if="kind === 'line'" class="cross" :x1="x(Date.parse(shown.at))" :x2="x(Date.parse(shown.at))" :y1="PAD.top" :y2="baseline" />
            <circle v-if="kind === 'line'" class="dot" r="4" :cx="x(Date.parse(shown.at))" :cy="y(shown.value)" />
          </template>
        </svg>
        <div v-if="shown" class="tip" role="status" :style="{ left: `${Math.min(width - 90, Math.max(90, x(Date.parse(shown.at))))}px` }">
          <strong>{{ formatNumber(shown.value) }}</strong> {{ unit }}<br /><span class="muted">{{ formatDateTime(shown.at) }}</span>
        </div>
      </template>
    </div>
  </figure>
</template>

<style scoped>
figure { --series: #3987e5; margin: 0; }
h2 { margin-right: auto; }
.frame { position: relative; min-height: 190px; }
.table-view { max-height: 190px; overflow: auto; }
svg { display: block; touch-action: pan-y; }
text { fill: var(--text-muted); font-size: 11px; font-variant-numeric: tabular-nums; }
.grid { stroke: var(--line); }
.line { fill: none; stroke: var(--series); stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
.area { fill: var(--series); opacity: 0.1; }
.bar { fill: var(--series); }
.lifted { fill: #86b6ef; }
.cross { stroke: var(--text-muted); }
.dot { fill: var(--series); stroke: var(--surface-2); stroke-width: 2; }
.tip { position: absolute; top: 0; translate: -50%; padding: 5px 9px; background: var(--brand-black); border: 1px solid var(--border); border-radius: var(--radius); pointer-events: none; white-space: nowrap; }
.tip strong { color: #fff; font-size: 15px; }
</style>
