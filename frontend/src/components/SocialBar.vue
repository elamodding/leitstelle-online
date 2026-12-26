<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDuration } from '@/lib/format'

/** Läuft eine temporäre Sitzung, steht das die ganze Zeit über dem Spiel. */
const props = defineProps<{ session: { name: string; until: string } }>()
const game = useGame()
const busy = ref(false)
const left = computed(() => Math.max(0, (new Date(props.session.until).getTime() - game.now) / 1000))

async function end() {
  busy.value = true
  if (await game.attempt(() => api.closeSession())) location.reload()
  else busy.value = false
}
</script>

<template>
  <p class="bar">
    <span>Temporäre Sitzung mit den Wachen von <strong>{{ session.name }}</strong>. Hier zählt nichts, danach wird alles gelöscht.</span>
    <span class="time">Noch {{ formatDuration(left) }}</span>
    <button class="btn btn-small" :disabled="busy" @click="end">Sitzung beenden</button>
  </p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; justify-content: center; align-items: center; gap: 4px 14px; margin: 0; padding: 5px 12px; background: var(--surface-3); border-bottom: 1px solid var(--brand-red); color: #fff; }
.time { font-variant-numeric: tabular-nums; }
</style>
