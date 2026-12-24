<script setup lang="ts">
import { ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'

/** Knopf mit Rückfrage. `word` verlangt zusätzlich die Eingabe dieses Wortes, für Endgültiges. */
defineProps<{ title: string; text: string; word?: string; disabled?: boolean; small?: boolean }>()
const emit = defineEmits<{ open: []; confirm: [] }>()
const open = ref(false)
const typed = ref('')

function ask() {
  emit('open')
  typed.value = ''
  open.value = true
}
function confirm() {
  open.value = false
  emit('confirm')
}
</script>

<template>
  <button type="button" class="btn" :class="{ 'btn-small': small }" :disabled="disabled" @click="ask"><slot /></button>
  <BaseDialog v-if="open" :title="title" @close="open = false">
    <form class="form" @submit.prevent="confirm">
      <p>{{ text }}</p>
      <label v-if="word" class="field">Zur Bestätigung „{{ word }}“ eingeben <input v-model="typed" class="input" autocomplete="off" /></label>
      <div class="actions">
        <button class="btn btn-primary" :disabled="word !== undefined && typed.trim() !== word">{{ title }}</button>
        <button type="button" class="btn" @click="open = false">Abbrechen</button>
      </div>
    </form>
  </BaseDialog>
</template>
