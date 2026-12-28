<script setup lang="ts">
import { computed, ref } from 'vue'
import { changesOf, fieldName } from '../audit'
import type { AuditEntry } from '../types'

/** Begründung und geänderte Felder eines Eintrags im Audit-Log. */
const props = defineProps<{ entry: AuditEntry }>()
const SHOWN = 4
const LONG = 160
const changes = computed(() => changesOf(props.entry))
const all = ref(false)
const shown = computed(() => (all.value ? changes.value : changes.value.slice(0, SHOWN)))
const short = (value: unknown) => {
  const text = String(value)
  return all.value || text.length <= LONG ? text : `${text.slice(0, LONG)} …`
}
const cut = computed(() => changes.value.length > SHOWN || changes.value.some((c) => [c.before, c.after].some((v) => v !== undefined && String(v).length > LONG)))
</script>

<template>
  <p v-if="entry.reason">„{{ entry.reason }}“</p>
  <ul v-if="changes.length">
    <li v-for="change in shown" :key="change.key">
      <span class="muted">{{ fieldName(change.key) }}:</span>{{ ' ' }}
      <template v-if="change.before !== undefined"><s>{{ short(change.before) }}</s>{{ ' → ' }}</template>{{ change.after === undefined ? 'entfernt' : short(change.after) }}
    </li>
  </ul>
  <button v-if="cut" type="button" class="link" :aria-expanded="all" @click="all = !all">{{ all ? 'Weniger zeigen' : changes.length > SHOWN ? `${changes.length - SHOWN} weitere zeigen` : 'Ganz zeigen' }}</button>
</template>

<style scoped>
ul { margin: 0; padding: 0; list-style: none; overflow-wrap: anywhere; }
</style>
