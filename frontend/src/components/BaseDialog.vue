<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'

/** `mayClose` hält den Dialog offen, wenn es nach einer Rückfrage nein sagt. */
const props = defineProps<{ title: string; wide?: boolean; full?: boolean; mayClose?: () => boolean }>()
const emit = defineEmits<{ close: [] }>()
const element = useTemplateRef<HTMLDialogElement>('element')
const frame = useTemplateRef<HTMLDivElement>('frame')
defineExpose({ focus: () => frame.value?.focus() })

// Das native Dialog-Element übernimmt Esc, Fokusfalle und Hintergrundsperre.
onMounted(() => element.value?.showModal())

function closed() {
  if (props.mayClose && !props.mayClose()) element.value?.showModal()
  else emit('close')
}
</script>

<template>
  <dialog ref="element" :class="{ wide, full }" :aria-label="title" @close="closed" @click.self="element?.close()">
    <!-- Der Rahmen erhält den ersten Fokus, damit Tastenkürzel nicht versehentlich „Schließen“ auslösen. -->
    <div ref="frame" class="frame" tabindex="-1" autofocus>
      <header>
        <slot name="title"><h2>{{ title }}</h2></slot>
        <button class="btn btn-small close" aria-label="Schließen" @click="element?.close()">✕</button>
      </header>
      <div class="content"><slot /></div>
      <footer v-if="$slots.footer"><slot name="footer" /></footer>
    </div>
  </dialog>
</template>

<style scoped>
dialog { width: min(720px, 95vw); max-width: none; max-height: 92vh; padding: 0; border: 1px solid #4a4a4a; border-radius: 6px; background: var(--surface-1); color: inherit; overflow: hidden; }
dialog:focus-visible { outline: none; }
dialog.wide { width: 95vw; height: 94vh; max-height: none; }
dialog.full { width: 100vw; height: 100vh; border: 0; border-radius: 0; }
.frame:focus { outline: none; }
dialog::backdrop { background: rgb(0 0 0 / 70%); }
.frame { display: flex; flex-direction: column; max-height: 92vh; }
.wide .frame { height: 100%; max-height: none; }
header { display: flex; align-items: flex-start; gap: 12px; padding: 10px 12px; background: var(--surface-3); }
h2 { font-size: 17px; }
.close { margin-left: auto; font-size: 15px; }
.content { flex: 1; min-height: 0; overflow: auto; }
footer { display: flex; flex-wrap: wrap; gap: 8px; padding: 10px 12px; background: var(--surface-3); }
@media (max-width: 900px) { header { flex-wrap: wrap; } }
/* Am Handy füllt jedes Fenster den Bildschirm, die Knöpfe unten bleiben erreichbar. */
@media (max-width: 600px) {
  dialog, dialog.wide { width: 100vw; height: 100dvh; max-height: none; border: 0; border-radius: 0; }
  .frame { height: 100%; max-height: none; }
  .close { min-width: 40px; min-height: 40px; }
  h2 { flex: 1; align-self: center; }
  footer { padding-bottom: max(10px, env(safe-area-inset-bottom)); }
}
</style>
