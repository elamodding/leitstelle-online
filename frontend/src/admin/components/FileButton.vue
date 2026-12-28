<script setup lang="ts">
import { ref, useTemplateRef } from 'vue'
import UiIcon from '@/components/UiIcon.vue'

/** Dateiauswahl als Knopf. Der des Browsers spricht dessen Sprache und sieht überall anders aus. Dateien lassen sich auch hineinziehen. */
const props = defineProps<{ accept: string; label: string; file?: File; disabled?: boolean }>()
const emit = defineEmits<{ pick: [file: File] }>()
const input = useTemplateRef<HTMLInputElement>('input')
const over = ref(false)

function take(files: FileList | null | undefined) {
  const file = files?.[0]
  if (file && !props.disabled) emit('pick', file)
  // Sonst meldet der Browser dieselbe Datei kein zweites Mal.
  if (input.value) input.value.value = ''
}
function drop(event: DragEvent) {
  over.value = false
  const file = event.dataTransfer?.files[0]
  if (!file || !props.accept.split(',').some((a) => (a.startsWith('.') ? file.name.toLowerCase().endsWith(a) : a === file.type))) return
  take(event.dataTransfer?.files)
}
const size = (bytes: number) => (bytes < 1_000_000 ? `${Math.ceil(bytes / 1000)} KB` : `${(bytes / 1_000_000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} MB`)
</script>

<template>
  <span class="file" @dragover.prevent="over = true" @dragleave="over = false" @drop.prevent="drop">
    <button type="button" class="btn" :class="{ over }" :disabled="disabled" @click="input?.click()"><UiIcon name="plus" :size="14" /> {{ label }}</button>
    <span v-if="file" class="muted">{{ file.name }}, {{ size(file.size) }}</span>
    <input ref="input" type="file" :accept="accept" hidden @change="take(input?.files)" />
  </span>
</template>

<style scoped>
.file { display: inline-flex; flex-wrap: wrap; align-items: center; gap: 4px 10px; min-width: 0; overflow-wrap: anywhere; }
.btn { display: inline-flex; align-items: center; gap: 6px; }
.over { border-style: dashed; border-color: #fff; background: var(--hover); }
</style>
