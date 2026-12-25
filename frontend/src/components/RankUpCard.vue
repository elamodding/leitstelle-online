<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import ConfettiBurst from './ConfettiBurst.vue'

/** Glückwunsch nach einer Beförderung. Verdeckt nichts Wichtiges und geht von allein wieder. */
const SHOWN_MS = 12_000
const game = useGame()
/** Über einem offenen Fenster wäre die Karte nicht bedienbar, deshalb wartet sie. */
const rank = computed(() => (game.dialog ? undefined : game.world.ranks.find((r) => r.id === game.promotion?.rankId)))
let timer: ReturnType<typeof setTimeout> | undefined
watch(rank, (shown) => {
  clearTimeout(timer)
  if (shown) timer = setTimeout(() => (game.promotion = undefined), SHOWN_MS)
}, { immediate: true })
onBeforeUnmount(() => clearTimeout(timer))

function open() {
  game.promotion = undefined
  game.dialog = { kind: 'ranks' }
}
</script>

<template>
  <Transition name="card">
    <aside v-if="rank" class="card" role="status" :style="{ '--rank': rank.color }">
      <ConfettiBurst />
      <span class="icon" aria-hidden="true">{{ rank.icon }}</span>
      <div>
        <p class="muted">Du bist aufgestiegen!</p>
        <strong>{{ rank.name }}</strong>
        <p v-if="game.promotion?.reward">Prämie: {{ formatNumber(game.promotion.reward) }} Credits</p>
      </div>
      <div class="buttons">
        <button class="btn btn-small" @click="open">Alle Ränge</button>
        <button class="btn btn-small" @click="game.promotion = undefined">Schließen</button>
      </div>
    </aside>
  </Transition>
</template>

<style scoped>
.card { position: fixed; z-index: 1200; top: 62px; left: 50%; translate: -50% 0; display: flex; align-items: center; gap: 14px; width: max-content; max-width: calc(100vw - 24px); padding: 12px 16px; border: 2px solid var(--rank); border-radius: var(--radius); box-shadow: var(--shadow); isolation: isolate; }
.card::before { content: ''; position: absolute; inset: 0; z-index: -1; background: var(--surface-2); }
.card strong { color: #fff; font: 700 24px/1.2 var(--font-head); }
.icon { font-size: 40px; line-height: 1; }
.buttons { display: grid; gap: 6px; }
.card-enter-active, .card-leave-active { transition: opacity var(--calm), transform var(--calm) var(--ease); }
.card-enter-from, .card-leave-to { opacity: 0; transform: translateY(-16px) scale(0.96); }
</style>
