<script setup lang="ts">
import { computed, ref } from 'vue'
import { answered, emptyAnswer } from '@/lib/feedback'
import type { Popup, PopupAnswer } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import FeedbackQuestion from './FeedbackQuestion.vue'
import FormattedText from './FormattedText.vue'

/** Nachricht des Teams, auf Wunsch mit einer Frage. Der Admin-Bereich zeigt damit auch die Vorschau. `send` meldet, ob die Antwort ankam. */
const props = defineProps<{ popup: Omit<Popup, 'id' | 'round'>; send?: (answer: PopupAnswer) => Promise<boolean> }>()
const emit = defineEmits<{ close: [] }>()
const answer = ref(emptyAnswer())
const busy = ref(false)
const ready = computed(() => !!props.popup.question && answered(props.popup.question, answer.value))

async function submit() {
  busy.value = true
  const sent = props.send ? await props.send(answer.value) : true
  busy.value = false
  if (sent) emit('close')
}
</script>

<template>
  <BaseDialog :title="popup.title" @close="emit('close')">
    <template #title>
      <div class="head" :class="{ warning: popup.level === 'WARNING' }"><small>{{ popup.level === 'WARNING' ? 'Wichtig, vom Team' : popup.question ? 'Das Team möchte deine Meinung wissen' : popup.wish ? 'Ein Gruß von deinem Team' : 'Nachricht vom Team' }}</small><h2>{{ popup.title }}</h2></div>
    </template>
    <div class="text"><FormattedText :text="popup.text" /></div>
    <FeedbackQuestion v-if="popup.question" v-model="answer" :question="popup.question" />
    <template #footer>
      <!-- Mit einer Frage bleibt das Fenster offen, sonst ginge die Antwort verloren. -->
      <a v-if="popup.button && popup.link" class="btn" :class="{ 'btn-primary': !popup.question }" :href="popup.link" target="_blank" rel="noopener noreferrer" @click="popup.question || emit('close')">{{ popup.button }}</a>
      <template v-if="popup.question">
        <button class="btn" @click="emit('close')">Nicht antworten</button>
        <button class="btn btn-primary" :disabled="busy || !ready" @click="submit">Antwort senden</button>
      </template>
      <button v-else class="btn" :class="{ 'btn-primary': !popup.link }" @click="emit('close')">{{ popup.wish ? 'Danke, euch auch!' : 'Verstanden' }}</button>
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
