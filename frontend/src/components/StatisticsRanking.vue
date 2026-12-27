<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatNumber } from '@/lib/format'
import type { Statistics } from '@/lib/types'
import RankMark from './RankMark.vue'

const props = defineProps<{ data: Statistics }>()
const game = useGame()
/** Der eigene Platz steht unter der Liste, wenn er nicht darin vorkommt. */
const ownBelow = computed(() => {
  const own = props.data.own
  return own && !props.data.ranking.some((r) => r.userId === own.userId) ? own : undefined
})
</script>

<template>
  <section>
    <h3>Rangliste</h3>
    <table v-if="data.ranking.length" class="table">
      <thead><tr><th class="num">Platz</th><th>Spieler</th><th class="num">Einsätze</th></tr></thead>
      <tbody>
        <tr v-for="r in data.ranking" :key="r.userId" :class="{ own: r.userId === game.me?.id }"><td class="num">{{ r.rank }}</td><td><button class="link" :title="`Profil von ${r.name}`" @click="game.dialog = { kind: 'player', id: r.userId }">{{ r.name }}</button> <RankMark :points="r.points" :staff="r.staff" named /></td><td class="num">{{ formatNumber(r.missions) }}</td></tr>
        <tr v-if="ownBelow" class="own"><td class="num">{{ ownBelow.rank }}</td><td>{{ ownBelow.name }} <RankMark :points="ownBelow.points" :staff="ownBelow.staff" named /></td><td class="num">{{ formatNumber(ownBelow.missions) }}</td></tr>
      </tbody>
    </table>
    <p v-else class="muted">Noch hat niemand einen Einsatz abgeschlossen.</p>
  </section>
</template>

<style scoped>
section { display: grid; gap: 10px; min-width: 0; }
h3 { font-size: 16px; }
.own td { color: #fff; font-weight: 600; background: var(--surface-3); }
</style>
