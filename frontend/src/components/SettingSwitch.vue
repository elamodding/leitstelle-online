<script setup lang="ts">
/** Eine Zeile zum Ein- und Ausschalten: links steht, worum es geht, rechts sitzt der Schalter. */
defineProps<{ on: boolean; label: string; hint?: string; disabled?: boolean }>()
const emit = defineEmits<{ change: [on: boolean] }>()
</script>

<template>
  <label class="setting">
    <span>{{ label }}<small v-if="hint" class="muted">{{ hint }}</small></span>
    <input type="checkbox" role="switch" :checked="on" :disabled="disabled" @change="emit('change', ($event.target as HTMLInputElement).checked)" />
  </label>
</template>

<style scoped>
.setting { display: grid; grid-template-columns: 1fr auto; gap: 16px; align-items: center; padding: 11px 0; cursor: pointer; }
.setting + .setting { border-top: 1px solid var(--line); }
small { display: block; margin-top: 2px; }
input { position: relative; appearance: none; width: 42px; height: 24px; margin: 0; background: var(--surface-3); border: 1px solid var(--border); border-radius: 12px; cursor: pointer; transition: background-color var(--quick); }
input::after { content: ''; position: absolute; top: 3px; left: 3px; width: 16px; height: 16px; border-radius: 50%; background: var(--text-muted); transition: translate var(--quick), background-color var(--quick); }
input:checked { background: var(--brand-red); border-color: var(--brand-red); }
input:checked::after { translate: 18px 0; background: #fff; }
</style>
