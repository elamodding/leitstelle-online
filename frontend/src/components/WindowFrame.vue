<script setup lang="ts">
import { computed, provide, ref } from 'vue'
import { useLayout } from '@/layout'
import type { WindowKey } from '@/lib/types'
import { FRAME } from '@/lib/window'

/** Hält ein Fenster an seinem Platz. Es bleibt dabei bestehen, angefangene Eingaben gehen beim Verschieben nicht verloren. */
const props = defineProps<{ name: WindowKey; badge?: number }>()
const layout = useLayout()
const rect = computed(() => layout.arrangement.windows[props.name])
const floating = computed(() => layout.wide && layout.isFloating(props.name))
/** Freie Fenster liegen über der Karte und den Griffen, das zuletzt benutzte ganz oben. */
const Z_FLOATING = 1110
const style = computed(() => {
  if (!layout.wide || !rect.value) return undefined
  const { x, y, width, height } = rect.value
  const level = layout.shown.floating.findIndex((f) => f.key === props.name)
  return { left: `${x}px`, top: `${y}px`, width: `${width}px`, height: `${height}px`, zIndex: level < 0 ? undefined : Z_FLOATING + level }
})
const collapsed = computed(() => layout.wide && layout.isCollapsed(props.name))
provide(FRAME, { name: props.name, collapsed, badge: computed(() => props.badge ?? 0) })

const EDGES = ['n', 'e', 's', 'w', 'ne', 'nw', 'sw', 'se']
const edges = computed(() => (collapsed.value ? ['e', 'w'] : EDGES))
const sizing = ref(false)
function startSizing(edge: string, event: PointerEvent) {
  const handle = event.currentTarget as HTMLElement
  handle.setPointerCapture(event.pointerId)
  const from = layout.layout
  const at = { x: event.clientX, y: event.clientY }
  sizing.value = true
  const onMove = (e: PointerEvent) => layout.stretchFrom(from, props.name, edge, e.clientX - at.x, e.clientY - at.y)
  const end = () => {
    sizing.value = false
    handle.removeEventListener('pointermove', onMove)
    handle.removeEventListener('lostpointercapture', end)
  }
  handle.addEventListener('pointermove', onMove)
  handle.addEventListener('lostpointercapture', end)
}
const STEP = 20
function sizeByKey(event: KeyboardEvent) {
  const by = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[event.key]
  if (!by) return
  event.preventDefault()
  layout.stretchFrom(layout.layout, props.name, 'se', by[0]! * STEP, by[1]! * STEP)
}
</script>

<template>
  <div class="window" :class="{ away: layout.wide && !rect, dragged: layout.drag?.key === name && !floating, floating, moving: sizing || layout.drag?.key === name }" :style="style" @pointerdown.capture="floating && layout.front(name)">
    <slot />
    <template v-if="floating && !layout.guided">
      <i
        v-for="edge in edges" :key="edge" class="edge" :class="edge" :role="edge === 'se' ? 'button' : undefined" :tabindex="edge === 'se' ? 0 : undefined"
        :aria-label="edge === 'se' ? 'Größe ändern, mit den Pfeiltasten oder durch Ziehen' : undefined" @pointerdown.prevent="startSizing(edge, $event)" @keydown="edge === 'se' && sizeByKey($event)"
      />
    </template>
  </div>
</template>

<style scoped>
.window { min-width: 0; min-height: 0; }
.away { display: none !important; }
@media (min-width: 1200px) {
  .window { position: absolute; transition: left var(--calm) var(--ease), top var(--calm) var(--ease), width var(--calm) var(--ease), height var(--calm) var(--ease), opacity var(--quick), filter var(--calm); animation: show-up var(--calm) var(--ease); }
  .floating { filter: drop-shadow(0 10px 22px rgb(4 10 18 / 55%)); }
  .moving { transition: none; }
  .floating.moving { filter: drop-shadow(0 18px 34px rgb(4 10 18 / 75%)); }
  /* Offene Menüs ragen über die Nachbarn. */
  .window:has(.actions [aria-expanded='true']) { z-index: 1200 !important; }
  .dragged { opacity: 0.45; }
  .edge { position: absolute; touch-action: none; }
  .n, .s { left: 10px; right: 10px; height: 8px; cursor: ns-resize; }
  .e, .w { top: 10px; bottom: 10px; width: 8px; cursor: ew-resize; }
  .n { top: -4px; } .s { bottom: -4px; } .e { right: -4px; } .w { left: -4px; }
  .ne, .nw, .se, .sw { width: 16px; height: 16px; }
  .ne, .sw { cursor: nesw-resize; } .nw, .se { cursor: nwse-resize; }
  .ne { top: -4px; right: -4px; } .nw { top: -4px; left: -4px; } .sw { bottom: -4px; left: -4px; } .se { right: -4px; bottom: -4px; }
  .se::after { content: ''; position: absolute; right: 8px; bottom: 8px; width: 8px; height: 8px; border: solid var(--text-muted); border-width: 0 2px 2px 0; border-radius: 0 0 4px; opacity: 0.7; }
}
@keyframes show-up { from { opacity: 0; transform: translateY(10px); } }
</style>
