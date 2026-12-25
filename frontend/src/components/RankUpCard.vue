<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'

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
.card { position: fixed; z-index: 1200; top: 62px; left: 50%; translate: -50% 0; display: flex; align-items: center; gap: 14px; width: max-content; max-width: calc(100vw - 24px); padding: 12px 16px; border: 2px solid var(--rank); border-radius: 8px; background: linear-gradient(120deg, color-mix(in srgb, var(--rank) 25%, transparent), transparent 65%), var(--surface-2); box-shadow: 0 0 26px color-mix(in srgb, var(--rank) 55%, transparent), 0 8px 24px rgb(0 0 0 / 55%); }
.card strong { font-size: 20px; color: #fff; }
.icon { font-size: 40px; line-height: 1; }
.buttons { display: grid; gap: 6px; }
.card-enter-active, .card-leave-active { transition: opacity var(--calm), transform var(--calm) var(--ease); }
.card-enter-from, .card-leave-to { opacity: 0; transform: translateY(-16px) scale(0.96); }
</style>
