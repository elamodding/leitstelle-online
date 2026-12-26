<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, useId, useTemplateRef, watch } from 'vue'
import UiIcon from './UiIcon.vue'

/** Mehrere Punkte des Hauptmenüs hinter einem: am großen Bildschirm klappen sie neben der Leiste auf, sonst darunter. */
const open = defineModel<boolean>('open', { required: true })
const { label } = defineProps<{ icon: InstanceType<typeof UiIcon>['$props']['name']; label: string; /** Überschrift im aufgeklappten Menü */ title?: string; count?: number; /** Wofür die Zahl steht, zum Vorlesen */ counted?: string; highlight?: boolean }>()
const button = useTemplateRef<HTMLButtonElement>('button')
const panel = useTemplateRef<HTMLElement>('panel')
const place = ref<Record<string, string>>({})
const id = useId()
const EDGE = 8

/** Neben der Leiste, auf der Seite mit Platz und ganz im Bild. */
function arrange() {
  const [from, box] = [button.value?.getBoundingClientRect(), panel.value]
  if (!from || !box || !window.matchMedia('(min-width: 1200px)').matches) return void (place.value = {})
  const left = from.left < window.innerWidth / 2 ? from.right + EDGE : from.left - EDGE - box.offsetWidth
  place.value = { left: `${left}px`, top: `${Math.max(EDGE, Math.min(from.top, window.innerHeight - EDGE - box.offsetHeight))}px` }
}
watch(open, (now) => now && void nextTick(arrange))
function escape(event: KeyboardEvent) {
  if (!open.value) return
  event.stopPropagation()
  open.value = false
  button.value?.focus()
}
onMounted(() => window.addEventListener('resize', arrange))
onBeforeUnmount(() => window.removeEventListener('resize', arrange))
</script>

<template>
  <div class="group" @keydown.esc="escape">
    <button ref="button" class="item more" :class="{ event: highlight }" :aria-expanded="open" :aria-controls="id" :aria-label="count ? `${label}, ${count} ${counted}` : label" @click="open = !open">
      <UiIcon :name="icon" :size="20" /><span>{{ label }}</span><b v-if="count">{{ count }}</b><UiIcon class="turn" name="down" :size="12" />
    </button>
    <div v-show="open" :id="id" ref="panel" class="panel" :style="place">
      <strong>{{ title ?? label }}</strong>
      <slot />
    </div>
  </div>
</template>

<style scoped>
.group { display: contents; }
.turn { transition: rotate var(--quick); opacity: 0.7; }
[aria-expanded='true'] .turn { rotate: 180deg; }
@media (min-width: 1200px) {
  .turn { position: absolute; top: 12px; right: 7px; rotate: -90deg; }
  [aria-expanded='true'] .turn { rotate: 90deg; }
  .panel { position: fixed; z-index: 1300; display: grid; gap: 2px; width: 230px; padding: 8px; background: var(--surface-2); border: 1px solid var(--border); border-radius: var(--radius-large); box-shadow: var(--shadow); animation: unfold var(--quick) var(--ease); }
  .panel > strong { padding: 4px 12px 6px; color: var(--text-muted); font: 600 15px var(--font-head); overflow: hidden; text-overflow: ellipsis; }
}
@media (max-width: 1199px) {
  .panel { flex: none; margin-left: 20px; border-left: 2px solid var(--border); }
  .panel > strong { display: none; }
}
@keyframes unfold { from { opacity: 0; transform: translateX(-6px); } }
</style>
