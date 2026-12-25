<script setup lang="ts">
import { computed, onMounted, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import { nextRank, rankAt, rankProgress } from '@/lib/ranks'
import BaseDialog from './BaseDialog.vue'
import StaffTag from './StaffTag.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const points = computed(() => game.me?.rankPoints ?? 0)
const rank = computed(() => rankAt(game.world.ranks, points.value))
const next = computed(() => nextRank(game.world.ranks, points.value))
const progress = computed(() => rankProgress(game.world.ranks, points.value))
const place = computed(() => game.world.ranks.findIndex((r) => r.id === rank.value?.id) + 1)
const staff = computed(() => [...game.world.staffRanks].reverse())
const list = useTemplateRef<HTMLOListElement>('list')
onMounted(() => list.value?.querySelector('[aria-current]')?.scrollIntoView({ block: 'center' }))
</script>

<template>
  <BaseDialog title="Dein Rang" @close="emit('close')">
    <div v-if="rank" class="body">
      <section class="own" :style="{ '--rank': rank.color }">
        <span class="icon" aria-hidden="true">{{ rank.icon }}</span>
        <div>
          <p class="muted">Rang {{ place }} von {{ game.world.ranks.length }}</p>
          <h3>{{ rank.name }}</h3>
          <progress :value="progress" max="1" :aria-label="next ? `Fortschritt bis ${next.name}` : 'Höchster Rang erreicht'" />
          <p v-if="next">
            <strong>{{ formatNumber(points) }}</strong> Punkte, noch <strong>{{ formatNumber(next.points - points) }}</strong> bis {{ next.icon }} {{ next.name }}
          </p>
          <p v-else><strong>{{ formatNumber(points) }}</strong> Punkte. Höher geht es nicht, Glückwunsch!</p>
        </div>
      </section>
      <p class="muted">
        Jeder Credit, den du mit Einsätzen und Transporten verdienst, ist ein Punkt. Ausgeben kannst du Credits ohne Sorge: Punkte und Rang
        behältst du. Beim ersten Erreichen eines Rangs gibt es seine Prämie.
      </p>
      <ol ref="list">
        <li v-for="r in game.world.ranks" :key="r.id" :class="{ reached: r.points <= points }" :aria-current="r.id === rank.id || undefined" :style="{ '--rank': r.color }">
          <span class="icon" aria-hidden="true">{{ r.icon }}</span>
          <span class="name">{{ r.name }}<span v-if="r.points <= points" class="sr-only"> (erreicht)</span></span>
          <span class="num">ab {{ formatNumber(r.points) }}</span>
          <span class="num reward">{{ r.reward ? `+${formatNumber(r.reward)} Credits` : '–' }}</span>
        </li>
      </ol>
      <details v-if="staff.length">
        <summary>Ränge des Teams</summary>
        <p class="muted">An diesen Schildern erkennst du neben dem Namen, wer zum Team gehört. Das Team vergibt sie selbst, verdienen lassen sie sich nicht.</p>
        <div class="staff"><StaffTag v-for="s in staff" :key="s.role" :role="s.role" /></div>
      </details>
    </div>
  </BaseDialog>
</template>

<style scoped>
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; }
.body { display: grid; grid-template-columns: minmax(0, 1fr); gap: 12px; padding: 14px; }
.own { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: 16px; align-items: center; padding: 14px; border: 1px solid var(--rank); border-radius: var(--radius); background: linear-gradient(120deg, color-mix(in srgb, var(--rank) 22%, transparent), transparent 60%), var(--surface-2); }
.own > div { display: grid; gap: 5px; }
.own .icon { font-size: 46px; line-height: 1; }
.own h3 { font-size: 22px; color: #fff; }
progress { width: 100%; height: 10px; accent-color: var(--rank); }
ol { display: grid; margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 28px minmax(0, 1fr) auto 130px; gap: 10px; align-items: center; padding: 6px 10px; border-left: 3px solid transparent; border-bottom: 1px solid var(--line); color: var(--text-muted); }
li .icon { font-size: 18px; filter: grayscale(1); opacity: 0.6; }
li.reached { color: var(--text); border-left-color: var(--rank); }
li.reached .icon { filter: none; opacity: 1; }
li[aria-current] { background: var(--surface-3); color: #fff; font-weight: 600; }
.num { font-variant-numeric: tabular-nums; text-align: right; }
.staff { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
summary { cursor: pointer; }
@media (max-width: 560px) {
  .own .icon { font-size: 34px; }
  li { grid-template-columns: 26px minmax(0, 1fr) auto; gap: 0 8px; }
  .reward { grid-column: 2 / -1; font-size: 12px; font-weight: 400; }
}
</style>
