<script setup lang="ts">
import { computed } from 'vue'
import { changesOf } from '../audit'
import type { AuditEntry } from '../types'

/** Begründung und geänderte Felder eines Eintrags im Audit-Log. */
const props = defineProps<{ entry: AuditEntry }>()
const changes = computed(() => changesOf(props.entry))
</script>

<template>
  <p v-if="entry.reason">„{{ entry.reason }}“</p>
  <ul v-if="changes.length">
    <li v-for="change in changes" :key="change.key">
      <span class="muted">{{ change.key }}:</span>{{ ' ' }}
      <template v-if="change.before !== undefined"><s>{{ change.before }}</s>{{ ' → ' }}</template>{{ change.after ?? 'entfernt' }}
    </li>
  </ul>
</template>

<style scoped>
ul { margin: 0; padding: 0; list-style: none; overflow-wrap: anywhere; }
</style>
