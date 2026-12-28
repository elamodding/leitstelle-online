<script setup lang="ts">
import type { TicketImage } from '@/lib/types'

/** Bilder einer Nachricht, ein Klick zeigt sie groß in einem neuen Tab. */
defineProps<{ images: TicketImage[]; root: string }>()
</script>

<template>
  <p v-if="images.length" class="row">
    <a v-for="(image, i) in images" :key="image.id" :href="`${root}/${image.id}`" target="_blank" rel="noopener" :aria-label="`Bild ${i + 1} groß anzeigen`">
      <img :src="`${root}/${image.id}`" :width="image.width" :height="image.height" loading="lazy" alt="" />
    </a>
  </p>
</template>

<style scoped>
.row { display: flex; flex-wrap: wrap; gap: 8px; margin: 6px 0 0; }
img { display: block; width: auto; max-width: min(260px, 100%); height: auto; max-height: 180px; border: 1px solid var(--line); border-radius: var(--radius); }
</style>
