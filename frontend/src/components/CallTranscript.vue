<script setup lang="ts">
import { onUnmounted, useAttrs } from 'vue'
import { questionLabel } from '@/lib/call'
import { GREETING } from '@/lib/callLines'
import type { CallQuestion, EmergencyCall, Mission } from '@/lib/types'
import { leaveCall } from '@/telephone'
import ListenButton from './ListenButton.vue'

/** Wer auf `adopt` hört, bekommt je Antwort einen Knopf zum Übernehmen ins Protokoll. */
defineOptions({ inheritAttrs: false })
const props = defineProps<{ call: EmergencyCall; mission: Mission }>()
const attrs = useAttrs()
const adopt = (topics: CallQuestion[], text: string) => (attrs.onAdopt as (q: CallQuestion[], t: string) => void)(topics, text)
// Mit dem Gespräch verschwindet auch die Stimme, egal in welchem Fenster es stand.
onUnmounted(() => leaveCall('call', props.mission.id))
</script>

<template>
  <dl class="transcript" aria-live="polite">
    <dt>Leitstelle</dt><dd>{{ GREETING }}</dd>
    <dt class="caller">Anrufer</dt><dd class="caller">{{ call.opening }} <ListenButton :mission="mission" :at="0" :text="call.opening" /></dd>
    <template v-for="(answer, i) in call.answers" :key="i">
      <dt>Leitstelle</dt><dd>{{ answer.said ?? questionLabel(answer.topics[0]!) }}</dd>
      <dt class="caller">Anrufer</dt>
      <dd class="caller">
        {{ answer.text }}
        <ListenButton :mission="mission" :at="i + 1" :text="answer.text" />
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
