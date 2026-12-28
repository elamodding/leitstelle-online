<script setup lang="ts">
import { type Component, inject, onBeforeUnmount, onMounted, useTemplateRef } from 'vue'
import { openLayer } from '@/lib/back'
import UiIcon from './UiIcon.vue'

/** `fixed`: ohne Schließen. `mayClose` hält den Dialog offen, wenn es nach einer Rückfrage nein sagt. */
const props = defineProps<{ title: string; wide?: boolean; full?: boolean; fit?: boolean; fixed?: boolean; mayClose?: () => boolean }>()
const emit = defineEmits<{ close: [] }>()
const element = useTemplateRef<HTMLDialogElement>('element')
const frame = useTemplateRef<HTMLDivElement>('frame')
defineExpose({ focus: () => frame.value?.focus() })

/** Was über jedem Fenster sichtbar bleibt. Außerhalb eines nativen Dialogs wäre es gesperrt. */
const overlay = inject<Component | undefined>('dialogOverlay', undefined)

// Das native Dialog-Element übernimmt Esc, Fokusfalle und Hintergrundsperre.
onMounted(() => element.value?.showModal())
onBeforeUnmount(openLayer(() => !props.fixed && element.value?.close()))

/** Scrollen darf nur der Inhalt. Ältere Browser schieben sonst beim Antippen eines Feldes den Kopf mit „Schließen“ aus dem Bild. */
function hold(event: Event) {
  const box = event.target as HTMLElement
  if (box === element.value || box === frame.value) box.scrollTop = box.scrollLeft = 0
}

function closed() {
  if (props.fixed || (props.mayClose && !props.mayClose())) element.value?.showModal()
  else emit('close')
}
</script>

<template>
  <dialog ref="element" :class="{ wide, full, fit }" :aria-label="title" @close="closed" @cancel="fixed && $event.preventDefault()" @click.self="!fixed && element?.close()" @scroll.capture="hold">
    <!-- Der Rahmen erhält den ersten Fokus, damit Tastenkürzel nicht versehentlich „Schließen“ auslösen. -->
    <div ref="frame" class="frame" tabindex="-1" autofocus>
      <header>
        <slot name="title"><h2>{{ title }}</h2></slot>
        <button v-if="!fixed" class="btn btn-small btn-quiet close" data-guide="close" aria-label="Schließen" @click="element?.close()"><UiIcon name="close" /></button>
      </header>
      <div class="content"><slot /></div>
      <footer v-if="$slots.footer"><slot name="footer" /></footer>
    </div>
    <component :is="overlay" v-if="overlay" />
  </dialog>
</template>

<style scoped>
dialog { width: min(720px, 95vw); max-width: none; max-height: 92vh; padding: 0; border: 1px solid var(--border); border-radius: var(--radius-large); background: var(--surface-1); color: inherit; overflow: hidden; }
/* Eigener Block: Hintereinander geschrieben bliebe nach dem Bauen nur der zweite Wert übrig, und ältere iPhones hätten keinen. */
@supports (overflow: clip) { dialog { overflow: clip; } }
dialog:focus-visible { outline: none; }
dialog.wide { width: 95vw; height: 94vh; max-height: none; }
/* So hoch wie der Inhalt, höchstens wie ein großes Fenster. */
dialog.fit:not(.full) { width: min(95vw, 1150px); height: fit-content; max-height: 94vh; }
dialog.full { width: 100vw; height: 100vh; max-height: none; border: 0; border-radius: 0; }
.frame:focus { outline: none; }
dialog::backdrop { background: rgb(0 0 0 / 68%); }
dialog[open] { animation: rise var(--calm) var(--ease); }
dialog[open]::backdrop { animation: dim var(--calm); }
@keyframes rise { from { opacity: 0; transform: translateY(10px); } }
@keyframes dim { from { opacity: 0; } }
.frame { display: flex; flex-direction: column; max-height: 92vh; }
.wide .frame, .full .frame { height: 100%; max-height: none; }
.fit:not(.full) .frame { height: auto; max-height: calc(94vh - 2px); }
header { display: flex; align-items: flex-start; gap: 12px; padding: 12px 14px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
h2 { font-size: 17px; }
.close { margin-left: auto; font-size: 15px; }
/* Ohne `relative` zählen versteckte Beschriftungen zum Fenster statt zum Inhalt und machen es scrollbar. */
.content { position: relative; flex: 1; min-height: 0; overflow: auto; overscroll-behavior: contain; }
footer { display: flex; flex-wrap: wrap; gap: 8px; padding: 10px 14px; background: var(--surface-2); border-top: 1px solid var(--line); }
@media (max-width: 900px) { header { flex-wrap: wrap; } }
@media (pointer: coarse) { .close { min-width: 44px; min-height: 44px; font-size: 20px; background: var(--surface-3); border-color: var(--border); } }
/* Am Handy füllt jedes Fenster den Bildschirm, auch quer. Kopf und Fuß weichen Kamera und Statusleiste aus. */
@media (max-width: 600px), (max-height: 500px) {
  dialog, dialog.wide, dialog.full, dialog.fit:not(.full) { width: 100vw; height: 100vh; max-height: none; border: 0; border-radius: 0; }
  .frame, .fit:not(.full) .frame { box-sizing: border-box; height: 100%; max-height: none; padding: env(safe-area-inset-top) env(safe-area-inset-right) 0 env(safe-area-inset-left); }
  h2 { flex: 1; align-self: center; }
  footer { padding-bottom: max(10px, env(safe-area-inset-bottom)); }
}
/* Als Vollbild auf dem Tablet liegt der Kopf sonst ebenfalls unter der Statusleiste. */
.full .frame { box-sizing: border-box; padding-top: env(safe-area-inset-top); }
/* `vh` rechnet auf Tablets ohne die Leisten des Browsers: Große Fenster ragten oben heraus, mitsamt „Schließen“. */
@supports (height: 100dvh) {
  dialog { max-height: 92dvh; }
  dialog.wide { height: 94dvh; max-height: none; }
  dialog.fit:not(.full) { max-height: 94dvh; }
  .frame { max-height: 92dvh; }
  .wide .frame, .full .frame { max-height: none; }
  .fit:not(.full) .frame { max-height: calc(94dvh - 2px); }
  dialog.full { height: 100dvh; }
  @media (max-width: 600px), (max-height: 500px) {
    dialog, dialog.wide, dialog.full, dialog.fit:not(.full) { height: 100dvh; max-height: none; }
    .frame, .fit:not(.full) .frame { max-height: none; }
  }
}
</style>
