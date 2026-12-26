<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { formatNumber } from '@/lib/format'
import { formatAxis, ticksFor } from '@/lib/scale'

/** Eine Reihe von Werten über Tage oder Stunden. `value` fehlt, wo nichts gemessen wurde. */
const props = defineProps<{ title: string; unit: string; bars: { label: string; name?: string; value?: number }[] }>()
const HEIGHT = 160
const PAD = { left: 44, right: 8, top: 8, bottom: 22 }

const frame = useTemplateRef<HTMLDivElement>('frame')
const width = ref(600)
const active = ref<number>()
const table = ref(false)
let observer: ResizeObserver | undefined
onMounted(() => {
  observer = new ResizeObserver(([entry]) => (width.value = Math.max(240, entry!.contentRect.width)))
  observer.observe(frame.value!)
})
onBeforeUnmount(() => observer?.disconnect())

const ticks = computed(() => ticksFor(0, Math.max(...props.bars.map((b) => b.value ?? 0))))
const baseline = HEIGHT - PAD.bottom
const slot = computed(() => (width.value - PAD.left - PAD.right) / props.bars.length)
const barWidth = computed(() => Math.min(24, Math.max(3, slot.value - 2)))
const x = (i: number) => PAD.left + (i + 0.5) * slot.value
const y = (value: number) => baseline - (value / ticks.value.at(-1)!) * (baseline - PAD.top)
/** Bei vielen Werten nur jeden n-ten beschriften. */
const every = computed(() => Math.ceil(props.bars.length / Math.max(1, Math.floor((width.value - PAD.left) / 52))))
const shown = computed(() => (active.value === undefined ? undefined : props.bars[active.value]))
const text = (value?: number) => (value === undefined ? 'nicht gemessen' : `${formatNumber(value)} ${props.unit}`)

function bar(i: number, value: number): string {
  const w = barWidth.value
  const height = Math.max(1, baseline - y(value))
  const r = Math.min(4, w / 2, height)
  return `M${x(i) - w / 2} ${baseline}v${-(height - r)}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}v${height - r}Z`
}
function move(delta: number) {
  active.value = Math.min(props.bars.length - 1, Math.max(0, (active.value ?? props.bars.length) + delta))
}
function point(event: PointerEvent) {
  const box = (event.currentTarget as Element).getBoundingClientRect()
  active.value = Math.min(props.bars.length - 1, Math.max(0, Math.floor((event.clientX - box.left - PAD.left) / slot.value)))
}
</script>

<template>
  <section>
    <header><h3>{{ title }}</h3><button class="btn btn-small" :aria-pressed="table" :aria-label="`${title} als Tabelle`" @click="table = !table">Tabelle</button></header>
    <table v-if="table" class="table">
      <tbody><tr v-for="b in bars" :key="b.label"><td>{{ b.name ?? b.label }}</td><td class="num">{{ text(b.value) }}</td></tr></tbody>
    </table>
    <div v-show="!table" ref="frame" class="frame">
      <svg
        :width="width" :height="HEIGHT" role="group" :aria-label="title" tabindex="0"
        @pointermove="point" @pointerleave="active = undefined" @blur="active = undefined" @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)"
      >
        <g v-for="tick in ticks" :key="tick">
          <line class="grid" :x1="PAD.left" :x2="width - PAD.right" :y1="y(tick)" :y2="y(tick)" />
          <text :x="PAD.left - 6" :y="y(tick) + 4" text-anchor="end">{{ formatAxis(tick, ticks.at(-1)!) }}</text>
        </g>
        <g v-for="(b, i) in bars" :key="b.label" :class="{ faded: active !== undefined && active !== i }">
          <path v-if="b.value" :d="bar(i, b.value)" />
          <text v-if="i % every === 0" :x="x(i)" :y="HEIGHT - 6" text-anchor="middle">{{ b.label }}</text>
        </g>
      </svg>
      <div v-if="shown" class="tip" role="status" :style="{ left: `${Math.min(width - 80, Math.max(80, x(active!)))}px` }"><strong>{{ shown.name ?? shown.label }}</strong><br />{{ text(shown.value) }}</div>
    </div>
  </section>
</template>

<style scoped>
section { min-width: 0; }
header { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 8px; }
h3 { font-size: 16px; }
.frame { position: relative; min-width: 0; }
svg { display: block; touch-action: pan-y; }
text { fill: var(--text-muted); font-size: 11px; font-variant-numeric: tabular-nums; }
.grid { stroke: var(--line); }
path { fill: #b3aea4; }
.faded path { opacity: 0.45; }
.tip { position: absolute; top: 0; translate: -50%; padding: 5px 9px; background: var(--brand-black); border: 1px solid var(--border); border-radius: var(--radius); pointer-events: none; white-space: nowrap; }
.tip strong { color: #fff; }
</style>
