<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { PLACES } from '@/lib/soundpack'
import type { SoundContent, SoundFile } from '@/lib/types'
import { previewFile } from '@/sounds'
import UiIcon from './UiIcon.vue'

/** Alle Töne eines Packs zum Anhören, in der Galerie und bei den eigenen. */
const props = defineProps<{ content: SoundContent; files?: SoundFile[] }>()
const game = useGame()
const LABELS = new Map(PLACES.flatMap((g) => g.places.map((p) => [p.key, p.label] as const)))
const rows = computed(() => [
  ...Object.entries(props.content.sounds).map(([key, sound]) => ({ key, label: LABELS.get(key) ?? key, sound })),
  ...Object.entries(props.content.horns).map(([key, sound]) => ({ key: `v-${key}`, label: `Horn: ${game.vehicleTypes.find((t) => t.key === key)?.shortName ?? key}`, sound })),
])
</script>

<template>
  <div class="sounds">
    <button v-for="r in rows" :key="r.key" type="button" class="btn btn-small" :title="files?.find((f) => f.id === r.sound.file)?.name" @click="game.attempt(() => previewFile(r.sound.file, r.sound.volume))">
      <UiIcon name="play" :size="12" /> {{ r.label }}
    </button>
    <span v-if="!rows.length" class="muted">Noch keine eigenen Töne</span>
  </div>
</template>

<style scoped>
.sounds { display: flex; flex-wrap: wrap; align-content: flex-start; gap: 5px; max-height: 150px; padding: 8px; overflow-y: auto; background: var(--surface-3); border-radius: var(--radius); }
.btn { display: inline-flex; align-items: center; gap: 5px; }
</style>
