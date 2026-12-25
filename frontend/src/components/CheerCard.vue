<script setup lang="ts">
import { onBeforeUnmount, watch } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import ConfettiBurst from './ConfettiBurst.vue'

/** Glückwunsch zu einem erreichten Ziel. Er wartet, bis kein Fenster mehr offen ist, und geht von allein wieder. */
const SHOWN_MS = 9000
const game = useGame()
let timer: ReturnType<typeof setTimeout> | undefined
watch(() => (game.dialog || game.promotion ? undefined : game.cheer), (shown) => {
  clearTimeout(timer)
  if (shown) timer = setTimeout(() => (game.cheer = undefined), SHOWN_MS)
}, { immediate: true })
onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <Transition name="cheer">
    <aside v-if="game.cheer && !game.dialog && !game.promotion" :key="game.cheer.title + game.cheer.text" class="cheer" role="status">
      <ConfettiBurst />
      <svg class="tick" viewBox="0 0 40 40" width="44" height="44" aria-hidden="true"><path d="M8 21l8 8 16-18" pathLength="1" /></svg>
      <div>
        <strong>{{ game.cheer.title }}</strong>
        <p>{{ game.cheer.text }}</p>
        <p v-if="game.cheer.credits" class="credits">+{{ formatNumber(game.cheer.credits) }} Credits</p>
      </div>
      <button class="btn btn-small" @click="game.cheer = undefined">Weiter</button>
    </aside>
  </Transition>
</template>

<style scoped>
.cheer { position: fixed; z-index: 1300; top: 30%; left: 50%; translate: -50% 0; display: flex; align-items: center; gap: 16px; width: max-content; max-width: min(520px, calc(100vw - 24px)); padding: 16px 18px; background: var(--surface-2); border: 1px solid var(--border); box-shadow: var(--shadow); isolation: isolate; }
.cheer::before { content: ''; position: absolute; inset: 0; z-index: -1; background: var(--surface-2); }
strong { color: #fff; font: 700 22px/1.2 var(--font-head); }
.credits { margin-top: 4px; color: #69db7c; font-size: 18px; font-weight: 600; }
.tick { flex: none; background: var(--mission-working); }
.tick path { fill: none; stroke: #fff; stroke-width: 5; stroke-dasharray: 1; animation: draw 0.5s 0.15s var(--ease) both; }
@keyframes draw { from { stroke-dashoffset: 1; } to { stroke-dashoffset: 0; } }
.cheer-enter-active { transition: opacity var(--calm), transform 0.35s cubic-bezier(0.2, 1.4, 0.4, 1); }
.cheer-leave-active { transition: opacity var(--calm), transform var(--calm) var(--ease); }
.cheer-enter-from { opacity: 0; transform: scale(0.85); }
.cheer-leave-to { opacity: 0; transform: translateY(-14px); }
@media (max-width: 520px) { .cheer { width: calc(100vw - 24px); flex-wrap: wrap; } .cheer > div { flex: 1 1 200px; } .cheer .btn { flex: 1 0 100%; min-height: 42px; } }
</style>
