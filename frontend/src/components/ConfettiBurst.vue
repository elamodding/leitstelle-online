<script setup lang="ts">
/** Kurzer Konfettiregen hinter einem Glückwunsch. Ohne Animationen bleibt er ganz weg. */
const COLORS = ['#e3121b', '#f2c80f', '#2f9e44', '#eae8e4', '#1864ab']
const pieces = Array.from({ length: 28 }, (_, i) => {
  const angle = Math.random() * Math.PI * 2
  const far = 70 + Math.random() * 150
  return {
    background: COLORS[i % COLORS.length],
    '--x': `${Math.round(Math.cos(angle) * far * 1.4)}px`, '--y': `${Math.round(Math.sin(angle) * far - 50)}px`,
    '--turn': `${Math.round(Math.random() * 900 - 450)}deg`, animationDelay: `${Math.round(Math.random() * 120)}ms`,
  }
})
</script>

<template><span class="burst" aria-hidden="true"><i v-for="(style, i) in pieces" :key="i" :style="style" /></span></template>

<style scoped>
.burst { position: absolute; inset: 0; z-index: -1; pointer-events: none; }
i { position: absolute; left: 50%; top: 50%; width: 7px; height: 11px; opacity: 0; animation: burst 1.3s cubic-bezier(0.15, 0.6, 0.4, 1) both; }
@keyframes burst {
  0% { opacity: 1; transform: translate(-50%, -50%); }
  70% { opacity: 1; }
  100% { opacity: 0; transform: translate(calc(-50% + var(--x)), calc(-50% + var(--y) + 90px)) rotate(var(--turn)); }
}
</style>
