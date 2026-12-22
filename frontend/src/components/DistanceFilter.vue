<script setup lang="ts">
defineProps<{ label: string; options: number[] }>()
const model = defineModel<number>({ required: true })
</script>

<template>
  <fieldset>
    <legend>{{ label }}</legend>
    <button
      v-for="value in options" :key="value" type="button" class="btn btn-small" :class="{ on: model === value }"
      :aria-pressed="model === value" @click="model = value"
    >
      {{ value === 0 ? 'unbegrenzt' : `${value} km` }}
    </button>
  </fieldset>
</template>

<style scoped>
fieldset { display: flex; flex-wrap: wrap; gap: 3px; margin: 12px 0 0; padding: 0; border: 0; }
legend { padding: 0 0 4px; color: var(--text-muted); }
.on, .on:hover:not(:disabled) { background: var(--mission-working); border-color: var(--mission-working); color: #fff; font-weight: 600; }
</style>
