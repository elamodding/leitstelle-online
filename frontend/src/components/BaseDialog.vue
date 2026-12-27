<script setup lang="ts">
import { type Component, inject, onMounted, useTemplateRef } from 'vue'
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

function closed() {
  if (props.fixed || (props.mayClose && !props.mayClose())) element.value?.showModal()
  else emit('close')
}
</script>

<template>
  <dialog ref="element" :class="{ wide, full, fit }" :aria-label="title" @close="closed" @cancel="fixed && $event.preventDefault()" @click.self="!fixed && element?.close()">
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
.content { flex: 1; min-height: 0; overflow: auto; }
footer { display: flex; flex-wrap: wrap; gap: 8px; padding: 10px 14px; background: var(--surface-2); border-top: 1px solid var(--line); }
@media (max-width: 900px) { header { flex-wrap: wrap; } }
/* Am Handy füllt jedes Fenster den Bildschirm, die Knöpfe unten bleiben erreichbar. */
@media (max-width: 600px) {
  dialog, dialog.wide, dialog.fit:not(.full) { width: 100vw; height: 100dvh; max-height: none; border: 0; border-radius: 0; }
  .frame, .fit:not(.full) .frame { height: 100%; max-height: none; }
  .close { min-width: 40px; min-height: 40px; }
  h2 { flex: 1; align-self: center; }
  footer { padding-bottom: max(10px, env(safe-area-inset-bottom)); }
}
</style>
