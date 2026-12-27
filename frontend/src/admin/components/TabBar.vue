<script setup lang="ts">
/** Reiter einer Seite, auf Wunsch mit der Zahl dessen, was wartet. */
defineProps<{ tabs: { key: string; label: string }[]; tab: string; counts?: Record<string, number | undefined> }>()
const emit = defineEmits<{ open: [key: string] }>()
</script>

<template>
  <nav class="tabbar" aria-label="Bereiche">
    <button v-for="t in tabs" :key="t.key" type="button" :aria-pressed="tab === t.key" @click="emit('open', t.key)">{{ t.label }}<b v-if="counts?.[t.key]" class="count">{{ counts[t.key] }}</b></button>
  </nav>
</template>
