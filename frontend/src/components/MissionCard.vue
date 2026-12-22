<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { missingLines, phaseOf, progressOf } from '@/lib/mission'
import type { Mission } from '@/lib/types'
import OrgIcon from './OrgIcon.vue'

const props = defineProps<{ mission: Mission }>()
const game = useGame()
const missing = computed(() => missingLines(props.mission.requirements))
const progress = computed(() => progressOf(props.mission, game.now))
</script>

<template>
  <article class="card" :class="`phase-${phaseOf(mission)}`">
    <header>
      <button class="alarm" @click="game.dialog = { kind: 'mission', id: mission.id }">Alarm</button>
      <button class="link title" title="Auf der Karte zeigen" @click="game.focusOn(mission.lat, mission.lon)">
        <s v-if="mission.previousKeyword">{{ mission.previousKeyword }}</s>
        <strong>{{ mission.keyword }}</strong>, {{ mission.address }}
      </button>
    </header>
    <div class="body">
      <OrgIcon :org="mission.org" />
      <div class="info">
        <div class="bar" role="progressbar" :aria-valuenow="Math.round(progress * 100)" aria-label="Fortschritt">
          <div :style="{ width: `${progress * 100}%`, background: `hsl(${progress * 120} 65% 40%)` }" />
        </div>
        <ul v-if="missing.length" class="missing">
          <li v-for="line in missing" :key="line">{{ line }}</li>
        </ul>
      </div>
    </div>
  </article>
</template>

<style scoped>
.card { margin: 6px; border: 1px solid var(--line); border-radius: 4px; overflow: hidden; background: var(--surface-2); }
header { display: flex; gap: 8px; align-items: center; padding: 4px 6px; background: var(--phase); color: var(--phase-text); }
.alarm { background: var(--brand-black); color: #fff; border: 1px solid rgb(255 255 255 / 40%); border-radius: 3px; padding: 3px 9px; font-weight: 600; }
.alarm:hover { background: #333; }
.title, .title:hover { color: inherit; min-width: 0; overflow-wrap: anywhere; }
.body { display: flex; gap: 8px; padding: 8px; align-items: flex-start; }
.info { flex: 1; min-width: 0; display: grid; gap: 6px; }
.bar { height: 12px; background: #000; border-radius: 3px; overflow: hidden; }
.bar div { height: 100%; transition: width 0.5s linear; }
.missing { margin: 0; padding: 5px 8px; list-style: none; background: #4a1417; border: 1px solid #8c2329; border-radius: 3px; color: #fff; }
</style>
