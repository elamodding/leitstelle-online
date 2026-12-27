<script setup lang="ts">
import type { Popup } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import FormattedText from './FormattedText.vue'

/** Nachricht des Teams. Der Admin-Bereich zeigt damit auch die Vorschau. */
defineProps<{ popup: Omit<Popup, 'id' | 'round'> }>()
const emit = defineEmits<{ close: [] }>()
</script>

<template>
  <BaseDialog :title="popup.title" @close="emit('close')">
    <template #title>
      <div class="head" :class="{ warning: popup.level === 'WARNING' }"><small>{{ popup.level === 'WARNING' ? 'Wichtig, vom Team' : 'Nachricht vom Team' }}</small><h2>{{ popup.title }}</h2></div>
    </template>
    <div class="text"><FormattedText :text="popup.text" /></div>
    <template #footer>
      <a v-if="popup.button && popup.link" class="btn btn-primary" :href="popup.link" target="_blank" rel="noopener noreferrer" @click="emit('close')">{{ popup.button }}</a>
      <button class="btn" :class="{ 'btn-primary': !popup.link }" @click="emit('close')">Verstanden</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.head { min-width: 0; padding-left: 12px; border-left: 4px solid var(--brand-red); }
.head small { color: var(--text-muted); }
.head h2 { font-size: 22px; line-height: 1.2; overflow-wrap: anywhere; }
.warning { border-color: #f59f00; }
.warning small { color: #ffc078; font-weight: 600; }
.text { padding: 18px 20px; font-size: 16px; }
</style>
