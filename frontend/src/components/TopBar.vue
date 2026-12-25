<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { canClaim } from '@/lib/events'
import { formatNumber } from '@/lib/format'
import AllianceMenu from './AllianceMenu.vue'
import PlaceSearch from './PlaceSearch.vue'
import RankChip from './RankChip.vue'

const game = useGame()
const staff = computed(() => !viewedPlayer && game.me !== undefined && game.me.role !== 'PLAYER')
/** Ein laufendes Event gibt der Leiste ein dezentes Muster. */
const theme = computed(() => {
  const active = game.runningEvents.find((e) => e.event.theme !== 'NONE')
  return active && `theme-${active.event.theme.toLowerCase().replace('_', '-')}`
})
/** Belohnungen, die bereitliegen. */
const rewards = computed(() => game.world.events.filter((e) => canClaim(e)).length)
/** Auf schmalen Bildschirmen stehen die Knöpfe in einem Menü. */
const open = ref(false)
const menu = useTemplateRef<HTMLDivElement>('menu')
const unread = computed(() => rewards.value + game.inboxUnread + game.world.unreadTickets + (game.newsUnread ? 1 : 0))
const outside = (event: MouseEvent) => {
  if (!menu.value?.contains(event.target as Node)) open.value = false
}
/** Das Untermenü des Verbunds hält das Menü offen, alles andere öffnet ein Fenster. */
function choose(event: MouseEvent) {
  if (!(event.target as Element).closest('[aria-expanded]')) open.value = false
}
onMounted(() => document.addEventListener('click', outside))
onBeforeUnmount(() => document.removeEventListener('click', outside))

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
    <div ref="menu" class="right" @keydown.esc="open = false">
      <RankChip />
      <button class="credits" data-guide="credits" title="Kontoauszug öffnen" :disabled="viewedPlayer !== undefined" @click="game.dialog = { kind: 'account' }">
        <strong>{{ formatNumber(shown) }}</strong> <span class="unit">Credits</span>
      </button>
      <button class="btn toggle" :data-guide="open ? undefined : 'menu-toggle'" :aria-expanded="open" aria-controls="menu" :aria-label="unread ? `Menü, ${unread} Neuigkeiten` : 'Menü'" @click="open = !open">
        Menü<span v-if="unread" class="badge">{{ unread }}</span>
      </button>
      <div id="menu" class="links" :class="{ open }" @click="choose">
        <button
          v-if="game.world.events.length" class="btn" :class="{ event: game.runningEvents.length }"
          :aria-label="rewards ? `Events, ${rewards} Belohnungen bereit` : 'Events'" @click="game.dialog = { kind: 'events' }"
        >
          Events<span v-if="rewards" class="badge">{{ rewards }}</span>
        </button>
        <button class="btn" data-guide="aao-open" title="Alarm- und Ausrückeordnung bearbeiten" @click="game.dialog = { kind: 'aao' }">AAO</button>
        <button class="btn" title="Hilfsfrist, Auslastung und Rangliste" @click="game.dialog = { kind: 'statistics' }">Statistik</button>
        <button v-if="game.has('graphicPacks') && !viewedPlayer" class="btn" title="Fahrzeuge, Symbole und Banner gestalten" @click="game.dialog = { kind: 'graphics' }">Grafikpacks</button>
        <AllianceMenu />
        <button class="btn" :aria-label="`Postfach, ${game.inboxUnread} ungelesen`" @click="game.dialog = { kind: 'inbox' }">
          Post<span v-if="game.inboxUnread" class="badge">{{ game.inboxUnread }}</span>
        </button>
        <button
          class="btn" data-guide="help" :aria-label="game.world.unreadTickets ? `Hilfe, ${game.world.unreadTickets} neue Antworten` : game.newsUnread ? 'Hilfe, Neuigkeiten ungelesen' : 'Hilfe'"
          @click="game.dialog = { kind: 'help', tab: game.world.unreadTickets ? 'tickets' : 'news' }"
        >
          Hilfe<span v-if="game.world.unreadTickets || game.newsUnread" class="badge">{{ game.world.unreadTickets || 'neu' }}</span>
        </button>
        <a v-if="staff" class="btn admin" href="/admin">Admin</a>
        <button class="link name" title="Einstellungen" :aria-label="`Einstellungen von ${game.me?.name}`" @click="game.dialog = { kind: 'settings' }"><span class="menu-label">Einstellungen: </span>{{ game.me?.name }}</button>
        <button class="btn" @click="game.logout">Abmelden</button>
      </div>
    </div>
  </header>
</template>

