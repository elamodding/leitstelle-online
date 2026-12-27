<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import { MEDAL_GROUP, medalSeries, type MedalGroup } from '@/lib/medals'
import type { MedalProgress } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import MedalBadge from './MedalBadge.vue'

/** Eigene Auszeichnungen und wie weit es bis zu den übrigen ist. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const all = ref<MedalProgress[]>()
const failed = ref(false)
async function load() {
  failed.value = false
  all.value = await game.attempt(() => api.medals())
  failed.value = !all.value
}
onMounted(load)
const list = computed(() => medalSeries(all.value ?? []))
const steps = computed(() => list.value.flatMap((s) => s.steps))
const earned = computed(() => steps.value.filter((m) => m.earnedAt).length)
const search = ref('')
const filter = ref<MedalGroup | 'ALL' | 'EARNED'>('ALL')
const filters = computed(() => [['ALL', 'Alle'], ['EARNED', 'Verliehen'], ...Object.entries(MEDAL_GROUP).filter(([key]) => list.value.some((s) => s.group === key))] as [typeof filter.value, string][])
const shown = computed(() => {
  const text = search.value.trim().toLowerCase()
  return list.value.filter((s) => (filter.value === 'ALL' || (filter.value === 'EARNED' ? s.steps.some((m) => m.earnedAt) : s.group === filter.value))
    && (!text || s.steps.some((m) => `${m.medal.name} ${m.medal.text}`.toLowerCase().includes(text))))
})
/** Zuletzt verliehene Stufe. */
const last = (list: MedalProgress[]) => list.filter((m) => m.earnedAt).at(-1)
</script>

<template>
  <BaseDialog title="Auszeichnungen" wide @close="emit('close')">
    <div class="body">
      <p v-if="failed" class="empty">Die Auszeichnungen sind gerade nicht erreichbar. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
      <p v-else-if="!all" class="empty">Wird geladen.</p>
      <template v-else>
        <p><strong>{{ earned }} von {{ steps.length }}</strong> hast du schon. Neue verleiht das Spiel alle paar Minuten von selbst. Andere Spieler sehen sie in deinem Profil.
          <button v-if="game.me" class="btn btn-small" @click="game.dialog = { kind: 'player', id: game.me.id }">Mein Profil</button></p>
        <div class="tools">
          <input v-model="search" class="input" type="search" placeholder="Suchen, zum Beispiel Hochwasser" aria-label="Auszeichnungen durchsuchen" />
          <button v-for="[key, label] in filters" :key="key" type="button" class="btn btn-small" :aria-pressed="filter === key" @click="filter = key">{{ label }}</button>
        </div>
        <p v-if="!shown.length" class="empty">{{ filter === 'EARNED' && !search ? 'Noch keine. Die erste kommt schnell.' : 'Dazu gibt es keine Auszeichnung.' }}</p>
        <ul>
          <li v-for="series in shown" :key="series.key" :class="{ earned: !series.next }">
            <strong>{{ series.name }}</strong>
            <div class="steps">
              <span v-for="m in series.steps" :key="m.medal.key" role="img" :title="`${m.medal.name}: ${m.medal.text}${m.earnedAt ? `. Verliehen am ${formatDate(m.earnedAt)}` : ''}`" :aria-label="`${m.medal.name}, ${m.earnedAt ? 'verliehen' : 'noch offen'}`"><MedalBadge :medal="m.medal" :open="!m.earnedAt" :size="52" /></span>
            </div>
            <template v-if="series.next">
              <p class="muted">{{ series.next.medal.text }}</p>
              <div class="bar" role="progressbar" :aria-valuenow="Math.min(series.next.value, series.next.medal.target)" aria-valuemin="0" :aria-valuemax="series.next.medal.target" :aria-label="series.next.medal.name"><i :style="{ width: `${Math.min(100, (series.next.value / series.next.medal.target) * 100)}%` }" /></div>
              <small class="muted">{{ formatNumber(series.next.value) }} von {{ formatNumber(series.next.medal.target) }}{{ series.next.medal.credits ? `, bringt ${formatNumber(series.next.medal.credits)} Credits` : '' }}</small>
            </template>
            <p v-else class="muted">{{ last(series.steps)?.medal.text }}. Mehr geht nicht!</p>
            <p v-if="last(series.steps)" class="date">Zuletzt verliehen am {{ formatDate(last(series.steps)!.earnedAt!) }}</p>
          </li>
        </ul>
      </template>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 14px; padding: 18px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
li { padding: 12px; background: var(--surface-2); border-radius: var(--radius); }
li.earned { background: var(--surface-3); }
.steps { display: flex; gap: 4px; margin: 8px 0; }
.tools { display: flex; flex-wrap: wrap; gap: 6px; }
.tools .input { flex: 1 1 220px; }
strong { color: #fff; }
.date { margin-top: 4px; font-size: 13px; }
.bar { height: 5px; margin: 8px 0 3px; background: var(--surface-1, #111); border-radius: 3px; overflow: hidden; }
.bar i { display: block; height: 100%; background: var(--brand-red); }
</style>
