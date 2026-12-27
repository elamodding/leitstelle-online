<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatClock } from '@/lib/format'
import type { WeatherNow } from '@/lib/types'
import { WEATHER_LABEL, weatherEffect } from '@/lib/weather'

/** Wetter an der ersten eigenen Wache. Es wechselt alle drei Stunden, das Team kann es umstellen. */
const game = useGame()
const weather = ref<WeatherNow>()
const REFRESH_MS = 5 * 60_000

async function load() {
  const home = [...game.buildings.values()].filter((b) => game.isMine(b)).sort((a, b) => a.id - b.id)[0]
  weather.value = home ? await api.weather(home).catch(() => weather.value) : undefined
}
watch(() => game.buildings.size > 0, () => void load(), { immediate: true })
const timer = setInterval(() => void load(), REFRESH_MS)
onBeforeUnmount(() => clearInterval(timer))

/** Eigene Zeichnungen auf 24 mal 24 Punkten. */
const CLOUD = 'M7 15a4 4 0 0 1 .5-8A5 5 0 0 1 17 8a3.5 3.5 0 0 1 0 7z'
const SHAPES = {
  CLEAR: 'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2',
  CLOUDY: CLOUD,
  RAIN: `${CLOUD}M8 18l-1 3M12 18l-1 3M16 18l-1 3`,
  STORM: 'M3 9h11a3 3 0 1 0-3-3M3 13h15a3 3 0 1 1-3 3M3 17h7',
  THUNDER: `${CLOUD}M13 13l-3 5h4l-3 5`,
  SNOW: 'M12 3v18M4 7.500l16 9M20 7.500l-16 9M9.500 4.500L12 7l2.500-2.500M9.500 19.500L12 17l2.500 2.500',
  ICE: 'M12 3l6 8a6 6 0 1 1-12 0zM9 14l6-3M10 17l5-2.500',
  FOG: 'M4 7h16M2 11h14M8 15h14M4 19h12',
  HEAT: 'M10 14V5a2 2 0 1 1 4 0v9a4 4 0 1 1-4 0M12 9v8M18 6h3M18 10h3',
}
</script>

<template>
  <span v-if="weather && game.world.features.weather" class="weather" tabindex="0" role="note" :aria-label="`Wetter: ${WEATHER_LABEL[weather.kind]}`"
    :title="[`Wetter bei deiner ersten Wache, bis ${formatClock(weather.until)} Uhr`, weatherEffect(weather)].filter(Boolean).join('. ')">
    <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="SHAPES[weather.kind]" /></svg><b>{{ WEATHER_LABEL[weather.kind] }}</b>
  </span>
</template>

<style scoped>
.weather { display: flex; align-items: center; gap: 6px; color: var(--text-muted); font-size: 14px; white-space: nowrap; }
svg { width: 20px; height: 20px; fill: none; stroke: #fff; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
b { font-weight: 600; }
@media (max-width: 700px) { b { display: none; } }
</style>
