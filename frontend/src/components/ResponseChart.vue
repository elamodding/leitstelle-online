<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { formatAxis, ticksFor } from '@/lib/scale'
import type { StatisticsDay } from '@/lib/types'

/** Einsätze je Tag, gestapelt nach rechtzeitig und zu spät erreicht. */
const props = defineProps<{ days: StatisticsDay[] }>()
const HEIGHT = 180
const PAD = { left: 36, right: 8, top: 8, bottom: 22 }
const GAP = 2

const frame = useTemplateRef<HTMLDivElement>('frame')
const width = ref(600)
const active = ref<number>()
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => (width.value = Math.max(240, entry!.contentRect.width)))
  observer.observe(frame.value!)
})
onBeforeUnmount(() => observer?.disconnect())

const ticks = computed(() => ticksFor(0, Math.max(...props.days.map((d) => d.inTime + d.late))))
const baseline = HEIGHT - PAD.bottom
const slot = computed(() => (width.value - PAD.left - PAD.right) / props.days.length)
const barWidth = computed(() => Math.min(24, Math.max(3, slot.value - 2)))
const x = (i: number) => PAD.left + (i + 0.5) * slot.value
const y = (value: number) => baseline - (value / ticks.value.at(-1)!) * (baseline - PAD.top)
/** Bei vielen Tagen nur jeden n-ten beschriften. */
const every = computed(() => Math.ceil(props.days.length / Math.max(1, Math.floor((width.value - PAD.left) / 52))))
const short = new Intl.DateTimeFormat('de-DE', { day: '2-digit', month: '2-digit', timeZone: 'UTC' })
const label = (day: string) => short.format(new Date(day))

function segment(i: number, from: number, to: number, top: boolean): string {
  const w = barWidth.value
  const left = x(i) - w / 2
  const bottom = y(from) - (from ? GAP : 0)
  const height = Math.max(1, bottom - y(to))
  const r = top ? Math.min(4, w / 2, height) : 0
  return `M${left} ${bottom}v${-(height - r)}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}v${height - r}Z`
}
function move(delta: number) {
  active.value = Math.min(props.days.length - 1, Math.max(0, (active.value ?? props.days.length) + delta))
}
function point(event: PointerEvent) {
  const box = (event.currentTarget as Element).getBoundingClientRect()
  active.value = Math.min(props.days.length - 1, Math.max(0, Math.floor((event.clientX - box.left - PAD.left) / slot.value)))
}
const shown = computed(() => (active.value === undefined ? undefined : props.days[active.value]))
</script>

<template>
  <div ref="frame" class="frame">
    <svg
      :width="width" :height="HEIGHT" role="group" aria-label="Einsätze je Tag nach Hilfsfrist" tabindex="0"
      @pointermove="point" @pointerleave="active = undefined" @blur="active = undefined" @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)"
    >
      <g v-for="tick in ticks" :key="tick">
        <line class="grid" :x1="PAD.left" :x2="width - PAD.right" :y1="y(tick)" :y2="y(tick)" />
        <text :x="PAD.left - 6" :y="y(tick) + 4" text-anchor="end">{{ formatAxis(tick, ticks.at(-1)!) }}</text>
      </g>
      <g v-for="(day, i) in days" :key="day.day" :class="{ faded: active !== undefined && active !== i }">
        <path v-if="day.inTime" class="good" :d="segment(i, 0, day.inTime, !day.late)" />
        <path v-if="day.late" class="late" :d="segment(i, day.inTime, day.inTime + day.late, true)" />
        <text v-if="i % every === 0" :x="x(i)" :y="HEIGHT - 6" text-anchor="middle">{{ label(day.day) }}</text>
      </g>
    </svg>
    <div v-if="shown" class="tip" role="status" :style="{ left: `${Math.min(width - 80, Math.max(80, x(active!)))}px` }">
      <strong>{{ label(shown.day) }}</strong><br />{{ shown.inTime }} rechtzeitig<br />{{ shown.late }} zu spät
    </div>
  </div>
</template>

<style scoped>
.frame { position: relative; min-width: 0; }
svg { display: block; touch-action: pan-y; }
text { fill: var(--text-muted); font-size: 11px; font-variant-numeric: tabular-nums; }
.grid { stroke: var(--line); }
.good { fill: var(--in-time); }
.late { fill: var(--too-late); }
.faded path { opacity: 0.45; }
.tip { position: absolute; top: 0; translate: -50%; padding: 5px 9px; background: var(--brand-black); border: 1px solid var(--border); border-radius: var(--radius); pointer-events: none; white-space: nowrap; }
.tip strong { color: #fff; }
</style>
