<script lang="ts">
import type { Protocol } from '@/lib/types'

/** Mitschriften dieser Sitzung je Einsatz. Sie überstehen Schließen, Wiederöffnen und Verbindungsfehler. */
const drafts = new Map<number, Protocol>()
</script>

<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { FIELD_LENGTH, fieldsOf, noteDown, PATIENT_QUESTIONS, PROTOCOL_FIELDS, QUESTIONS } from '@/lib/call'
import { formatDuration } from '@/lib/format'
import type { CallQuestion, Mission } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import CallTranscript from './CallTranscript.vue'
import OrgIcon from './OrgIcon.vue'
import PhoneVoice from './PhoneVoice.vue'

/** Notrufabfrage: abheben, fragen, mitschreiben und ein Stichwort vergeben. Danach folgt das Einsatzfenster. */
const props = defineProps<{ mission: Mission }>()
const emit = defineEmits<{ close: [] }>()
const SAVE_MS = 800
const RETRY_MS = 5000

const game = useGame()
const busy = ref(false)
const questions = useTemplateRef<HTMLElement>('questions')
const choices = useTemplateRef<HTMLElement>('choices')
const call = computed(() => props.mission.call!)
const asked = computed(() => new Set(call.value.answers.flatMap((a) => (a.said ? [] : a.topics))))
const located = computed(() => asked.value.has('LOCATION'))
const ringingFor = computed(() => Math.max(0, (game.now - new Date(props.mission.createdAt).getTime()) / 1000))

const hint = computed(() => {
  const bonus = Math.round(game.limits.callBonus * 100)
  return `${bonus ? `Das richtige Stichwort bringt ${bonus} % mehr Credits. ` : ''}Was wirklich los ist, zeigt sich erst vor Ort.`
})

/** Eigene Mitschrift. Sie geht kurz nach dem Tippen an den Server. */
const protocol = ref<Protocol>({ ...props.mission.protocol, ...drafts.get(props.mission.id) })
let timer: ReturnType<typeof setTimeout> | undefined
let unsaved = false
let open = true
async function save() {
  clearTimeout(timer)
  if (!unsaved) return
  unsaved = false
  const id = props.mission.id
  const fields = { ...protocol.value }
  const saved = await game.attempt(() => api.saveProtocol(id, fields).then(() => true))
  // Fehlgeschlagen und nichts Neues getippt: Später noch einmal, solange der Notruf offen ist.
  if (!saved && !unsaved && open && game.missions.has(id)) {
    unsaved = true
    timer = setTimeout(save, RETRY_MS)
  }
}
watch(protocol, () => {
  unsaved = true
  // Gleich im Spiel merken, damit beim schnellen Wiederöffnen nichts fehlt.
  drafts.set(props.mission.id, protocol.value)
  clearTimeout(timer)
  timer = setTimeout(save, SAVE_MS)
}, { deep: true })
onUnmounted(() => {
  open = false
  void save()
})

const adopt = (topics: CallQuestion[], text: string) =>
  (protocol.value = fieldsOf(topics).reduce((notes, field) => noteDown(notes, field, text), protocol.value))

async function run(action: () => Promise<unknown>) {
  if (busy.value) return
  busy.value = true
  await game.attempt(action)
  busy.value = false
  // Der gedrückte Knopf ist jetzt gesperrt und hat den Fokus verloren. Weiter geht es bei der nächsten Frage, aber
  // nie bei einem Stichwort: Gehaltenes Enter würde sonst den Notruf einstufen.
  await nextTick()
  if (document.activeElement !== document.body) return
  const next = questions.value?.querySelector<HTMLElement>('button:enabled') ?? choices.value
  next?.focus()
}
const answer = () => {
  game.pickUp(props.mission.id)
  return run(() => api.answerCall(props.mission.id))
}
watch(() => [props.mission.id, call.value.answered, call.value.answers.length], () => game.followCall(props.mission), { immediate: true })
const ask = (question: CallQuestion) => {
  game.readyToTalk()
  return run(() => api.askCaller(props.mission.id, question))
}
const TALK_LENGTH = 200
const words = ref('')
/** Gerade Gesagtes steht schon im Gespräch, während der Anrufer noch überlegt. */
const pending = ref('')
const talk = useTemplateRef<HTMLInputElement>('talk')
async function say() {
  const text = words.value.trim()
  if (!text || busy.value) return
  game.readyToTalk()
  busy.value = true
  pending.value = text
  words.value = ''
  if (!await game.attempt(() => api.tellCaller(props.mission.id, text).then(() => true))) words.value = text
  pending.value = ''
  busy.value = false
  await nextTick()
  talk.value?.focus()
}
const classify = (key: string) => run(async () => {
  await save()
  await api.classifyCall(props.mission.id, key)
})
</script>

