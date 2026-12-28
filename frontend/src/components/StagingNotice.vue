<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { viewedPlayer } from '@/lib/api'
import { formatDateTime, formatDuration } from '@/lib/format'
import { announcedAreas } from '@/lib/staging'
import UiIcon from './UiIcon.vue'

/** Bis zum Beginn der nächsten globalen Lage steht oben, wie man über den Bereitstellungsraum mitmacht. */
const game = useGame()
const KEY = 'stagingSeen'
/** Weggeklickt gilt nur für diese eine Lage. */
const seen = ref<string[]>(JSON.parse(localStorage.getItem(KEY) ?? '[]'))
const shown = computed(() => {
  // Diese Konten nehmen an globalen Lagen nicht teil.
  if (viewedPlayer || game.me?.social || game.me?.practice) return []
  return announcedAreas([...game.stagingAreas.values(), ...game.comingAreas.values()], game.now).filter((a) => !seen.value.includes(a.key)).slice(0, 1)
})
function hide(key: string) {
  seen.value = [...seen.value, key].slice(-20)
  localStorage.setItem(KEY, JSON.stringify(seen.value))
}
</script>

<template>
  <p v-for="{ area, key, startsAt, open } in shown" :key="key" class="bar" role="status">
    <strong>{{ startsAt ? `Globale Großschadenslage ab ${formatDateTime(startsAt)} Uhr` : 'Bereitstellungsraum zur globalen Großschadenslage' }}</strong>
    <span class="text">{{ open ? 'Der Bereitstellungsraum ist offen. Alarmiere Fahrzeuge dorthin, um teilzunehmen.' : `Ab ${formatDateTime(area.opensAt)} Uhr kannst du Fahrzeuge zum Bereitstellungsraum alarmieren, um teilzunehmen.` }}</span>
    <span v-if="startsAt" class="countdown" aria-hidden="true">noch {{ formatDuration((Date.parse(startsAt) - game.now) / 1000) }}</span>
    <button v-if="open && game.stagingAreas.has(area.id)" class="btn btn-small" @click="game.dialog = { kind: 'staging', id: area.id }">Bereitstellungsraum öffnen</button>
    <button v-else class="btn btn-small" @click="game.focusOn(area.lat, area.lon)">Ort auf der Karte</button>
    <button class="btn btn-small" aria-label="Hinweis schließen" @click="hide(key)"><UiIcon name="close" /></button>
  </p>
</template>

<style scoped>
.bar { display: flex; flex-wrap: wrap; justify-content: center; align-items: center; gap: 4px 12px; padding: 5px 12px; background: var(--surface-3); border-bottom: 2px solid var(--brand-red); color: #fff; }
.text { min-width: 0; overflow-wrap: anywhere; }
.countdown { font-variant-numeric: tabular-nums; }
@media (max-width: 700px) { .bar { font-size: .9em; } .text { text-align: center; } .countdown { display: none; } }
</style>
