<script setup lang="ts">
import { computed } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { change, formatUnit, type Figure } from '../insights'

/** Eine Kennzahl, auf Wunsch mit Vergleich und kleinem Verlauf. */
const props = defineProps<{ figure: Figure; against?: string; trail?: number[] }>()
const difference = computed(() => change(props.figure))
const path = computed(() => {
  const values = props.trail ?? []
  if (values.length < 2) return ''
  const low = Math.min(...values)
  const span = Math.max(...values) - low || 1
  return values.map((v, i) => `${i ? 'L' : 'M'}${((i / (values.length - 1)) * 100).toFixed(1)} ${(23 - ((v - low) / span) * 21).toFixed(1)}`).join('')
})
</script>

<template>
  <div class="box tile">
    <span class="muted">{{ figure.label }}</span>
    <strong>{{ formatUnit(figure.value, figure.unit) }}<small v-if="figure.unit === 'CREDITS'"> Credits</small></strong>
    <small v-if="difference" class="change" :class="difference.tone" :title="`${against ?? 'davor'}: ${formatUnit(figure.before, figure.unit)}`">
      <UiIcon v-if="difference.text !== 'unverändert'" :name="difference.up ? 'up' : 'down'" :size="12" /> {{ difference.text }} <span v-if="against" class="muted">{{ against }}</span>
    </small>
    <small v-if="figure.note" class="muted">{{ figure.note }}</small>
    <svg v-if="path" class="trail" viewBox="0 0 100 24" preserveAspectRatio="none" aria-hidden="true"><path :d="path" vector-effect="non-scaling-stroke" /></svg>
  </div>
</template>

<style scoped>
.tile { gap: 2px; align-content: start; padding: 10px 12px; }
strong { color: #fff; font-size: 22px; font-weight: 600; line-height: 1.2; overflow-wrap: anywhere; }
strong small { color: var(--text-muted); font-size: 13px; font-weight: 400; }
.good { color: #69db7c; }
.bad { color: #ff8787; }
.even { color: var(--text-muted); }
.trail { width: 100%; height: 24px; margin-top: 4px; }
.trail path { fill: none; stroke: #b3aea4; stroke-width: 1.5; }
</style>
