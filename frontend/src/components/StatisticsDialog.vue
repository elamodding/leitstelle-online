<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import type { Activity, Statistics } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import OnlinePanel from './OnlinePanel.vue'
import StatisticsMissions from './StatisticsMissions.vue'
import StatisticsOverview from './StatisticsOverview.vue'
import StatisticsRanking from './StatisticsRanking.vue'
import StatisticsResponse from './StatisticsResponse.vue'

type Tab = 'overview' | 'missions' | 'response' | 'ranking' | 'online'
const PERIODS = [{ days: 1, label: '24 Stunden' }, { days: 7, label: '7 Tage' }, { days: 30, label: '30 Tage' }] as const

const props = defineProps<{ start?: 'online' }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const tab = ref<Tab>(props.start ?? 'overview')
const tabs = computed(() => ([
  { key: 'overview', label: 'Übersicht' }, { key: 'missions', label: 'Einsätze' }, { key: 'response', label: 'Hilfsfrist' }, { key: 'ranking', label: 'Rangliste' },
  { key: 'online', label: 'Online' },
] as const).filter((t) => t.key !== 'online' || (game.has('onlineList') && !viewedPlayer)))
const days = ref<1 | 7 | 30>(7)
const statistics = ref<Statistics>()
const activity = ref<Activity>()
const failed = ref(false)
let request = 0

/** Jede Hälfte erst, wenn ein Reiter sie braucht. */
const active = computed(() => tab.value === 'overview' || tab.value === 'missions')
async function load() {
  if (tab.value === 'online' || (active.value ? activity : statistics).value) return
  const current = ++request
  const both = active.value
  failed.value = false
  const result = await game.attempt(async () => (both ? { activity: await api.activity(days.value) } : { statistics: await api.statistics(days.value) }))
  if (current !== request) return
  if (result && 'activity' in result) activity.value = result.activity
  else if (result) statistics.value = result.statistics
  failed.value = !result
}
watch(days, () => {
  activity.value = undefined
  statistics.value = undefined
})
watch([days, tab], load, { immediate: true })
</script>

<template>
  <BaseDialog title="Statistik" @close="emit('close')">
    <nav aria-label="Bereich">
      <button v-for="t in tabs" :key="t.key" :aria-pressed="tab === t.key" @click="tab = t.key">{{ t.label }}</button>
    </nav>
    <div class="body">
      <div v-if="tab !== 'online'" class="period" role="group" aria-label="Zeitraum">
        <button v-for="p in PERIODS" :key="p.days" class="btn btn-small" :aria-pressed="days === p.days" @click="days = p.days">{{ p.label }}</button>
      </div>
      <OnlinePanel v-if="tab === 'online'" />
      <StatisticsOverview v-else-if="tab === 'overview' && activity" :data="activity" :days="days" />
      <StatisticsMissions v-else-if="tab === 'missions' && activity" :data="activity" />
      <StatisticsResponse v-else-if="tab === 'response' && statistics" :data="statistics" />
      <StatisticsRanking v-else-if="tab === 'ranking' && statistics" :data="statistics" />
      <p v-else-if="failed" class="empty">Die Statistik ist gerade nicht erreichbar. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
      <p v-else class="empty">Wird geladen …</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
nav { display: flex; overflow-x: auto; border-bottom: 1px solid var(--line); }
nav button { flex: none; padding: 10px 14px; background: none; border: 0; border-bottom: 3px solid transparent; }
nav button[aria-pressed='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.period { display: flex; flex-wrap: wrap; gap: 4px; }
.period button[aria-pressed='true'] { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.body { --in-time: #b3aea4; --too-late: #d95926; display: grid; grid-template-columns: minmax(0, 1fr); gap: 22px; padding: 14px; }
@media (max-width: 520px) { nav button { padding-inline: 9px; font-size: 14px; } }
</style>
