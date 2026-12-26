<script setup lang="ts">
import { computed } from 'vue'
import { LOOKS } from '@/lib/holidays'
import type { HolidayKey } from '@/lib/types'
import HolidayFigure from './HolidayFigure.vue'

/** Girlande an der Kopfleiste mit den Figuren des Feiertags und Lampen im Wechsel. Im Winter liegt stattdessen Schnee mit Eiszapfen darunter. */
const { holiday } = defineProps<{ holiday: HolidayKey }>()
const look = computed(() => LOOKS[holiday])
const LAMPS = [{ x: 20, y: 11, group: 0 }, { x: 55, y: 16, group: 1 }, { x: 125, y: 16, group: 0 }, { x: 160, y: 11, group: 1 }]
</script>

<template>
  <div class="trim" aria-hidden="true">
    <svg v-if="holiday === 'WINTER'" class="chain" width="100%" height="26">
      <defs>
        <pattern id="trim-ice" width="170" height="26" patternUnits="userSpaceOnUse">
          <path d="M9 4l3 13 3-13M30 4l2 8 2-8M47 4l4 19 4-19M74 4l2 10 3-10M96 4l3 16 4-16M121 4l2 7 2-7M139 4l4 17 3-17M157 4l2 9 2-9" fill="#dbe4ea" fill-opacity="0.85" />
          <path d="M0 0h170v5q-10 6-22 2-12 7-26 1-10 5-24 1-12 7-27 0-12 5-22 1-12 6-26 1-12 4-23-2z" fill="#f8f9fa" />
        </pattern>
      </defs>
      <rect width="100%" height="26" fill="url(#trim-ice)" />
    </svg>
    <template v-else>
      <svg class="chain" width="100%" height="34">
        <defs>
          <pattern id="trim-cord" width="180" height="34" patternUnits="userSpaceOnUse">
            <path d="M0 2Q90 19 180 2" fill="none" :stroke="look.cord" stroke-width="3" /><path d="M0 2Q90 19 180 2" fill="none" stroke="#fff" stroke-opacity="0.35" stroke-width="1" stroke-dasharray="4 7" />
            <circle v-for="l in LAMPS" :key="l.x" :cx="l.x" :cy="l.y + 3" r="3.2" :fill="look.lights[l.group]" opacity="0.4" />
            <svg x="78" y="8" width="24" height="24" viewBox="0 0 48 48"><HolidayFigure :holiday="holiday" /></svg>
          </pattern>
          <pattern v-for="g in 2" :id="`trim-lamp-${g}`" :key="g" width="180" height="34" patternUnits="userSpaceOnUse">
            <template v-for="l in LAMPS" :key="l.x"><template v-if="l.group === g - 1"><circle :cx="l.x" :cy="l.y + 3" r="7.5" :fill="look.lights[l.group]" opacity="0.22" /><circle :cx="l.x" :cy="l.y + 3" r="3.3" :fill="look.lights[l.group]" /></template></template>
          </pattern>
        </defs>
        <rect width="100%" height="34" fill="url(#trim-cord)" /><rect class="light" width="100%" height="34" fill="url(#trim-lamp-1)" /><rect class="light second" width="100%" height="34" fill="url(#trim-lamp-2)" />
      </svg>
    </template>
  </div>
</template>

<style scoped>
.trim { position: absolute; inset: 100% 0 auto; pointer-events: none; }
.chain { display: block; position: relative; z-index: 1; filter: drop-shadow(0 2px 2px rgb(0 0 0 / 45%)); }
.light { animation: twinkle 2.4s ease-in-out infinite; }
.second { animation-delay: -1.2s; }
@keyframes twinkle { 0%, 100% { opacity: 1; } 50% { opacity: 0.1; } }
@media (prefers-reduced-motion: reduce) { .light { animation: none; } }
</style>
