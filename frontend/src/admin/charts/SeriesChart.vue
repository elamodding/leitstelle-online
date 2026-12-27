<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { formatAxis, ticksFor } from '@/lib/scale'
import { axisUnit, colorOf, formatUnit, type Chart } from '../insights'

/** Verlauf mit einer oder mehreren Reihen: Linien für Bestände, Säulen (auch gestapelt) für Mengen. */
const props = defineProps<{ chart: Chart }>()
const HEIGHT = 210
const PAD = { left: 52, right: 10, top: 10, bottom: 22 }
const BASE = HEIGHT - PAD.bottom
const GAP = 2

const frame = useTemplateRef<HTMLDivElement>('frame')
const width = ref(500)
const active = ref<number>()
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => (width.value = Math.max(240, entry!.contentRect.width)))
  observer.observe(frame.value!)
})
onBeforeUnmount(() => observer?.disconnect())

const count = computed(() => props.chart.labels.length)
const lines = computed(() => props.chart.kind === 'LINE')
const sums = computed(() => props.chart.labels.map((_, i) => props.chart.series.reduce((sum, s) => sum + (s.values[i] ?? 0), 0)))
const known = computed(() => props.chart.series.flatMap((s) => s.values).filter((v): v is number => v !== null))
const ticks = computed(() => {
  const top = lines.value ? Math.max(0, ...known.value) : Math.max(0, ...sums.value)
  return ticksFor(Math.min(0, ...known.value), top, props.chart.unit === 'NUMBER' || props.chart.unit === 'CREDITS')
})
const inner = computed(() => width.value - PAD.left - PAD.right)
const step = computed(() => inner.value / Math.max(1, count.value))
const x = (i: number) => PAD.left + (i + 0.5) * step.value
const y = (value: number) => PAD.top + (1 - (value - ticks.value[0]!) / (ticks.value.at(-1)! - ticks.value[0]!)) * (BASE - PAD.top)

/** Lücken in den Messwerten bleiben Lücken in der Linie. */
const paths = computed(() => props.chart.series.map((s) => {
  let open = false
  let path = ''
  s.values.forEach((v, i) => {
    if (v === null) open = false
    else {
      const alone = !open && (s.values[i + 1] ?? null) === null
      path += `${open ? 'L' : 'M'}${x(i).toFixed(1)} ${y(v).toFixed(1)}${alone ? 'h0.1' : ''}`
      open = true
    }
  })
  return path
}))
const barWidth = computed(() => Math.min(26, Math.max(1, step.value - 2)))
/** Von unten nach oben gestapelt, nur das oberste Stück ist abgerundet. */
const bars = computed(() => {
  const result: { key: string; index: number; color: string; d: string }[] = []
  const w = barWidth.value
  for (let i = 0; i < count.value; i++) {
    const parts = props.chart.series.map((s, n) => ({ n, value: s.values[i] ?? 0 })).filter((p) => p.value > 0)
    let sum = 0
    parts.forEach((part, at) => {
      const bottom = y(sum) - (at ? GAP : 0)
      sum += part.value
      const top = Math.min(bottom - 0.5, y(sum))
      const r = at === parts.length - 1 ? Math.min(4, w / 2, bottom - top) : 0
      const left = x(i) - w / 2
      result.push({ key: `${i}-${part.n}`, index: i, color: colorOf(props.chart.series, part.n),
        d: `M${left} ${bottom}V${top + r}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}V${bottom}Z` })
    })
  }
  return result
})
/** So viele Beschriftungen, wie nebeneinander passen. */
const every = computed(() => Math.max(1, Math.ceil(count.value / (inner.value / 52))))

function point(event: PointerEvent) {
  const box = (event.currentTarget as Element).getBoundingClientRect()
  active.value = Math.min(count.value - 1, Math.max(0, Math.floor((event.clientX - box.left - PAD.left) / step.value)))
}
function move(delta: number) {
  active.value = Math.min(count.value - 1, Math.max(0, (active.value ?? count.value - 1) + delta))
}
const shown = computed(() => (active.value !== undefined && active.value < count.value ? active.value : undefined))
</script>

