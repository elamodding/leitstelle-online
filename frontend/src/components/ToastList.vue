<script setup lang="ts">
import { nextTick, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'

const game = useGame()
const layer = useTemplateRef<HTMLDivElement>('layer')

// Als Popover liegt die Liste auch über offenen Dialogen. Erneutes Öffnen holt sie wieder ganz nach vorn.
watch(() => game.toasts.length, async (count, before) => {
  if (count <= before) return
  await nextTick()
  if (layer.value?.matches(':popover-open')) layer.value.hidePopover()
  layer.value?.showPopover()
})
</script>

<template>
  <div ref="layer" popover="manual" class="layer" role="status">
    <TransitionGroup tag="div" name="toast" class="toasts">
      <div v-for="toast in game.toasts" :key="toast.id" class="toast" :class="toast.kind">{{ toast.text }}</div>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.layer { inset: auto 0 20px; width: auto; margin: 0; padding: 0; border: 0; background: none; overflow: visible; pointer-events: none; }
.toasts { display: grid; gap: 8px; justify-items: center; }
.toast { background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); padding: 9px 14px; color: #fff; box-shadow: 0 4px 16px rgb(0 0 0 / 50%); }
.success { background: #1d5c2b; border-color: #2f9e44; }
.error { background: #6b1216; border-color: var(--brand-red); }
.toast-enter-active, .toast-leave-active { transition: opacity var(--calm), transform var(--calm) var(--ease); }
.toast-enter-from, .toast-leave-to { opacity: 0; transform: translateY(8px); }
</style>
