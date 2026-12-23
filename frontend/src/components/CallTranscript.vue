<script setup lang="ts">
import { questionLabel } from '@/lib/call'
import type { EmergencyCall } from '@/lib/types'

defineProps<{ call: EmergencyCall }>()
</script>

<template>
  <dl class="transcript" aria-live="polite">
    <dt>Leitstelle</dt><dd>Notruf Feuerwehr, Rettungsdienst und Polizei, bitte sprechen.</dd>
    <dt class="caller">Anrufer</dt><dd class="caller">{{ call.opening }}</dd>
    <template v-for="answer in call.answers" :key="answer.question">
      <dt>Leitstelle</dt><dd>{{ questionLabel(answer.question) }}</dd>
      <dt class="caller">Anrufer</dt><dd class="caller">{{ answer.text }}</dd>
    </template>
  </dl>
</template>

<style scoped>
.transcript { display: grid; grid-template-columns: max-content 1fr; gap: 5px 12px; margin: 0; }
dt { color: var(--text-muted); font-size: 11px; line-height: 19px; }
dd { margin: 0; overflow-wrap: anywhere; color: var(--text-muted); }
dd.caller { color: #fff; }
</style>
