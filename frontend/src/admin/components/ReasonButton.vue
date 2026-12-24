<script setup lang="ts">
import { ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'

/** Knopf, der nach einer Begründung fragt. Der Spieler bekommt sie zu lesen. */
defineProps<{ title: string; text: string; disabled?: boolean }>()
const emit = defineEmits<{ confirm: [reason: string] }>()
const open = ref(false)
const reason = ref('')

function ask() {
  reason.value = ''
  open.value = true
}
function confirm() {
  open.value = false
  emit('confirm', reason.value.trim())
}
</script>

<template>
  <button type="button" class="btn btn-small" :disabled="disabled" @click="ask"><slot /></button>
  <BaseDialog v-if="open" :title="title" @close="open = false">
    <form class="form" @submit.prevent="confirm">
      <p>{{ text }}</p>
      <label class="field">Begründung <textarea v-model="reason" class="input" rows="3" maxlength="300" required /></label>
      <div class="actions">
        <button class="btn btn-primary" :disabled="!reason.trim()">{{ title }}</button>
        <button type="button" class="btn" @click="open = false">Abbrechen</button>
      </div>
    </form>
  </BaseDialog>
</template>
