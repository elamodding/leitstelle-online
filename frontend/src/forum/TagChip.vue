<script setup lang="ts">
import type { Tag } from './types'

defineProps<{ tag: Tag }>()
</script>

<template>
  <span class="chip" :title="tag.team ? 'Vergibt nur das Team' : undefined"><span v-if="tag.emoji" aria-hidden="true">{{ tag.emoji }}</span>{{ tag.name }}</span>
</template>

<style>
/* Auch für die Knöpfe zum Auswählen. */
.chip { display: inline-flex; align-items: center; gap: 5px; padding: 1px 9px; border: 1px solid var(--border); border-radius: 999px; background: var(--surface-2); color: var(--text); font: 600 12px/18px var(--font-body); white-space: nowrap; text-decoration: none; }
a.chip:hover, button.chip:hover { border-color: var(--text-muted); color: #fff; }
.chip[aria-pressed='true'], .chip[aria-current='true'] { border-color: var(--brand-red); background: var(--brand-red); color: #fff; }
.chips { display: flex; flex-wrap: wrap; gap: 6px; margin: 0; padding: 0; border: 0; }
button.chip, .filter .chip { min-height: 32px; padding: 4px 12px; cursor: pointer; font-size: 13px; }
button.chip:disabled { opacity: .45; cursor: default; }
@media (pointer: coarse) { button.chip, .filter .chip { min-height: 40px; } a .chip { min-height: 32px; padding: 4px 12px; } }
</style>
