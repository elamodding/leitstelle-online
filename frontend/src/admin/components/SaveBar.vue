<script setup lang="ts">
/** Leiste zum Speichern am Ende eines Formulars. Sie bleibt am unteren Rand stehen und sagt, ob noch etwas offen ist. Im Platz dazwischen stehen weitere Knöpfe. */
defineProps<{ changed: boolean | number; busy?: boolean; problem?: string }>()
defineEmits<{ discard: [] }>()
</script>

<template>
  <div class="savebar">
    <span class="state" :class="{ open: changed || problem }" role="status">
      {{ problem || (typeof changed === 'number' && changed ? `${changed} ${changed === 1 ? 'Änderung' : 'Änderungen'} noch nicht gespeichert` : changed ? 'Änderungen noch nicht gespeichert' : 'Alles gespeichert') }}
    </span>
    <slot />
    <button type="button" class="btn" :disabled="busy || !changed" @click="$emit('discard')">Verwerfen</button>
    <button class="btn btn-primary" :disabled="busy || !changed || !!problem">Speichern</button>
  </div>
</template>
