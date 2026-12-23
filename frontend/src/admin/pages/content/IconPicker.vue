<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { uploadedIcon } from '@/lib/icons'
import { adminApi } from '../../api'
import type { Icon } from '../../types'

/** Zeichen des Spiels oder ein hochgeladenes Symbol. */
const model = defineModel<string>({ required: true })
const icons = ref<Icon[]>([])
/** Das mitgelieferte Zeichen, zu dem man zurückkehren kann. */
const builtIn = ref(uploadedIcon(model.value) ? '' : model.value)

onMounted(async () => (icons.value = await adminApi.icons().catch(() => [])))
</script>

<template>
  <label class="field">Symbol
    <span class="row">
      <img v-if="uploadedIcon(model)" :src="uploadedIcon(model)" alt="" width="28" height="28" />
      <select v-model="model" class="input">
        <option :value="builtIn">Zeichen des Spiels{{ builtIn ? ` (${builtIn})` : '' }}</option>
        <option v-for="icon in icons" :key="icon.id" :value="icon.ref">{{ icon.name }}</option>
        <option v-if="uploadedIcon(model) && !icons.some((i) => i.ref === model)" :value="model">{{ model }}</option>
      </select>
    </span>
    <small>Eigene Symbole lädst du unter „Texte und Symbole“ hoch.</small>
  </label>
</template>

<style scoped>
.row { display: flex; align-items: center; gap: 8px; }
img { object-fit: contain; }
</style>
