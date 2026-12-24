<script setup lang="ts">
import { useAttrs } from 'vue'
import { questionLabel } from '@/lib/call'
import type { CallQuestion, EmergencyCall } from '@/lib/types'

/** Wer auf `adopt` hört, bekommt je Antwort einen Knopf zum Übernehmen ins Protokoll. */
defineOptions({ inheritAttrs: false })
defineProps<{ call: EmergencyCall }>()
const attrs = useAttrs()
const adopt = (topics: CallQuestion[], text: string) => (attrs.onAdopt as (q: CallQuestion[], t: string) => void)(topics, text)
</script>

<template>
  <dl class="transcript" aria-live="polite">
    <dt>Leitstelle</dt><dd>Notruf Feuerwehr, Rettungsdienst und Polizei, bitte sprechen.</dd>
    <dt class="caller">Anrufer</dt><dd class="caller">{{ call.opening }}</dd>
    <template v-for="(answer, i) in call.answers" :key="i">
      <dt>Leitstelle</dt><dd>{{ answer.said ?? questionLabel(answer.topics[0]!) }}</dd>
      <dt class="caller">Anrufer</dt>
      <dd class="caller">
        {{ answer.text }}
        <button v-if="$attrs.onAdopt" class="btn btn-small" title="Ins Protokoll übernehmen" :aria-label="`Ins Protokoll übernehmen: ${answer.said ?? questionLabel(answer.topics[0]!)}`" @click="adopt(answer.topics, answer.text)">+</button>
      </dd>
    </template>
  </dl>
</template>

<style scoped>
.transcript { display: grid; grid-template-columns: max-content 1fr; gap: 5px 12px; margin: 0; }
dt { color: var(--text-muted); font-size: 11px; line-height: 19px; }
dd { margin: 0; overflow-wrap: anywhere; color: var(--text-muted); }
dd.caller { color: #fff; }
.btn { padding: 0 7px; margin-left: 4px; }
</style>
