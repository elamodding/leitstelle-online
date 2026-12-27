<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDate, formatNumber } from '@/lib/format'
import { sortMedals } from '@/lib/medals'
import type { MedalProgress } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import MedalBadge from './MedalBadge.vue'

/** Eigene Auszeichnungen und wie weit es bis zu den übrigen ist. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const all = ref<MedalProgress[]>()
const failed = ref(false)
async function load() {
  failed.value = false
  all.value = await game.attempt(() => api.medals())
  failed.value = !all.value
}
onMounted(load)
const list = computed(() => sortMedals(all.value ?? []))
const earned = computed(() => list.value.filter((m) => m.earnedAt).length)
</script>

<template>
  <BaseDialog title="Auszeichnungen" wide @close="emit('close')">
    <div class="body">
      <p v-if="failed" class="empty">Die Auszeichnungen sind gerade nicht erreichbar. <button class="btn btn-small" @click="load">Erneut versuchen</button></p>
      <p v-else-if="!all" class="empty">Wird geladen.</p>
      <template v-else>
        <p><strong>{{ earned }} von {{ list.length }}</strong> hast du schon. Neue verleiht das Spiel alle paar Minuten von selbst. Andere Spieler sehen sie in deinem Profil.
          <button v-if="game.me" class="btn btn-small" @click="game.dialog = { kind: 'player', id: game.me.id }">Mein Profil</button></p>
        <ul>
          <li v-for="{ medal, earnedAt, value } in list" :key="medal.key" :class="{ earned: earnedAt }">
            <MedalBadge :medal="medal" :open="!earnedAt" />
            <div>
              <strong>{{ medal.name }}</strong>
              <p class="muted">{{ medal.text }}</p>
              <p v-if="earnedAt" class="date">Verliehen am {{ formatDate(earnedAt) }}</p>
              <template v-else>
                <div class="bar" role="progressbar" :aria-valuenow="Math.min(value, medal.target)" aria-valuemin="0" :aria-valuemax="medal.target" :aria-label="medal.name"><i :style="{ width: `${Math.min(100, (value / medal.target) * 100)}%` }" /></div>
                <small class="muted">{{ formatNumber(value) }} von {{ formatNumber(medal.target) }}{{ medal.credits ? `, bringt ${formatNumber(medal.credits)} Credits` : '' }}</small>
              </template>
            </div>
          </li>
        </ul>
      </template>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 14px; padding: 18px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(300px, 100%), 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
li { display: flex; gap: 12px; padding: 12px; background: var(--surface-2); border-radius: var(--radius); }
li.earned { background: var(--surface-3); }
li > div { flex: 1; min-width: 0; }
strong { color: #fff; }
.date { margin-top: 4px; font-size: 13px; }
.bar { height: 5px; margin: 8px 0 3px; background: var(--surface-1, #111); border-radius: 3px; overflow: hidden; }
.bar i { display: block; height: 100%; background: var(--brand-red); }
</style>
