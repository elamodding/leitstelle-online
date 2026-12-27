<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatUnit, type Chart } from '../insights'

/** Wochentag und Stunde: je kräftiger das Feld, desto mehr war los. */
const props = defineProps<{ chart: Chart }>()
const active = ref<[number, number]>()
const top = computed(() => Math.max(0, ...props.chart.series.flatMap((s) => s.values.map((v) => v ?? 0))))
const strength = (value: number | null) => (top.value && value ? 0.12 + 0.88 * (value / top.value) : 0)
const text = computed(() => {
  if (!active.value) return `Am meisten: ${formatUnit(top.value, props.chart.unit)}`
  const [day, hour] = active.value
  return `${props.chart.series[day]!.name}, ${hour} bis ${hour + 1} Uhr: ${formatUnit(props.chart.series[day]!.values[hour], props.chart.unit)}`
})
</script>

<template>
  <p v-if="!top" class="empty">In diesem Zeitraum gibt es nichts zu zeigen.</p>
  <div v-else class="grid" @pointerleave="active = undefined">
    <template v-for="(s, day) in chart.series" :key="s.name">
      <span class="day">{{ s.name.slice(0, 2) }}</span>
      <span
        v-for="(value, hour) in s.values" :key="hour" class="cell" :class="{ on: active?.[0] === day && active[1] === hour }"
        @pointerenter="active = [day, hour]" @pointerdown="active = [day, hour]"
      ><span :style="{ opacity: strength(value) }" /></span>
    </template>
    <span />
    <span v-for="hour in 24" :key="hour" class="hour">{{ (hour - 1) % 6 === 0 ? hour - 1 : '' }}</span>
  </div>
  <p v-if="top" class="muted" role="status">{{ text }}</p>
</template>

<style scoped>
.grid { display: grid; grid-template-columns: 26px repeat(24, minmax(0, 1fr)); gap: 2px; }
.day { color: var(--text-muted); font-size: 12px; line-height: 22px; }
.cell { height: 22px; border-radius: 2px; background: var(--surface-3); }
.cell span { display: block; height: 100%; border-radius: 2px; background: #e8646a; }
.on { outline: 2px solid #fff; }
.hour { color: var(--text-muted); font-size: 11px; white-space: nowrap; }
p { margin: 0; }
</style>
