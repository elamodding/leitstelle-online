<script setup lang="ts">
defineProps<{ sort: 'none' | 'ascending' | 'descending' }>()
const emit = defineEmits<{ sort: [] }>()
</script>

<template>
  <th :aria-sort="sort" scope="col">
    <button type="button" @click="emit('sort')">
      <slot /><span aria-hidden="true">{{ { none: '', ascending: ' ▴', descending: ' ▾' }[sort] }}</span>
    </button>
  </th>
</template>

<style scoped>
button { padding: 0; border: 0; background: none; color: inherit; font-weight: inherit; white-space: nowrap; }
button:hover { color: #fff; }
@media (pointer: coarse) { button { min-height: 32px; } }
</style>
