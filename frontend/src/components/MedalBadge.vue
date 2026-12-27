<script setup lang="ts">
import { useId } from 'vue'
import { METAL, SHAPE } from '@/lib/medals'
import type { Medal } from '@/lib/types'

/** Zeichnung einer Auszeichnung: Band, Öse und Medaille. `open` steht für noch nicht verliehen. */
withDefaults(defineProps<{ medal: Pick<Medal, 'shape' | 'metal' | 'ribbon'>; size?: number; open?: boolean }>(), { size: 64 })
const id = useId()
</script>

<template>
  <svg viewBox="0 0 64 64" :width="size" :height="size" :class="{ open }" aria-hidden="true">
    <defs><linearGradient :id="id" x1="0" y1="0" x2="1" y2="1"><stop offset="0" :stop-color="METAL[medal.metal].light" /><stop offset="1" :stop-color="METAL[medal.metal].dark" /></linearGradient></defs>
    <path d="M22 1h20v14l-10 7-10-7z" :fill="medal.ribbon" /><path d="M29 1h6v18.9l-3 2.1-3-2.1z" fill="#fff" opacity="0.55" />
    <path :d="SHAPE[medal.shape].path" :fill="`url(#${id})`" :stroke="METAL[medal.metal].dark" stroke-width="1.5" stroke-linejoin="round" />
    <circle cx="32" cy="42" r="6.5" fill="none" :stroke="METAL[medal.metal].dark" stroke-width="1.5" /><path d="M32 38v8M28 42h8" :stroke="METAL[medal.metal].dark" stroke-width="2" />
  </svg>
</template>

<style scoped>
svg { flex: none; }
.open { filter: grayscale(1); opacity: 0.35; }
</style>
