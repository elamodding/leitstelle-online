<script setup lang="ts">
import { ref, watch } from 'vue'
import type { Account } from '../../types'
import { useUnsaved } from '../../unsaved'
import { useRestrictions } from './restrictions'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const notes = ref('')
watch(() => props.account.notes, (value) => (notes.value = value), { immediate: true })
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
useUnsaved(() => notes.value !== props.account.notes)
</script>

<template>
  <form class="box" @submit.prevent="save('Notizen gespeichert', { notes })">
    <h2>Notizen des Teams</h2>
    <textarea v-model="notes" class="input" maxlength="5000" rows="5" aria-label="Notizen" placeholder="Sieht nur das Team." />
    <div class="actions"><button class="btn" :class="{ 'btn-primary': notes !== account.notes }" :disabled="busy || notes === account.notes">Speichern</button></div>
  </form>
</template>
