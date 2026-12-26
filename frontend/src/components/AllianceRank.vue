<script setup lang="ts">
import { RIGHTS } from '@/lib/alliance'
import type { Rank } from '@/lib/types'

/** Rang im Verbund mit seiner Farbe, auf Wunsch mit seinen Rechten. */
defineProps<{ rank: Rank; rights?: boolean }>()
const list = (rank: Rank) =>
  rank.kind === 'LEADER' ? 'darf alles' : RIGHTS.filter((r) => rank.rights.includes(r.key)).map((r) => r.label).join(', ') || 'keine besonderen Rechte'
</script>

<template>
  <span class="rank"><i :style="{ background: rank.color }" aria-hidden="true" /><strong>{{ rank.name }}</strong><span v-if="rights" class="muted">{{ list(rank) }}</span></span>
</template>

<style scoped>
.rank { display: inline-flex; flex-wrap: wrap; align-items: center; gap: 2px 7px; min-width: 0; overflow-wrap: anywhere; }
i { flex: none; width: 10px; height: 10px; border-radius: 50%; }
strong { font-weight: 600; }
</style>
