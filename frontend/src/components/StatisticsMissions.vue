<script setup lang="ts">
import { computed } from 'vue'
import { ORG_NAMES } from '@/lib/orgs'
import type { Activity } from '@/lib/types'
import BarChart from './BarChart.vue'
import BarList from './BarList.vue'

const props = defineProps<{ data: Activity }>()
const NONE = 'In diesem Zeitraum gab es noch keinen.'
const hours = computed(() => props.data.hours.map((value, h) => ({ label: `${h} Uhr`, name: `${h} bis ${h + 1} Uhr`, value })))
const orgs = computed(() => props.data.orgs.map((o) => ({ name: ORG_NAMES[o.name], count: o.count })))
</script>

<template>
  <BarChart title="Wann deine Einsätze eingehen" unit="Einsätze" :bars="hours" />
  <div class="pair">
    <BarList title="Einsätze nach Organisation" :rows="orgs" :empty="NONE" />
    <BarList title="Häufigste Einsätze" :rows="data.keywords" :empty="NONE" />
  </div>
  <BarList title="Meistgefahrene Fahrzeuge" :rows="data.vehicles" empty="In diesem Zeitraum ist noch kein Fahrzeug an einem Einsatz angekommen." />
</template>

<style scoped>
.pair { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); gap: 22px; }
</style>
