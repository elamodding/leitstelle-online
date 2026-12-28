<script setup lang="ts">
import { ref } from 'vue'
import { useAdmin } from '../store'
import { readStored, store } from '../remember'

/** Ausführliche Erklärung einer Seite. Beim ersten Besuch offen, danach bleibt sie so, wie man sie verlässt. */
const admin = useAdmin()
const KEY = `admin.help.${admin.page}`
const open = ref(readStored(KEY, 'auf') === 'auf')
function toggled(event: Event) {
  open.value = (event.target as HTMLDetailsElement).open
  store(KEY, open.value ? 'auf' : 'zu')
}
</script>

<template>
  <details class="help-note" :open="open" @toggle="toggled">
    <summary>So funktioniert es</summary>
    <div class="muted"><slot /></div>
  </details>
</template>

<style scoped>
.help-note { padding: 8px 12px; border-left: 3px solid var(--border); background: var(--surface-2); }
summary { color: #fff; font-weight: 600; font-size: 14px; cursor: pointer; }
.help-note > div { max-width: 95ch; padding-top: 4px; }
</style>
