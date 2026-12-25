<script setup lang="ts">
import { inject } from 'vue'
import { useLayout } from '@/layout'
import { FRAME } from '@/lib/window'
import UiIcon from './UiIcon.vue'

defineProps<{ title: string; count?: string }>()
const layout = useLayout()
const frame = inject(FRAME, undefined)

/** Erst ab dieser Strecke gilt es als Ziehen, darunter als Klick. */
const START = 6

function grab(event: PointerEvent) {
  if (!frame || !layout.wide || layout.guided || event.button !== 0 || (event.target as Element).closest('button, input, select, a, ul')) return
  const name = frame.name
  const header = event.currentTarget as HTMLElement
  const stage = header.closest('.stage')?.getBoundingClientRect()
  if (!stage) return
  header.setPointerCapture(event.pointerId)
  const from = { x: event.clientX, y: event.clientY }
  let active = false
  const onMove = (e: PointerEvent) => {
    active ||= Math.hypot(e.clientX - from.x, e.clientY - from.y) > START
    if (active) layout.dragTo(name, e.clientX - stage.x, e.clientY - stage.y)
  }
  const onKey = (e: KeyboardEvent) => {
    if (e.key === 'Escape') end(false)
  }
  const onUp = () => end(true)
  const onCancel = () => end(false)
  function end(done: boolean) {
    header.removeEventListener('pointermove', onMove)
    header.removeEventListener('pointerup', onUp)
    header.removeEventListener('pointercancel', onCancel)
    window.removeEventListener('keydown', onKey)
    if (done && active) layout.drop()
    else layout.drag = undefined
  }
  header.addEventListener('pointermove', onMove)
  header.addEventListener('pointerup', onUp)
  header.addEventListener('pointercancel', onCancel)
  window.addEventListener('keydown', onKey)
}
</script>

<template>
  <section class="panel" :class="{ collapsed: frame?.collapsed.value }" :aria-label="title">
    <header :class="{ movable: frame && layout.wide && !layout.guided }" :title="frame && layout.wide && !layout.guided ? 'Zum Verschieben ziehen' : undefined" @pointerdown="grab">
      <UiIcon v-if="frame" class="grip" name="grip" />
      <h2>{{ title }}</h2>
      <span v-if="count" class="count">{{ count }}</span>
      <span v-if="frame?.collapsed.value && frame.badge.value" class="badge" :aria-label="`${frame.badge.value} neu`">{{ frame.badge.value }}</span>
      <div v-show="!frame?.collapsed.value" class="actions"><slot name="actions" /></div>
      <button
        v-if="frame && !layout.guided" class="btn btn-small btn-quiet fold" :aria-label="frame.collapsed.value ? `${title} ausklappen` : `${title} einklappen`"
        :title="frame.collapsed.value ? 'Ausklappen' : 'Einklappen'" @click="layout.toggle(frame.name)"
      >
        <UiIcon :name="frame.collapsed.value ? 'down' : 'up'" />
      </button>
    </header>
    <!-- Nur versteckt, damit Filter und angefangene Texte erhalten bleiben. -->
    <div v-show="!frame?.collapsed.value" class="inside">
      <slot name="toolbar" />
      <div class="body"><slot /></div>
    </div>
  </section>
</template>

<style scoped>
.panel { display: flex; flex-direction: column; min-width: 0; min-height: 0; height: 100%; background: var(--surface-1); border: 1px solid var(--line); border-radius: var(--radius-large); overflow: hidden; }
/* Offene Menüs der Kopfzeile dürfen über den Rand hinaus. */
.panel:has(.actions [aria-expanded='true']) { overflow: visible; }
header { position: relative; display: flex; flex: none; align-items: center; gap: 8px; min-height: 42px; padding: 5px 6px 5px 14px; }
.movable { cursor: grab; user-select: none; touch-action: none; padding-left: 6px; }
.movable:active { cursor: grabbing; }
.grip { display: none; flex: none; color: var(--text-muted); opacity: 0.6; }
.movable:hover .grip { opacity: 1; }
h2 { min-width: 0; overflow: hidden; font-size: 15px; text-overflow: ellipsis; white-space: nowrap; }
.count { color: var(--text-muted); font-variant-numeric: tabular-nums; white-space: nowrap; }
.badge { padding: 0 7px; border-radius: 9px; background: var(--accent-strong); color: #fff; font-size: 12px; font-weight: 600; }
.actions { display: flex; flex: 1; gap: 6px; align-items: center; justify-content: flex-end; min-width: 0; }
.fold { display: none; margin-left: auto; padding: 4px 6px; }
.inside { display: flex; flex: 1; flex-direction: column; min-height: 0; }
.body { flex: 1; min-height: 0; overflow: auto; }
@media (min-width: 1200px) { .grip { display: block; } .fold { display: block; } }
@media (max-width: 1199px) { .panel { border: 0; border-radius: 0; } }
</style>
