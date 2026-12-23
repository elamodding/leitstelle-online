<script setup lang="ts">
/** Liste von Texten, durch Komma getrennt. Leer bedeutet: Das Feld fehlt im Eintrag. */
defineProps<{ label: string }>()
const model = defineModel<string[] | undefined>()

function change(event: Event) {
  const values = (event.target as HTMLInputElement).value.split(',').map((v) => v.trim()).filter(Boolean)
  model.value = values.length ? values : undefined
}
</script>

<template>
  <label class="field">{{ label }} (durch Komma getrennt) <input class="input" :value="model?.join(', ')" @change="change" /></label>
</template>
