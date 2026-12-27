<script setup lang="ts">
import { computed } from 'vue'
import { PLACES, soundUrl } from '@/lib/soundpack'
import type { SoundContent, SoundFile } from '@/lib/types'

/** Alle Töne eines Packs, damit vor der Freigabe nichts überhört wird. */
const props = defineProps<{ content: SoundContent; files: SoundFile[] }>()
const LABELS = new Map(PLACES.flatMap((g) => g.places.map((p) => [p.key, p.label] as const)))
/** Ein Ton kann an mehreren Stellen stehen, anhören muss man ihn nur einmal. */
const sounds = computed(() => {
  const uses = new Map<string, string[]>()
  const add = (file: string, label: string) => uses.set(file, [...uses.get(file) ?? [], label])
  for (const [key, sound] of Object.entries(props.content.sounds)) add(sound.file, LABELS.get(key) ?? key)
  for (const [key, sound] of Object.entries(props.content.horns)) add(sound.file, `Horn: ${key}`)
  return [...uses].map(([id, places]) => ({ id, places: places.join(', '), file: props.files.find((f) => f.id === id) }))
})
</script>

<template>
  <ul class="contents">
    <li v-for="s in sounds" :key="s.id">
      <strong>{{ s.file?.name ?? 'Ton' }}</strong>
      <span class="muted">{{ s.places }}</span>
      <audio controls preload="none" :src="soundUrl(s.id)" />
    </li>
  </ul>
</template>

<style scoped>
.contents { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 8px; max-height: 420px; margin: 0; padding: 10px; overflow: auto; background: var(--surface-3); border-radius: var(--radius); list-style: none; }
li { display: grid; gap: 4px; align-content: start; overflow-wrap: anywhere; }
audio { width: 100%; height: 34px; }
</style>
