<script setup lang="ts">
import { formatNumber } from '@/lib/format'

/** Schließt eine gekürzte Liste ab, siehe `usePart`. */
defineProps<{ rest: number; step: number }>()
const emit = defineEmits<{ more: [] }>()
</script>

<template>
  <p v-if="rest" class="more">
    <button type="button" class="btn" @click="emit('more')">Weitere {{ Math.min(rest, step) }} zeigen</button>
    <span class="muted">noch {{ formatNumber(rest) }}</span>
  </p>
</template>

<style scoped>
.more { display: flex; align-items: center; justify-content: center; gap: 10px; }
</style>