<template>
  <div ref="frame" class="frame">
    <p v-if="!known.length || !lines && !bars.length" class="empty">In diesem Zeitraum gibt es nichts zu zeigen.</p>
    <template v-else>
      <svg
        :width="width" :height="HEIGHT" role="group" :aria-label="chart.title" tabindex="0" @pointermove="point" @pointerdown="point"
        @pointerleave="active = undefined" @blur="active = undefined" @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)"
      >
        <g v-for="tick in ticks" :key="tick">
          <line class="grid" :x1="PAD.left" :x2="width - PAD.right" :y1="y(tick)" :y2="y(tick)" />
          <text :x="PAD.left - 7" :y="y(tick) + 4" text-anchor="end">{{ formatAxis(tick, ticks.at(-1)!) }}</text>
        </g>
        <rect v-if="shown !== undefined && !lines" class="column" :x="PAD.left + shown * step" :y="PAD.top" :width="step" :height="BASE - PAD.top" />
        <template v-for="(label, i) in chart.labels" :key="i">
          <text v-if="i % every === 0" :x="x(i)" :y="HEIGHT - 6" text-anchor="middle">{{ label }}</text>
        </template>
        <template v-if="lines">
          <line v-if="shown !== undefined" class="cross" :x1="x(shown)" :x2="x(shown)" :y1="PAD.top" :y2="BASE" />
          <path v-for="(path, n) in paths" :key="n" class="line" :d="path" :stroke="colorOf(chart.series, n)" />
          <template v-if="shown !== undefined">
            <template v-for="(s, n) in chart.series" :key="n">
              <circle v-if="s.values[shown] !== null" class="dot" r="4" :cx="x(shown)" :cy="y(s.values[shown]!)" :fill="colorOf(chart.series, n)" />
            </template>
          </template>
        </template>
        <template v-else><path v-for="bar in bars" :key="bar.key" :d="bar.d" :fill="bar.color" /></template>
      </svg>
      <div v-if="shown !== undefined" class="tip" role="status" :style="{ left: `${Math.min(width - 100, Math.max(100, x(shown)))}px` }">
        <span class="muted">{{ chart.names[shown] ?? chart.labels[shown] }}</span>
        <span v-for="(s, n) in chart.series" :key="n" class="value">
          <i v-if="chart.series.length > 1" :style="{ background: colorOf(chart.series, n) }" />
          <template v-if="chart.series.length > 1">{{ s.name }}</template> <strong>{{ formatUnit(s.values[shown], chart.unit) }}</strong>
        </span>
        <span v-if="chart.kind === 'STACK'" class="value">zusammen <strong>{{ formatUnit(sums[shown], chart.unit) }}</strong></span>
      </div>
      <ul v-if="chart.series.length > 1" class="legend">
        <li v-for="(s, n) in chart.series" :key="n"><i :style="{ background: colorOf(chart.series, n) }" /> {{ s.name }}</li>
      </ul>
      <p v-if="axisUnit(chart.unit)" class="muted unit">Angaben in {{ axisUnit(chart.unit) }}</p>
    </template>
  </div>
</template>

<style scoped>
.frame { position: relative; min-height: 210px; }
svg { display: block; touch-action: pan-y; }
text { fill: var(--text-muted); font-size: 11px; font-variant-numeric: tabular-nums; }
.grid { stroke: var(--line); }
.line { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
.cross { stroke: var(--text-muted); }
.column { fill: #fff; opacity: 0.06; }
.dot { stroke: var(--surface-2); stroke-width: 2; }
.tip { position: absolute; z-index: 2; top: 0; translate: -50%; display: grid; gap: 1px; min-width: 130px; max-width: 200px; padding: 6px 9px; background: var(--brand-black); border: 1px solid var(--border); border-radius: var(--radius); font-size: 13px; pointer-events: none; }
.value { display: flex; align-items: center; gap: 6px; }
.value strong { margin-left: auto; color: #fff; white-space: nowrap; }
i { flex: none; width: 10px; height: 10px; border-radius: 2px; }
.legend { display: flex; flex-wrap: wrap; gap: 3px 14px; margin: 6px 0 0; padding: 0; list-style: none; font-size: 13px; }
.legend li { display: flex; align-items: center; gap: 6px; }
.unit { margin: 4px 0 0; font-size: 12px; }
</style>