<style scoped>
.topbar { display: flex; align-items: center; gap: 16px; padding: 0 12px; height: 46px; background: var(--brand-black); border-bottom: 2px solid var(--brand-red); }
.wordmark { font: italic 800 21px var(--font-head); color: #fff; white-space: nowrap; }
.wordmark b { color: var(--brand-red); font-weight: inherit; }
.right { margin-left: auto; display: flex; align-items: center; gap: 14px; }
.credits { background: none; border: 0; padding: 4px 6px; border-radius: 4px; }
.credits:disabled { opacity: 1; cursor: default; }
.credits:hover:not(:disabled) { background: var(--surface-3); }
.credits strong { font-size: 16px; color: #fff; font-variant-numeric: tabular-nums; }
.badge { margin-left: 6px; padding: 0 5px; border-radius: 8px; background: var(--brand-red); color: #fff; font-size: 11px; font-weight: 600; }
.event, .event:hover { background: #2b7a3a; border-color: #40c057; color: #fff; font-weight: 600; }
/* Saisonale Muster, eigene Zeichnungen aus Verläufen. Sie bleiben dunkel, damit die Schrift lesbar ist. */
.theme-winter { background: radial-gradient(circle at 20% 30%, #ffffff40 1.5px, transparent 2px) 0 0 / 46px 23px, radial-gradient(circle at 70% 75%, #ffffff28 1px, transparent 1.5px) 0 0 / 31px 23px, #0a1a2b; }
.theme-new-year { background: radial-gradient(circle at 30% 40%, #ffd43b55 1.5px, transparent 2px) 0 0 / 53px 23px, radial-gradient(circle at 75% 60%, #e64980aa 1px, transparent 1.5px) 0 0 / 37px 23px, #14102a; }
.theme-carnival { background: radial-gradient(circle at 20% 30%, #ffd43b66 2px, transparent 2.5px) 0 0 / 43px 23px, radial-gradient(circle at 60% 70%, #22b8cf66 2px, transparent 2.5px) 0 0 / 37px 23px, #24102a; }
.theme-easter { background: radial-gradient(ellipse 4px 6px at 50% 50%, #94d82d38 95%, transparent) 0 0 / 52px 23px, #101f10; }
.theme-summer { background: linear-gradient(90deg, #00000000, #f59f0038), #1f1604; }
.theme-autumn { background: linear-gradient(45deg, transparent 46%, #e8590c3d 47% 53%, transparent 54%) 0 0 / 29px 23px, #1f1108; }
.theme-halloween { background: radial-gradient(circle at 50% 50%, #fd7e1440 4px, transparent 4.5px) 0 0 / 58px 23px, #180b1f; }
.theme-storm { background: repeating-linear-gradient(105deg, #a5d8ff1f 0 1px, transparent 1px 9px), #0d1620; }
.admin { color: inherit; text-decoration: none; }
.offline { color: var(--fms-3); }
.links { display: contents; }
.toggle, .menu-label { display: none; }
.credits, .badge { transition: background-color var(--quick); }
/* Am großen Bildschirm ist die Leiste eine Textzeile, Kästen gibt es erst beim Zeigen. */
@media (min-width: 1200px) {
  .right { gap: 2px; }
  .credits { margin-right: 10px; }
  .links :deep(.btn:not(.event)) { background: transparent; border-color: transparent; }
  .links :deep(.btn:not(.event):hover), .links :deep(.btn[aria-expanded='true']) { background: var(--surface-3); }
  .name { padding: 5px 10px; }
}
@media (max-width: 1199px) {
  .topbar { flex-wrap: wrap; gap: 6px 10px; height: auto; min-height: 50px; padding: 5px 10px; }
  .wordmark { font-size: 18px; }
  .search { flex: 1 1 120px; width: auto; }
  .offline { order: 1; flex: 1 0 100%; }
  .right { gap: 8px; position: relative; }
  .toggle { display: block; }
  .menu-label { display: inline; }
  .links { display: none; position: absolute; z-index: 1100; top: calc(100% + 6px); right: 0; width: min(280px, calc(100vw - 20px)); max-height: calc(100dvh - 70px); overflow: auto; padding: 6px; gap: 4px; background: var(--surface-3); border: 1px solid #4a4a4a; border-radius: 4px; box-shadow: 0 6px 18px rgb(0 0 0 / 50%); }
  .links.open { display: grid; animation: unfold var(--quick) var(--ease); }
  .links > * { min-height: 42px; padding: 8px 10px; text-align: left; }
  .links > .alliance { padding: 0; }
  a.admin { display: flex; align-items: center; }
}
@keyframes unfold { from { opacity: 0; transform: translateY(-6px); } }
@media (max-width: 520px) { .unit { display: none; } .wordmark { font-size: 0; } .wordmark b { font-size: 17px; } }
</style>
