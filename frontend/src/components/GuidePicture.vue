<script setup lang="ts">
import { picture, type PictureName } from '@/lib/pictures'

defineProps<{ name: PictureName }>()
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -- feste, eigene Zeichnungen -->
  <svg class="picture" viewBox="0 0 320 150" aria-hidden="true" v-html="picture(name)" />
</template>

<style scoped>
.picture { display: block; width: 100%; height: auto; border-radius: var(--radius); background: #171717; font-family: var(--font-body); }
.picture :deep(.glow) { animation: glow 1.4s ease-in-out infinite; }
.picture :deep(.bob) { animation: bob 0.9s ease-in-out infinite alternate; }
.picture :deep(.blink) { animation: blink 0.8s steps(2) infinite; }
@keyframes glow { 50% { opacity: 0.25; } }
@keyframes bob { to { transform: translateY(-6px); } }
@keyframes blink { 50% { opacity: 0.15; } }
@media (prefers-reduced-motion: reduce) { .picture :deep(*) { animation: none; } }
</style>
