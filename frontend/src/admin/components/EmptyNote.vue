<script setup lang="ts">
import UiIcon from '@/components/UiIcon.vue'

/** Statt einer leeren Seite: was hier stehen würde und wie es dazu kommt. */
withDefaults(defineProps<{ icon?: InstanceType<typeof UiIcon>['$props']['name']; title: string }>(), { icon: 'search' })
</script>

<template>
  <div class="empty-note">
    <UiIcon :name="icon" :size="26" />
    <strong>{{ title }}</strong>
    <p v-if="$slots.default" class="muted"><slot /></p>
    <div v-if="$slots.action" class="actions"><slot name="action" /></div>
  </div>
</template>

<style scoped>
.empty-note { display: grid; justify-items: center; gap: 6px; padding: 34px 16px; border: 1px dashed var(--border); border-radius: var(--radius); text-align: center; }
.empty-note .ui-icon { color: var(--text-muted); }
strong { color: #fff; font-size: 16px; font-weight: 600; }
p { max-width: 60ch; }
</style>
