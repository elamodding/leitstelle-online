<script setup lang="ts">
import type { Author } from './types'

defineProps<{ author: Author }>()
</script>

<template>
  <span class="author"><b>{{ author.name }}</b><span v-if="author.team" class="badge team">Team</span><span v-if="author.alliance" class="badge" title="Verbund">{{ author.alliance }}</span><span v-if="author.discord" class="badge" title="Schreibt auf Discord, ohne verknüpftes Spielkonto">Discord</span></span>
</template>

<style scoped>
.author { display: inline-flex; flex-wrap: wrap; align-items: center; gap: 5px; min-width: 0; }
b { overflow-wrap: anywhere; font-weight: 600; }
</style>
