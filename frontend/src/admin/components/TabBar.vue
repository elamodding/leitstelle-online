<script setup lang="ts">
import { nextTick, onMounted, useTemplateRef, watch } from 'vue'

/** Reiter einer Seite, auf Wunsch mit Zahlen: rot, was wartet, mit `soft` grau, was es gibt. */
const props = defineProps<{ tabs: { key: string; label: string }[]; tab: string; counts?: Record<string, number | undefined>; soft?: boolean }>()
const emit = defineEmits<{ open: [key: string] }>()
const bar = useTemplateRef('bar')
/** Auf schmalen Bildschirmen rollt die Leiste, der offene Reiter soll dabei zu sehen sein. */
async function reveal() {
  await nextTick()
  const open = bar.value?.querySelector<HTMLElement>('[aria-pressed=true]')
  if (open && bar.value) bar.value.scrollLeft = open.offsetLeft - (bar.value.clientWidth - open.offsetWidth) / 2
}
onMounted(reveal)
watch(() => props.tab, reveal)
</script>

<template>
  <nav ref="bar" class="tabbar" aria-label="Bereiche">
    <button v-for="t in tabs" :key="t.key" type="button" :aria-pressed="tab === t.key" @click="emit('open', t.key)">{{ t.label }}<b v-if="counts?.[t.key]" class="count" :class="{ soft }">{{ counts[t.key] }}</b></button>
  </nav>
</template>
