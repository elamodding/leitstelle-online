<script setup lang="ts">
import { imageUrl, lightClass, lightStyle } from '@/lib/graphics'
import type { Picture } from '@/lib/types'

/**
 * Bild aus einem Grafikpack. `lit`: mit laufendem Blaulicht, `height`: höchstens so viele Pixel hoch.
 *
 * Ohne Blaulicht ist es ein einfaches Bild. Safari zeichnet positionierte Elemente in Tabellen nach dem Verschieben an der alten
 * Stelle, dann stünde es in der falschen Zeile.
 */
defineProps<{ picture: Picture; lit?: boolean; height?: number }>()
</script>

<template>
  <div v-if="lit" class="pack-picture lit" :style="{ aspectRatio: `1 / ${picture.ratio}`, maxWidth: height && `${height / picture.ratio}px` }">
    <img :src="imageUrl(picture.image)" alt="" draggable="false" />
    <i v-for="(light, i) in picture.lights" :key="i" :class="lightClass(light)" :style="lightStyle(light, picture.cycle)" />
  </div>
  <img v-else class="pack-image" :src="imageUrl(picture.image)" alt="" draggable="false" :style="{ aspectRatio: `1 / ${picture.ratio}`, maxWidth: height && `${height / picture.ratio}px` }" />
</template>
