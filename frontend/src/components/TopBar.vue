<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { canClaim } from '@/lib/events'
import { formatNumber } from '@/lib/format'
import PlaceSearch from './PlaceSearch.vue'
import RankChip from './RankChip.vue'

/** Auf schmalen Bildschirmen öffnet der Knopf hier das Hauptmenü. */
const open = defineModel<boolean>('open', { required: true })
const game = useGame()
/** Ein laufendes Event gibt der Leiste ein dezentes Muster. */
const theme = computed(() => {
  const active = game.runningEvents.find((e) => e.event.theme !== 'NONE')
  return active && `theme-${active.event.theme.toLowerCase().replace('_', '-')}`
})
const unread = computed(() => game.world.events.filter((e) => canClaim(e)).length + game.inboxUnread + game.world.unreadTickets + (game.newsUnread ? 1 : 0))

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
  <header class="topbar" :class="theme">
    <span class="wordmark" aria-label="Leitstelle-Live">Leitstelle-<b>Live</b></span>
    <PlaceSearch class="search" data-guide="place-search" />
    <span v-if="!game.connected" class="offline" role="status">Verbindung wird wiederhergestellt …</span>
    <div class="right">
      <RankChip />
      <button class="credits" data-guide="credits" title="Kontoauszug öffnen" :disabled="viewedPlayer !== undefined" @click="game.dialog = { kind: 'account' }">
        <strong>{{ formatNumber(shown) }}</strong> <span class="unit">Credits</span>
      </button>
      <button class="btn menu-toggle" :data-guide="open ? undefined : 'menu-toggle'" :aria-expanded="open" aria-controls="menu" @keydown.esc="open = false" :aria-label="unread ? `Menü, ${unread} Neuigkeiten` : 'Menü'" @click="open = !open">
        Menü<span v-if="unread" class="badge">{{ unread }}</span>
      </button>
    </div>
  </header>
</template>

<style scoped>
.topbar { display: flex; align-items: center; gap: 18px; padding: 8px 14px 0 18px; }
.topbar[class*='theme-'] { padding-bottom: 8px; }
.wordmark { font: italic 800 21px var(--font-head); color: #fff; white-space: nowrap; }
.wordmark b { color: #ff6b6f; font-weight: inherit; }
.right { margin-left: auto; display: flex; align-items: center; gap: 8px; }
.credits { padding: 6px 12px; background: var(--surface-1); border: 1px solid var(--line); border-radius: 20px; transition: background-color var(--quick); }
.credits:disabled { opacity: 1; cursor: default; }
.credits:hover:not(:disabled) { background: var(--surface-3); }
.credits strong { font-size: 16px; color: #fff; font-variant-numeric: tabular-nums; }
.badge { margin-left: 6px; padding: 0 5px; border-radius: 8px; background: var(--brand-red); color: #fff; font-size: 11px; font-weight: 600; }
/* Saisonale Muster, eigene Zeichnungen aus Verläufen. Sie bleiben dunkel, damit die Schrift lesbar ist. */
.theme-winter { background: radial-gradient(circle at 20% 30%, #ffffff40 1.5px, transparent 2px) 0 0 / 46px 23px, radial-gradient(circle at 70% 75%, #ffffff28 1px, transparent 1.5px) 0 0 / 31px 23px, #0a1a2b; }
.theme-new-year { background: radial-gradient(circle at 30% 40%, #ffd43b55 1.5px, transparent 2px) 0 0 / 53px 23px, radial-gradient(circle at 75% 60%, #e64980aa 1px, transparent 1.5px) 0 0 / 37px 23px, #14102a; }
.theme-carnival { background: radial-gradient(circle at 20% 30%, #ffd43b66 2px, transparent 2.5px) 0 0 / 43px 23px, radial-gradient(circle at 60% 70%, #22b8cf66 2px, transparent 2.5px) 0 0 / 37px 23px, #24102a; }
.theme-easter { background: radial-gradient(ellipse 4px 6px at 50% 50%, #94d82d38 95%, transparent) 0 0 / 52px 23px, #101f10; }
.theme-summer { background: linear-gradient(90deg, #00000000, #f59f0038), #1f1604; }
.theme-autumn { background: linear-gradient(45deg, transparent 46%, #e8590c3d 47% 53%, transparent 54%) 0 0 / 29px 23px, #1f1108; }
.theme-halloween { background: radial-gradient(circle at 50% 50%, #fd7e1440 4px, transparent 4.5px) 0 0 / 58px 23px, #180b1f; }
.theme-storm { background: repeating-linear-gradient(105deg, #a5d8ff1f 0 1px, transparent 1px 9px), #0d1620; }
.offline { color: var(--fms-3); }
.menu-toggle { display: none; }
@media (max-width: 1199px) {
  .topbar { flex-wrap: wrap; gap: 6px 10px; padding: 7px 10px; }
  .wordmark { font-size: 18px; }
  .search { flex: 1 1 70px; min-width: 0; width: auto; }
  .offline { order: 1; flex: 1 0 100%; }
  .menu-toggle { display: block; }
}
@media (max-width: 520px) { .unit { display: none; } .wordmark { font-size: 0; } .wordmark b { font-size: 17px; } .credits { padding-inline: 9px; } }
</style>
