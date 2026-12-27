<script setup lang="ts">
import { computed } from 'vue'
import { PLACES, soundUrl } from '@/lib/soundpack'
import type { PackSound, SoundContent, SoundFile } from '@/lib/types'

/** Alle Töne eines Packs, damit vor der Freigabe nichts überhört wird. */
const props = defineProps<{ content: SoundContent; files: SoundFile[] }>()
const LABELS = new Map(PLACES.flatMap((g) => g.places.map((p) => [p.key, p.label] as const)))
/** Ein Ton kann an mehreren Stellen stehen, anhören muss man ihn nur einmal. */
const sounds = computed(() => {
  const uses = new Map<string, { places: string[]; volume: number }>()
  const add = ({ file, volume }: PackSound, label: string) => {
    const known = uses.get(file)
    uses.set(file, { places: [...known?.places ?? [], `${label} (${volume} %)`], volume: Math.max(known?.volume ?? 0, volume) })
  }
  for (const [key, sound] of Object.entries(props.content.sounds)) add(sound, LABELS.get(key) ?? key)
  for (const [key, sound] of Object.entries(props.content.horns)) add(sound, `Horn: ${key}`)
  return [...uses].map(([id, { places, volume }]) => ({ id, places: places.join(', '), volume, file: props.files.find((f) => f.id === id) }))
})
</script>

<template>
  <ul class="contents">
    <li v-for="s in sounds" :key="s.id">
      <strong>{{ s.file?.name ?? 'Ton' }}</strong>
      <span class="muted">{{ s.places }}</span>
      <!-- So laut im Verhältnis, wie der Spieler den Ton eingestellt hat: 200 % ist das Höchste. -->
      <audio controls preload="none" :volume="s.volume / 200" :src="soundUrl(s.id)" />
    </li>
  </ul>
</template>

<style scoped>
.contents { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 8px; max-height: 420px; margin: 0; padding: 10px; overflow: auto; background: var(--surface-3); border-radius: var(--radius); list-style: none; }
li { display: grid; gap: 4px; align-content: start; overflow-wrap: anywhere; }
audio { width: 100%; height: 34px; }
</style>
