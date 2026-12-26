<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import { LOOKS, nextFigure } from '@/lib/holidays'
import { useQuests } from '@/quests'
import HolidayFigure from './HolidayFigure.vue'

/** Ab und zu taucht am Feiertag eine Figur auf. Ein Klick darauf zählt für die Missionen, sind alle geschafft, kommt keine mehr. */
const game = useGame()
const guide = useGuide()
const quests = useQuests()
const SHOWN_MS = 14_000
const wanted = computed(() => {
  const phase = game.holiday
  const round = quests.rounds.find((r) => r.period === 'HOLIDAY')
  return phase && phase.catchSeconds > 0 && !guide.running && round?.holiday === phase.key
    && round.quests.some((q) => q.quest.metric === 'CATCH' && q.progress < q.quest.target) ? phase : undefined
})
const figure = ref<{ id: number; left: number; top: number }>()
const caught = ref<{ id: number; x: number; y: number }>()
let timer: ReturnType<typeof setTimeout> | undefined
let next = 0

function plan() {
  clearTimeout(timer)
  if (wanted.value) timer = setTimeout(appear, nextFigure(wanted.value.catchSeconds))
}
function appear() {
  // Im Hintergrund und beim Platzieren auf der Karte würde sie niemand sehen oder nur stören.
  if (!document.hidden && !game.placing) {
    figure.value = { id: ++next, left: 8 + Math.random() * 78, top: 20 + Math.random() * 55 }
    timer = setTimeout(() => {
      figure.value = undefined
      plan()
    }, SHOWN_MS)
  } else plan()
}
function grab(event: MouseEvent) {
  const box = (event.currentTarget as HTMLElement).getBoundingClientRect()
  caught.value = { id: next, x: box.x + box.width / 2, y: box.y + box.height / 2 }
  figure.value = undefined
  plan()
  void quests.catchFigure()
}
watch(() => wanted.value && `${wanted.value.key} ${wanted.value.catchSeconds}`, (now) => {
  if (!now) figure.value = undefined
  plan()
}, { immediate: true })
onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <button
    v-if="figure && wanted" :key="figure.id" class="figure" :class="{ rocket: wanted.key === 'NEW_YEAR' }" :style="{ left: `${figure.left}%`, top: `${figure.top}%` }"
    :aria-label="`Klick auf ${LOOKS[wanted.key].figure[0]}, zählt für deine Mission`" @click="grab"
  ><HolidayFigure :holiday="wanted.key" :size="60" /></button>
  <span v-if="caught" :key="`c${caught.id}`" class="caught" :style="{ left: `${caught.x}px`, top: `${caught.y}px` }" aria-hidden="true" @animationend.self="caught = undefined"><b>+1</b><i v-for="n in 10" :key="n" :style="{ '--a': `${n * 36}deg` }" /></span>
</template>

<style scoped>
.figure { position: fixed; z-index: 1150; width: 72px; height: 72px; padding: 6px; background: none; border: 0; border-radius: 50%; cursor: pointer; filter: drop-shadow(0 3px 5px rgb(0 0 0 / 60%)); animation: appear 0.5s var(--ease) both, sway 3s ease-in-out 0.5s infinite alternate; }
.figure:hover { background: rgb(255 255 255 / 22%); }
/* Die Rakete fliegt einmal quer nach oben. */
.rocket { animation: fly 14s cubic-bezier(0.3, 0, 0.9, 0.6) both; }
.caught { position: fixed; z-index: 1960; pointer-events: none; animation: gone 1s both; }
.caught b { position: absolute; translate: -50% -50%; color: #fff; font: 700 26px/1 var(--font-head); text-shadow: 0 1px 5px #000, 0 0 2px #000; animation: up 1s var(--ease) both; }
.caught i { position: absolute; width: 4px; height: 12px; margin: -6px -2px; border-radius: 2px; background: #ffd43b; box-shadow: 0 0 2px #000; animation: spark 0.7s ease-out both; }
@keyframes appear { from { opacity: 0; scale: 0.2; } }
@keyframes sway { from { transform: translate(-10px, 0) rotate(-7deg); } to { transform: translate(10px, -14px) rotate(7deg); } }
@keyframes fly { 0% { opacity: 0; transform: translateY(18vh) rotate(-4deg); } 6% { opacity: 1; } 50% { transform: translate(8px, 0) rotate(5deg); } 94% { opacity: 1; } 100% { opacity: 0; transform: translate(-6px, -30vh) rotate(-3deg); } }
@keyframes gone { to { visibility: hidden; } }
@keyframes up { to { transform: translateY(-46px); opacity: 0; } }
@keyframes spark { from { transform: rotate(var(--a)) translateY(-10px); } to { transform: rotate(var(--a)) translateY(-52px); opacity: 0; } }
@media (prefers-reduced-motion: reduce) { .figure, .rocket { animation: none; } }
</style>
