<script setup lang="ts">
import type { MissionContent } from '@/admin/types'
import { formatDuration, formatNumber } from '@/lib/format'
import OrgIcon from './OrgIcon.vue'

/** Ein Einsatz eines Spielers in einer Liste. Der Platz unten ist für Knöpfe. */
defineProps<{ data: MissionContent; line?: string; missing?: string[] }>()
</script>

<template>
  <li>
    <OrgIcon :org="data.org" :size="24" />
    <div>
      <h3>{{ data.keyword }}</h3>
      <p v-if="line" class="muted">{{ line }}</p>
      <p>{{ data.description }}</p>
      <p v-if="missing?.length" class="missing"><b>Dir fehlt:</b> {{ missing.join(', ') }}</p>
      <div class="row"><slot /></div>
    </div>
    <span class="pay"><strong>{{ formatNumber(data.credits) }}</strong> Credits<small class="muted">{{ formatDuration(data.durationSeconds || 0) }}</small></span>
  </li>
</template>

<style scoped>
li { display: grid; grid-template-columns: 30px minmax(0, 1fr) auto; gap: 10px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--border); border-radius: var(--radius); }
li > :first-child { align-self: start; }
li > div { display: grid; gap: 4px; min-width: 0; }
h3, p { margin: 0; overflow-wrap: anywhere; }
h3 { font-size: 17px; }
.missing { color: #ffb86b; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 4px; }
.pay { display: grid; justify-items: end; align-content: start; font-size: 13px; font-variant-numeric: tabular-nums; }
.pay strong { font-size: 17px; }
@media (max-width: 560px) { li { grid-template-columns: 26px minmax(0, 1fr); } .pay { grid-column: 2; display: flex; gap: 6px; align-items: baseline; } }
</style>
