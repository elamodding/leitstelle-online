<script setup lang="ts">
defineProps<{ animated?: boolean }>()
</script>

<template>
  <svg class="line" :class="{ animated }" viewBox="0 0 300 40" preserveAspectRatio="none" aria-hidden="true">
    <path pathLength="100" d="M0 24H122l7-6 6 6h6l6-20 9 34 7-20 5 6H300" />
  </svg>
</template>

<style scoped>
.line { display: block; width: 100%; height: 40px; }
path { fill: none; stroke: var(--brand-red); stroke-width: 3; stroke-linejoin: round; vector-effect: non-scaling-stroke; }
.animated path { stroke-dasharray: 45 100; animation: beat 1.6s linear infinite; }
@keyframes beat { from { stroke-dashoffset: 45; } to { stroke-dashoffset: -100; } }
</style>