<template>
  <BaseDialog wide title="Notrufabfrage" @close="emit('close')">
    <div v-if="!call.answered" class="ringing">
      <OrgIcon class="phone" org="call" :size="84" />
      <h3>Notruf 112</h3>
      <p class="muted" role="status">Es klingelt seit {{ formatDuration(ringingFor) }}</p>
      <button class="btn btn-primary accept" :disabled="busy" autofocus @click="answer">Gespräch annehmen</button>
    </div>
    <div v-else class="call">
      <section>
        <h3>Gespräch</h3>
        <CallTranscript :call="call" :mission="mission" @adopt="adopt" />
        <PhoneVoice />
        <p v-if="pending" class="pending" role="status"><span class="muted">Leitstelle</span> {{ pending }} <span class="muted">Der Anrufer antwortet …</span></p>
        <form v-if="game.has('callTalk')" class="talk" @submit.prevent="say">
          <input ref="talk" v-model="words" class="input" :maxlength="TALK_LENGTH" :readonly="busy" autocomplete="off" aria-label="Eigene Worte an den Anrufer" placeholder="Sprich mit dem Anrufer, z. B. „Können Sie die Person ansprechen?“" />
          <button class="btn" :disabled="busy || !words.trim()">Sagen</button>
        </form>
        <div ref="questions">
          <h3>Fragen</h3>
          <div class="buttons">
            <button v-for="q in QUESTIONS" :key="q.key" class="btn" :class="{ 'btn-primary': q.key === 'LOCATION' && !located }" :disabled="busy || asked.has(q.key)" @click="ask(q.key)">{{ q.label }}</button>
          </div>
          <h3>Zum Patienten</h3>
          <div class="buttons">
            <button v-for="q in PATIENT_QUESTIONS" :key="q.key" class="btn" :disabled="busy || asked.has(q.key)" @click="ask(q.key)">{{ q.label }}</button>
          </div>
        </div>
      </section>
      <section>
        <h3>Einsatzprotokoll</h3>
        <p class="muted">Schreib mit oder übernimm Antworten mit „+“. Das Protokoll begleitet den Einsatz.</p>
        <div class="protocol">
          <label v-for="field in PROTOCOL_FIELDS" :key="field.key">{{ field.label }}
            <textarea v-model="protocol[field.key]" class="input" rows="1" :maxlength="FIELD_LENGTH" />
          </label>
        </div>
      </section>
      <section>
        <h3>Einsatzstichwort vergeben</h3>
        <p class="muted">{{ located ? hint : 'Frage zuerst nach dem Notfallort, ohne ihn kann niemand ausrücken.' }}</p>
        <div ref="choices" class="choices" tabindex="-1" role="group" aria-label="Einsatzstichwort">
          <button v-for="option in call.options" :key="option.key" class="btn choice" :disabled="busy || !located" @click="classify(option.key)">
            <OrgIcon :org="option.org" /> {{ option.keyword }}
          </button>
        </div>
      </section>
    </div>
  </BaseDialog>
</template>

<style scoped>
.ringing { display: grid; justify-items: center; align-content: center; gap: 14px; min-height: 60vh; padding: 20px; text-align: center; }
.ringing h3 { font-size: 26px; }
.phone { animation: shake 1s infinite; }
@keyframes shake { 0%, 50%, 100% { transform: none; } 10%, 30% { transform: rotate(-14deg); } 20%, 40% { transform: rotate(14deg); } }
@media (prefers-reduced-motion: reduce) { .phone { animation: none; } }
.accept { padding: 12px 28px; font-size: 17px; }
.call { display: grid; grid-template-columns: 1.3fr 1fr 0.8fr; gap: 20px; padding: 12px; }
section { min-width: 0; }
section h3 { margin: 16px 0 8px; font-size: 15px; }
section > h3:first-child { margin-top: 0; }
.talk { display: flex; gap: 6px; margin-top: 12px; }
.pending { display: flex; flex-wrap: wrap; gap: 4px 12px; margin-top: 6px; }
.buttons { display: flex; flex-wrap: wrap; gap: 6px; }
.protocol { display: grid; gap: 8px; margin-top: 10px; }
label { display: grid; gap: 3px; font-size: 12px; }
textarea { font: inherit; font-size: 13px; field-sizing: content; min-height: 32px; max-height: 120px; resize: vertical; }
.choices { outline: none; display: grid; gap: 6px; margin-top: 10px; }
.choice { display: flex; align-items: center; gap: 8px; padding: 8px 10px; text-align: left; white-space: normal; }
@media (max-width: 1100px) { .call { grid-template-columns: 1fr 1fr; } .call > section:first-child { grid-column: 1 / -1; } }
@media (max-width: 700px) { .call { grid-template-columns: minmax(0, 1fr); } }
</style>
