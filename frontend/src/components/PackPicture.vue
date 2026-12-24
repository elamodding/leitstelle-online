<script setup lang="ts">
import { imageUrl, lightClass, lightStyle } from '@/lib/graphics'
import type { Picture } from '@/lib/types'

/** Bild aus einem Grafikpack. `lit`: mit laufendem Blaulicht. */
defineProps<{ picture: Picture; lit?: boolean }>()
</script>

<template>
  <div class="pack-picture" :class="{ lit }" :style="{ aspectRatio: `1 / ${picture.ratio}` }">
    <img :src="imageUrl(picture.image)" alt="" draggable="false" />
    <template v-if="lit"><i v-for="(light, i) in picture.lights" :key="i" :class="lightClass(light)" :style="lightStyle(light, picture.cycle)" /></template>
  </div>
</template>
