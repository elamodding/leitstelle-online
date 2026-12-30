<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { canClaim } from '@/lib/events'
import { formatFactor, formatMinutes, formatNumber } from '@/lib/format'
import { codeOpen, offerFor } from '@/weeklyCode'
import { isRunning, KIND_SHORT, readyRewards } from '@/lib/rewards'
import { showsTrim } from '@/lib/quality'
import { decoration } from '@/lib/season'
import ChristmasTrim from './ChristmasTrim.vue'
import HolidayTrim from './HolidayTrim.vue'
import PlaceSearch from './PlaceSearch.vue'
import RankChip from './RankChip.vue'
import WeatherBadge from './WeatherBadge.vue'

/** Auf schmalen Bildschirmen öffnet der Knopf hier das Hauptmenü. */
const open = defineModel<boolean>('open', { required: true })
const game = useGame()
/** Ein laufendes Event gibt der Leiste ein dezentes Muster. */
const theme = computed(() => {
  const active = game.runningEvents.find((e) => e.event.theme !== 'NONE')
  return active && `theme-${active.event.theme.toLowerCase().replace('_', '-')}`
})
const decorated = computed(() => (game.holiday?.decoration && decoration.on.value && showsTrim.value ? game.holiday.key : undefined))
/** Laufende Booster, je Art der stärkste. */
const boosts = computed(() => {
  const running = game.world.rewards.active.filter((b) => isRunning(b, game.now)).sort((a, b) => b.factor - a.factor)
  return running.filter((b, i) => running.findIndex((x) => x.kind === b.kind) === i)
})
const rest = (iso: string) => {
  const seconds = (new Date(iso).getTime() - game.now) / 1000
  return seconds >= 3600 ? `${Math.floor(seconds / 3600)} Std.` : formatMinutes(Math.max(0, seconds))
}
const unread = computed(() => game.me?.session ? 0 : readyRewards(game.world.rewards, game.now) + game.world.events.filter((e) => canClaim(e)).length + game.inboxUnread + game.world.unreadTickets + (game.newsUnread ? 1 : 0) + (codeOpen(offerFor(game.me, game.world.discord, !!viewedPlayer)) ? 1 : 0))

/** Kurz nach einem Einsatz steigt der Betrag am Guthaben auf. */
const gain = ref<{ id: number; credits: number }>()
let gainTimer: ReturnType<typeof setTimeout> | undefined
watch(() => game.reward, (reward) => {
  clearTimeout(gainTimer)
  gain.value = reward
  if (reward) gainTimer = setTimeout(() => (gain.value = undefined), 1800)
})
onBeforeUnmount(() => clearTimeout(gainTimer))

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
  <header class="topbar" :class="[theme, { decorated: !!decorated }]">
    <ChristmasTrim v-if="decorated === 'CHRISTMAS'" />
    <HolidayTrim v-else-if="decorated" :holiday="decorated" />
    <span class="wordmark" aria-label="Leitstelle-Live">Leitstelle-<b>Live</b></span>
    <span v-if="game.me?.social" class="social">Social-Media-Account</span>
    <PlaceSearch class="search" data-guide="place-search" />
    <span v-if="!game.connected && !game.updating" class="offline" role="status">Verbindung wird wiederhergestellt …</span>
    <button v-if="game.world.rewards.boostersEnabled && boosts.length" class="boosts" title="Laufende Booster" @click="game.dialog = { kind: 'boosters' }">
      <span v-for="b in boosts" :key="b.id">{{ KIND_SHORT[b.kind] }} <b>×{{ formatFactor(b.factor) }}</b> <i>{{ rest(b.endsAt!) }}</i></span>
    </button>
    <div class="right">
      <WeatherBadge />
      <RankChip />
      <button class="credits" :class="{ up: gain }" data-guide="credits" title="Kontoauszug öffnen" :disabled="viewedPlayer !== undefined" @click="game.dialog = { kind: 'account' }">
        <strong :title="game.me?.social ? 'Unbegrenzt, die Zahl bleibt gleich' : undefined">{{ formatNumber(shown) }}</strong> <span class="unit">Credits</span>
        <span v-if="gain" :key="gain.id" class="gain" aria-hidden="true">+{{ formatNumber(gain.credits) }}</span>
      </button>
      <button class="btn menu-toggle" :data-guide="open ? undefined : 'menu-toggle'" :aria-expanded="open" aria-controls="menu" @keydown.esc="open = false" :aria-label="unread ? `Menü, ${unread} Neuigkeiten` : 'Menü'" @click="open = !open">
        Menü<span v-if="unread" class="badge">{{ unread }}</span>
      </button>
    </div>
  </header>
</template>

<style scoped>
.topbar { position: relative; display: flex; align-items: center; gap: 18px; padding: 7px 14px 7px 18px; background: #0b0b0b; border-bottom: 2px solid var(--brand-red); }
/* Platz für die Lichterkette, damit sie nichts verdeckt. Das Löschfahrzeug fährt hinter allem durch. */
.decorated { margin-bottom: 24px; }
.decorated > :not(.trim) { z-index: 1200; }
/* Die Vorschläge der Suche klappen über alles andere. */
.decorated > .search { z-index: 1201; }
.wordmark { font: italic 800 21px var(--font-logo); color: #fff; white-space: nowrap; }
.wordmark b { color: var(--accent); font-weight: inherit; }
.social { padding: 3px 9px; border: 1px solid var(--brand-red); border-radius: var(--radius); color: #fff; font: 600 14px/1.2 var(--font-head); white-space: nowrap; }
.right { margin-left: auto; display: flex; align-items: center; gap: 8px; }
.boosts { display: flex; flex-wrap: wrap; gap: 2px 12px; margin-left: auto; padding: 5px 10px; background: none; border: 0; color: var(--text-muted); font-size: 13px; }
.boosts + .right { margin-left: 0; }
.boosts:hover { background: var(--surface-3); }
.boosts b { color: #8ce99a; }
.boosts i { font-style: normal; font-variant-numeric: tabular-nums; }
.credits { position: relative; padding: 5px 12px; background: none; border: 0; border-left: 1px solid var(--line); transition: background-color var(--quick); }
.credits:disabled { opacity: 1; cursor: default; }
.credits:hover:not(:disabled) { background: var(--surface-3); }
.credits.up strong { animation: earn 0.9s var(--ease); }
.gain { position: absolute; z-index: 1300; right: 12px; top: 100%; color: #69db7c; font: 700 24px/1 var(--font-head); text-shadow: 0 1px 4px #000; pointer-events: none; animation: gain 1.8s var(--ease) both; }
@keyframes earn { 25% { color: #69db7c; } }
@keyframes gain { 0% { opacity: 0; transform: translateY(34px); } 20% { opacity: 1; } 70% { opacity: 1; transform: translateY(8px); } 100% { opacity: 0; transform: translateY(-14px); } }
.credits strong { display: inline-block; font-size: 19px; font-family: var(--font-head); color: #fff; font-variant-numeric: tabular-nums; }
.badge { margin-left: 6px; padding: 0 5px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; font-weight: 600; }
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
  .offline, .boosts { order: 1; flex: 1 0 100%; }
  .boosts { justify-content: center; margin: 0; }
  .boosts + .right { margin-left: auto; }
  .menu-toggle { display: block; }
}
@media (max-width: 520px) { .unit { display: none; } .wordmark { font-size: 0; } .wordmark b { font-size: 17px; } .credits { padding-inline: 9px; } }
</style>
