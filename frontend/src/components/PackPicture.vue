<script setup lang="ts">
import { imageUrl, lightClass, lightStyle } from '@/lib/graphics'
import type { Picture } from '@/lib/types'

/** Bild aus einem Grafikpack. `lit`: mit laufendem Blaulicht, `height`: höchstens so viele Pixel hoch. */
defineProps<{ picture: Picture; lit?: boolean; height?: number }>()
</script>

<template>
  <div class="pack-picture" :class="{ lit }" :style="{ aspectRatio: `1 / ${picture.ratio}`, maxWidth: height && `${height / picture.ratio}px` }">
    <img :src="imageUrl(picture.image)" alt="" draggable="false" />
    <template v-if="lit"><i v-for="(light, i) in picture.lights" :key="i" :class="lightClass(light)" :style="lightStyle(light, picture.cycle)" /></template>
  </div>
</template>
