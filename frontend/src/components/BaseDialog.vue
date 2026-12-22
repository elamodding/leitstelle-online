<script setup lang="ts">
import { onMounted, useTemplateRef } from 'vue'

defineProps<{ title: string; wide?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const element = useTemplateRef<HTMLDialogElement>('element')

// Das native Dialog-Element übernimmt Esc, Fokusfalle und Hintergrundsperre.
onMounted(() => element.value?.showModal())
</script>

<template>
  <dialog ref="element" :class="{ wide }" :aria-label="title" @close="emit('close')" @click.self="element?.close()">
    <div class="frame">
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
dialog::backdrop { background: rgb(0 0 0 / 70%); }
.frame { display: flex; flex-direction: column; max-height: 92vh; }
.wide .frame { height: 100%; max-height: none; }
header { display: flex; align-items: flex-start; gap: 12px; padding: 10px 12px; background: var(--surface-3); }
h2 { font-size: 17px; }
.close { margin-left: auto; font-size: 15px; }
.content { flex: 1; min-height: 0; overflow: auto; }
footer { display: flex; gap: 8px; padding: 10px 12px; background: var(--surface-3); }
</style>
