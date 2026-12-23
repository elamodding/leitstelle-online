<script setup lang="ts">
import { ref, watch } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import AllianceMenu from './AllianceMenu.vue'
import PlaceSearch from './PlaceSearch.vue'

const game = useGame()
/** Angezeigter Stand, zählt bei Änderungen kurz hoch oder runter. */
const shown = ref(game.me?.credits ?? 0)
let frame = 0

watch(() => game.me?.credits ?? 0, (target) => {
  cancelAnimationFrame(frame)
  const from = shown.value
  const start = performance.now()
  const step = (time: number) => {
    const share = Math.min(1, Math.max(0, (time - start) / 600))
    shown.value = Math.round(from + (target - from) * share)
    if (share < 1) frame = requestAnimationFrame(step)
  }
  frame = requestAnimationFrame(step)
})
</script>

<template>
  <header class="topbar">
    <span class="wordmark" aria-label="Leitstelle-Live">Leitstelle-<b>Live</b></span>
    <PlaceSearch class="search" />
    <span v-if="!game.connected" class="offline" role="status">Verbindung wird wiederhergestellt …</span>
    <div class="right">
      <button class="btn" title="Alarm- und Ausrückeordnung bearbeiten" @click="game.dialog = { kind: 'aao' }">AAO</button>
      <AllianceMenu />
      <button class="credits" title="Kontoauszug öffnen" @click="game.dialog = { kind: 'account' }">
        <strong>{{ formatNumber(shown) }}</strong> <span class="unit">Credits</span>
      </button>
      <span class="name">{{ game.me?.name }}</span>
      <button class="btn" @click="game.logout">Abmelden</button>
    </div>
  </header>
</template>

<style scoped>
.topbar { display: flex; align-items: center; gap: 16px; padding: 0 12px; height: 46px; background: var(--brand-black); border-bottom: 2px solid var(--brand-red); }
.wordmark { font: italic 800 21px var(--font-head); color: #fff; white-space: nowrap; }
.wordmark b { color: var(--brand-red); font-weight: inherit; }
.right { margin-left: auto; display: flex; align-items: center; gap: 14px; }
.credits { background: none; border: 0; padding: 4px 6px; border-radius: 4px; }
.credits:hover { background: var(--surface-3); }
.credits strong { font-size: 16px; color: #fff; font-variant-numeric: tabular-nums; }
.offline { color: var(--fms-3); }
@media (max-width: 700px) { .name, .unit { display: none; } .topbar { gap: 8px; } .right { gap: 6px; } .right .btn { padding: 5px 7px; } .wordmark { font-size: 16px; } }
@media (max-width: 520px) { .topbar { flex-wrap: wrap; height: auto; padding: 6px 12px; } .search { order: 1; flex: 1 0 100%; width: 100%; } }
</style>
