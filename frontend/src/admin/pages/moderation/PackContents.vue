<script setup lang="ts">
import { computed } from 'vue'
import PackPicture from '@/components/PackPicture.vue'
import { imagesOf, imageUrl } from '@/lib/graphics'
import type { PackContent } from '@/lib/types'

/** Alle Bilder eines Packs, damit vor der Freigabe nichts übersehen wird. */
const props = defineProps<{ content: PackContent }>()
const vehicles = computed(() => [...Object.entries(props.content.vehicles), ...Object.entries(props.content.equipment)].flatMap(([key, look]) =>
  [look.side, look.top].flatMap((picture) => (picture ? [{ key, picture }] : []))))
/** Bilder, die nur im Flug kurz zu sehen sind, stehen auch einzeln da. */
const inFlight = computed(() => vehicles.value.flatMap((v) => imagesOf(v.picture).slice(1).map((image) => [`${v.key} im Flug`, image] as [string, string])))
const images = computed(() => [...inFlight.value, ...Object.entries(props.content.icons), ...Object.entries(props.content.banners)])
</script>

<template>
  <div class="contents">
    <figure v-for="(v, i) in vehicles" :key="i"><PackPicture :picture="v.picture" :height="150" lit flying /><figcaption>{{ v.key }}</figcaption></figure>
    <figure v-for="([key, image], i) in images" :key="`i${i}`"><img :src="imageUrl(image)" alt="" loading="lazy" /><figcaption>{{ key }}</figcaption></figure>
  </div>
</template>

<style scoped>
.contents { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 10px; max-height: 420px; overflow: auto; padding: 10px; background: var(--surface-3); border-radius: var(--radius); }
figure { display: grid; gap: 4px; align-content: end; margin: 0; }
figure > * { justify-self: center; width: 100%; }
figure > img { width: auto; max-width: 100%; max-height: 110px; }
figcaption { text-align: center; color: #ddd; font-size: 11px; overflow-wrap: anywhere; }
</style>
