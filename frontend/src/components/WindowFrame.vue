<script setup lang="ts">
import { computed, provide } from 'vue'
import { useLayout } from '@/layout'
import type { WindowKey } from '@/lib/types'
import { FRAME } from '@/lib/window'

/** Hält ein Fenster an seinem Platz. Es bleibt dabei bestehen, angefangene Eingaben gehen beim Verschieben nicht verloren. */
const props = defineProps<{ name: WindowKey; badge?: number }>()
const layout = useLayout()
const rect = computed(() => layout.arrangement.windows[props.name])
const style = computed(() => (layout.wide && rect.value
  ? { left: `${rect.value.x}px`, top: `${rect.value.y}px`, width: `${rect.value.width}px`, height: `${rect.value.height}px` } : undefined))
const collapsed = computed(() => layout.wide && layout.isCollapsed(props.name))
provide(FRAME, { name: props.name, collapsed, badge: computed(() => props.badge ?? 0) })
</script>

<template>
  <div class="window" :class="{ away: layout.wide && !rect, dragged: layout.drag?.key === name }" :style="style"><slot /></div>
</template>

<style scoped>
.window { min-width: 0; min-height: 0; }
.away { display: none !important; }
@media (min-width: 1200px) {
  .window { position: absolute; transition: left var(--calm) var(--ease), top var(--calm) var(--ease), width var(--calm) var(--ease), height var(--calm) var(--ease), opacity var(--quick); }
  /* Offene Menüs ragen über die Nachbarn. */
  .window:has(.actions [aria-expanded='true']) { z-index: 1200; }
  .dragged { opacity: 0.45; }
}
</style>
