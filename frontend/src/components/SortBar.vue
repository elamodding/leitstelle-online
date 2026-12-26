<script setup lang="ts" generic="K extends string">
/** Sortierung für Listen ohne Tabellenkopf. */
defineProps<{ options: { key: K; label: string }[]; sort: (key: K) => 'none' | 'ascending' | 'descending' }>()
const emit = defineEmits<{ sort: [key: K] }>()
const HINT = { none: '', ascending: ', aufsteigend', descending: ', absteigend' }
</script>

<template>
  <div class="sorting" role="group" aria-label="Sortieren">
    <button v-for="o in options" :key="o.key" type="button" :aria-pressed="sort(o.key) !== 'none'" :aria-label="`Nach ${o.label} sortieren${HINT[sort(o.key)]}`" @click="emit('sort', o.key)">
      {{ o.label }}<span aria-hidden="true">{{ { none: '', ascending: ' ▴', descending: ' ▾' }[sort(o.key)] }}</span>
    </button>
  </div>
</template>

<style scoped>
.sorting { display: flex; flex-wrap: wrap; gap: 2px 14px; }
button { padding: 2px 0; border: 0; border-bottom: 2px solid transparent; background: none; color: var(--text-muted); font-size: 13px; }
button:hover { color: #fff; }
button[aria-pressed='true'] { border-color: var(--text-muted); color: #fff; }
@media (pointer: coarse) { button { min-height: 32px; } }
</style>
