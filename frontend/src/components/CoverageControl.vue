<script setup lang="ts">
import { bandLabels, MAX_COVERAGE_MINUTES } from '@/lib/coverage'
import { ORG_NAMES } from '@/lib/orgs'
import type { Org } from '@/lib/types'

/** Einstellungen und Legende der Abdeckungskarte. */
defineProps<{ loading: boolean; empty: boolean; failed: boolean }>()
const minutes = defineModel<number>('minutes', { required: true })
const org = defineModel<Org | ''>('org', { required: true })
</script>

<template>
  <section class="coverage" aria-label="Gebietsabdeckung">
    <div class="row">
      <label>Erreichbar in <select v-model.number="minutes" class="input"><option v-for="m in MAX_COVERAGE_MINUTES" :key="m" :value="m">{{ m }} min</option></select></label>
      <label>mit <select v-model="org" class="input"><option value="">allen Fahrzeugen</option><option v-for="(name, key) in ORG_NAMES" :key="key" :value="key">{{ name }}</option></select></label>
    </div>
    <ul>
      <li v-for="band in bandLabels(minutes)" :key="band.color"><i :style="{ background: band.color }" /> {{ band.label }}</li>
    </ul>
    <p class="muted" role="status">
      {{ failed ? 'Die Abdeckung lässt sich gerade nicht berechnen.' : loading ? 'Wird berechnet …' : empty ? 'Kein Fahrzeug steht einsatzbereit auf einer Wache.' : 'Nur Fahrzeuge, die jetzt einsatzbereit auf der Wache stehen.' }}
    </p>
  </section>
</template>

<style scoped>
.coverage { position: absolute; z-index: 1000; left: 10px; bottom: 34px; max-width: calc(100% - 20px); display: grid; gap: 6px; padding: 8px 12px; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); }
.row, ul { display: flex; flex-wrap: wrap; gap: 4px 12px; margin: 0; padding: 0; list-style: none; }
li { display: flex; align-items: center; gap: 5px; font-variant-numeric: tabular-nums; }
i { width: 14px; height: 14px; border-radius: 2px; border: 1px solid rgb(255 255 255 / 45%); }
.input { padding: 3px 5px; }
</style>
