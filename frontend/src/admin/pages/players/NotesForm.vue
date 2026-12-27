<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Account } from '../../types'
import { useUnsaved } from '../../unsaved'
import { useRestrictions } from './restrictions'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const notes = ref(props.account.notes)
/** Der Server speichert ohne Leerzeichen am Rand. */
const changed = computed(() => notes.value.trim() !== props.account.notes)
/** Stand eines anderen Teammitglieds, der während des Schreibens dazukam. */
const theirs = ref<string>()
watch(() => props.account.notes, (value, before) => {
  // Nur ein unveränderter Entwurf wird ersetzt, sonst ginge beim Aktualisieren der eigene Text verloren.
  theirs.value = notes.value.trim() === before || !changed.value ? undefined : value
  if (theirs.value === undefined) notes.value = value
})
function adopt() {
  notes.value = props.account.notes
  theirs.value = undefined
}
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
useUnsaved(() => changed.value)
</script>

<template>
  <form class="box" @submit.prevent="save('Notizen gespeichert', { notes })">
    <h2>Notizen des Teams</h2>
    <textarea v-model="notes" class="input" maxlength="5000" rows="5" aria-label="Notizen" placeholder="Sieht nur das Team." />
    <p v-if="theirs !== undefined && changed" role="alert">Inzwischen hat jemand anders gespeichert: „{{ theirs || 'leer' }}“. Speichern ersetzt das durch deinen Text.</p>
    <div class="actions">
      <button class="btn" :class="{ 'btn-primary': changed }" :disabled="busy || !changed">Speichern</button>
      <button v-if="theirs !== undefined && changed" type="button" class="btn" @click="adopt">Den anderen Text übernehmen</button>
    </div>
  </form>
</template>
