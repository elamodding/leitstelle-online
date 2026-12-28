<script setup lang="ts">
import { computed } from 'vue'
import UiIcon from '@/components/UiIcon.vue'

const props = defineProps<{ page: number; pages: number; to: (page: number) => string }>()
/** Erste, letzte und die Seiten rund um die jetzige, dazwischen eine Lücke. */
const shown = computed(() => {
  const near = [1, props.page - 1, props.page, props.page + 1, props.pages].filter((p) => p >= 1 && p <= props.pages)
  return [...new Set(near)].sort((a, b) => a - b)
})
</script>

<template>
  <nav v-if="pages > 1" class="pages" aria-label="Seiten">
    <a v-if="page > 1" class="btn btn-small" :href="to(page - 1)" aria-label="Vorige Seite"><UiIcon name="left" :size="14" /></a>
    <template v-for="(p, i) in shown" :key="p">
      <span v-if="i && p - shown[i - 1]! > 1" class="muted">…</span>
      <a class="btn btn-small" :class="{ now: p === page }" :href="to(p)" :aria-current="p === page ? 'page' : undefined" :aria-label="`Seite ${p}`">{{ p }}</a>
    </template>
    <a v-if="page < pages" class="btn btn-small" :href="to(page + 1)" aria-label="Nächste Seite"><UiIcon name="right" :size="14" /></a>
  </nav>
</template>

<style scoped>
.pages { display: flex; flex-wrap: wrap; align-items: center; gap: 5px; }
.now { border-color: var(--brand-red); color: #fff; }
@media (pointer: coarse) { .btn { min-width: 40px; padding-block: 8px; text-align: center; } }
</style>
