<script setup lang="ts">
defineProps<{ title: string }>()
</script>

<template>
  <section class="panel" :aria-label="title">
    <header>
      <h2>{{ title }}</h2>
      <div class="actions"><slot name="actions" /></div>
    </header>
    <slot name="toolbar" />
    <div class="body"><slot /></div>
  </section>
</template>

<style scoped>
.panel { display: flex; flex-direction: column; min-width: 0; min-height: 0; height: 100%; background: var(--surface-1); border-radius: var(--radius); overflow: hidden; }
/* Offene Menüs der Kopfzeile dürfen über den Rand hinaus. */
.panel:has(.actions [aria-expanded='true']) { overflow: visible; }
header { position: relative; display: flex; align-items: center; gap: 8px; min-height: 38px; padding: 4px 8px 4px 10px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
h2 { font-size: 15px; }
.actions { margin-left: auto; display: flex; gap: 6px; align-items: center; }
.body { flex: 1; min-height: 0; overflow: auto; }
</style>
