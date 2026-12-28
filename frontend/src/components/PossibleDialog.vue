<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration, formatNumber } from '@/lib/format'
import { ORGS } from '@/lib/orgs'
import type { Org, PossibleFilter, PossibleMission, PossiblePage } from '@/lib/types'
import { WEATHER_LABEL } from '@/lib/weather'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'

/** Alle Einsätze, die es gibt, mit dem, was für sie noch fehlt. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const filter = ref<PossibleFilter>('READY')
const org = ref('')
const text = ref('')
const page = ref<PossiblePage>()
const entries = ref<PossibleMission[]>([])
const loading = ref(false)
const orgs = (Object.keys(ORGS) as Org[]).filter((o) => game.vehicleTypes.some((t) => t.active && t.org === o)).map((key) => ({ key, label: ORGS[key].name }))
let run = 0
let timer: ReturnType<typeof setTimeout> | undefined

async function load(more = false) {
  const id = ++run
  loading.value = true
  const result = await game.attempt(() => api.possibleMissions(filter.value, org.value, text.value.trim(), more ? entries.value.length : 0))
  if (id !== run) return
  loading.value = false
  if (!result) return
  page.value = result
  entries.value = more ? [...entries.value, ...result.entries] : result.entries
}
watch([filter, org], () => void load(), { immediate: true })
watch(text, () => {
  clearTimeout(timer)
  timer = setTimeout(() => void load(), 300)
})
onBeforeUnmount(() => {
  run++
  clearTimeout(timer)
})
const tabs = [
  { key: 'READY', label: 'Schon möglich', count: 'ready' },
  { key: 'NEAR', label: 'Fast geschafft', count: 'near' },
  { key: 'ALL', label: 'Alle', count: 'all' },
] as const
</script>

<template>
  <BaseDialog title="Mögliche Einsätze" wide @close="emit('close')">
    <div class="tabs" role="group" aria-label="Auswahl">
      <button v-for="t in tabs" :key="t.key" :aria-pressed="filter === t.key" @click="filter = t.key"><strong>{{ t.label }}</strong>{{ page ? formatNumber(page[t.count]) : ' ' }}</button>
    </div>
    <div class="tools">
      <input v-model="text" class="input" type="search" placeholder="Einsatz suchen" aria-label="Einsatz suchen" />
      <select v-model="org" class="input" aria-label="Organisation"><option value="">Alle Organisationen</option><option v-for="o in orgs" :key="o.key" :value="o.key">{{ o.label }}</option></select>
    </div>
    <p v-if="filter === 'NEAR'" class="muted hint">Hier fehlen dir höchstens zwei Dinge.</p>
    <ul :aria-busy="loading">
      <li v-for="m in entries" :key="m.key" :class="{ ready: !m.missing.length }">
        <OrgIcon :org="m.org" :size="24" />
        <div>
          <h3>{{ m.keyword }} <span v-if="m.holiday" class="festive">Nur jetzt: {{ m.holiday }}</span></h3>
          <p>{{ m.description }}</p>
          <p class="muted">{{ [...m.needs, m.patients ? `bis ${m.patients} Verletzte` : '', m.prisoners ? `bis ${m.prisoners} Festnahmen` : '', m.weather.length ? `nur bei ${m.weather.map((w) => WEATHER_LABEL[w]).join(', ')}` : ''].filter(Boolean).join(' · ') }}</p>
          <p v-if="m.missing.length" class="missing"><b>Dir fehlt:</b> {{ m.missing.join(', ') }}</p>
        </div>
        <span class="pay"><strong>{{ formatNumber(m.credits) }}</strong> Credits<small class="muted">{{ formatDuration(m.durationSeconds) }}</small></span>
      </li>
    </ul>
    <p v-if="page && !entries.length" class="muted hint">{{ filter === 'READY' && !text && !org ? 'Noch keiner. Unter „Fast geschafft“ siehst du, was am schnellsten geht.' : 'Dazu gibt es keinen Einsatz.' }}</p>
    <button v-if="page && entries.length < page.total" class="btn more" :disabled="loading" @click="load(true)">Mehr zeigen ({{ formatNumber(page.total - entries.length) }})</button>
  </BaseDialog>
</template>

<style scoped>
.tabs { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); border-bottom: 1px solid var(--line); }
.tabs button { display: grid; gap: 2px; padding: 11px 6px 9px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); font-size: 13px; }
.tabs strong { font: 600 17px var(--font-head); }
.tabs button:hover { background: var(--surface-2); }
.tabs [aria-pressed='true'] { border-bottom-color: var(--brand-red); color: #fff; }
.tools { display: flex; flex-wrap: wrap; gap: 8px; padding: 12px 14px 4px; }
.tools input { flex: 1 1 220px; }
.tools select { flex: 0 1 240px; }
.hint { margin: 8px 14px; }
ul { display: grid; gap: 6px; margin: 8px 14px; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 30px minmax(0, 1fr) auto; gap: 10px; padding: 10px 12px; background: var(--surface-2); border-left: 3px solid var(--border); border-radius: var(--radius); content-visibility: auto; contain-intrinsic-size: auto 96px; }
.ready { border-left-color: #69db7c; }
li div { display: grid; gap: 4px; min-width: 0; }
h3, p { margin: 0; }
h3 { font-size: 17px; }
.missing { color: #ffb86b; }
.festive { display: inline-block; padding: 1px 8px; border: 1px solid #ffd43b; border-radius: var(--radius); color: #ffd43b; font: 13px var(--font-body); vertical-align: 2px; }
.pay { display: grid; justify-items: end; align-content: start; font-size: 13px; font-variant-numeric: tabular-nums; }
.pay strong { font-size: 17px; }
.more { display: block; margin: 4px auto 14px; }
@media (max-width: 560px) { li { grid-template-columns: 26px minmax(0, 1fr); } .pay { grid-column: 2; display: flex; gap: 6px; align-items: baseline; } .tabs strong { font-size: 15px; } }
</style>
