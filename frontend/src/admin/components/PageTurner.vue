<script setup lang="ts">
import { computed } from 'vue'
import { formatNumber } from '@/lib/format'

/** Blättert durch eine Liste des Servers. Ohne `total` ist nur bekannt, ob die Seite voll ist. */
const props = defineProps<{ page: number; size: number; shown: number; total?: number }>()
const emit = defineEmits<{ turn: [page: number] }>()
const from = computed(() => props.page * props.size + 1)
const to = computed(() => props.page * props.size + props.shown)
const last = computed(() => (props.total === undefined ? props.shown < props.size : to.value >= props.total))
</script>

<template>
  <nav v-if="shown || page" class="actions" aria-label="Seiten">
    <button type="button" class="btn" :disabled="page === 0" @click="emit('turn', page - 1)">Zurück</button>
    <span class="muted">{{ formatNumber(from) }} bis {{ formatNumber(to) }}<template v-if="total !== undefined"> von {{ formatNumber(total) }}</template></span>
    <button type="button" class="btn" :disabled="last" @click="emit('turn', page + 1)">Weiter</button>
  </nav>
</template>
