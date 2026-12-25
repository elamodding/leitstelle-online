<script setup lang="ts">
/** Kachel mit Outline-Icon und Zahl für die Zähler- und Filterzeilen. */
defineProps<{
  /** SVG-Pfade im 24×24-Raster, nur feste Werte aus dem Quelltext. */
  icon: string
  value: string | number
  /** Ausgeschriebene Bedeutung, für Tooltip und Screenreader. */
  label: string
  /** Kurze sichtbare Beschriftung unter der Zahl. */
  caption?: string
  disabled?: boolean
}>()
</script>

<template>
  <button type="button" class="tile" :disabled="disabled" :title="label" :aria-label="`${label}: ${value}`">
    <span class="main">
      <!-- eslint-disable-next-line vue/no-v-html -- feste, eigene SVG-Pfade -->
      <svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true" v-html="icon" />
      <b>{{ value }}</b>
    </span>
    <span v-if="caption" class="caption">{{ caption }}</span>
  </button>
</template>

<style scoped>
.tile {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 1px;
  min-width: 0; min-height: 32px; padding: 3px 2px;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: var(--radius);
  transition: background-color var(--quick), border-color var(--quick), box-shadow var(--quick);
}
.tile:hover:not(:disabled) { border-color: var(--text-muted); }
.tile[aria-pressed='true'] { background: var(--accent-strong); border-color: var(--accent); }
.main { display: flex; align-items: center; justify-content: center; gap: 4px; flex-wrap: wrap; }
svg { color: var(--tile-icon, currentColor); flex: none; }
b { color: var(--brand-white); font-variant-numeric: tabular-nums; }
.caption { font-size: 11px; line-height: 1.15; color: var(--text-muted); text-align: center; overflow-wrap: anywhere; }
.tile[aria-pressed='true'] .caption { color: #fff; }
</style>
