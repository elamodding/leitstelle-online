<script setup lang="ts" generic="S extends string">
/** Spaltenkopf zum Sortieren. */
const props = defineProps<{ by: S; label: string; sort: S; ascending: boolean; num?: boolean }>()
const emit = defineEmits<{ sort: [by: S] }>()
</script>

<template>
  <th :class="{ num }" :aria-sort="props.sort === by ? (ascending ? 'ascending' : 'descending') : undefined">
    <button type="button" class="sorter" @click="emit('sort', by)">{{ label }}<span aria-hidden="true">{{ props.sort === by ? (ascending ? ' ▴' : ' ▾') : '' }}</span></button>
  </th>
</template>

<style scoped>
.sorter { padding: 0; background: none; border: 0; color: inherit; font: inherit; cursor: pointer; white-space: nowrap; }
.sorter:hover { color: #fff; }
</style>
