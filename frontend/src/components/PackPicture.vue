<script setup lang="ts">
import { baseStyle, imageUrl, tallness, tuneStyle, lightClass, lightStyle, motionHtml } from '@/lib/graphics'
import type { Picture } from '@/lib/types'

/**
 * Bild aus einem Grafikpack. `lit`: mit laufendem Blaulicht, `all`: jede Leuchte, auch die nur beim Bremsen oder nachts, `flying`: Rotoren drehen sich, `height`: höchstens so viele Pixel hoch.
 *
 * Ohne Blaulicht und Rotoren ist es ein einfaches Bild. Safari zeichnet positionierte Elemente in Tabellen nach dem Verschieben an der
 * alten Stelle, dann stünde es in der falschen Zeile.
 */
defineProps<{ picture: Picture; lit?: boolean; all?: boolean; flying?: boolean; height?: number }>()
</script>

<template>
  <div v-if="lit || all || flying || picture.motion?.rotors.length" class="pack-picture" :class="{ lit, all, flying }" :style="{ aspectRatio: `1 / ${tallness(picture)}`, maxWidth: height && `${height / tallness(picture)}px` }">
    <img class="base" :src="imageUrl(picture.image)" alt="" draggable="false" :style="baseStyle(picture)" />
    <!-- eslint-disable-next-line vue/no-v-html -- eigene Zeichnung aus geprüften Zahlen und Bildnummern -->
    <span v-if="picture.motion" class="motion" v-html="motionHtml(picture)" />
    <template v-if="lit || all"><i v-for="(light, i) in picture.lights" :key="i" :class="lightClass(light)" :style="lightStyle(light, picture.cycle)" /></template>
  </div>
  <img v-else class="pack-image" :src="imageUrl(picture.image)" alt="" draggable="false" :style="[tuneStyle(picture), { aspectRatio: `1 / ${tallness(picture)}`, maxWidth: height && `${height / tallness(picture)}px` }]" />
</template>
