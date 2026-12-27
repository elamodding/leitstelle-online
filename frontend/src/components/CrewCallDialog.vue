<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { CrewCall } from '@/lib/types'
import { silenceCall } from '@/speech'
import { leaveCall } from '@/telephone'
import BaseDialog from './BaseDialog.vue'
import ListenButton from './ListenButton.vue'
import PhoneVoice from './PhoneVoice.vue'

/** Einzelruf: Eine Besatzung fragt nach ihrer Verstärkung, der Spieler gibt Auskunft. Der Einsatz lässt sich nebenher nachsehen. */
const props = defineProps<{ call: CrewCall }>()
const emit = defineEmits<{ close: [] }>()
const LENGTH = 300

const game = useGame()
const busy = ref(false)
const words = ref('')
/** Gerade Gesagtes steht schon im Gespräch, während die Besatzung noch überlegt. */
const pending = ref('')
const field = useTemplateRef<HTMLInputElement>('field')
const ended = computed(() => props.call.state === 'DONE' || props.call.state === 'MISSED')
const result = computed(() => {
  if (props.call.state === 'MISSED') return 'Das Gespräch endete ohne Auskunft.'
  if (props.call.rating === 'RIGHT') return `Richtige Auskunft${props.call.bonus ? `, ${formatNumber(props.call.bonus)} Credits` : ''}.`
  return props.call.rating === 'WRONG' ? 'Deine Auskunft passte nicht zur Lage.' : 'Die Besatzung bekam keine klare Auskunft.'
})
const mission = computed(() => game.missions.get(props.call.missionId))
/** Wer noch fährt, mit Restzeit. Das ist die Grundlage für die Auskunft. */
const coming = computed(() => [...game.vehicles.values()]
  .filter((v) => v.missionId === props.call.missionId && v.status === 3 && v.arriveAt)
  .map((v) => ({ id: v.id, callsign: v.callsign, type: game.typeOf(v)?.shortName, minutes: Math.max(1, Math.round((new Date(v.arriveAt!).getTime() - game.now) / 60_000)) }))
  .sort((a, b) => a.minutes - b.minutes))
const missing = computed(() => (mission.value?.requirements ?? []).filter((r) => r.present < r.required))

async function say(text: string) {
  const said = text.trim()
  if (!said || busy.value) return
  game.readyToTalk()
  busy.value = true
  pending.value = said
  words.value = ''
  const next = await game.attempt(() => api.tellCrew(props.call.id, said))
  if (next) game.adoptCrewCall(next)
  else words.value = said
  pending.value = ''
  busy.value = false
  await nextTick()
  field.value?.focus()
}
const callId = props.call.id
function quiet() {
  leaveCall('crew', callId)
  silenceCall(`crew:${callId}`)
}
onUnmounted(quiet)
async function hangUp() {
  quiet()
  busy.value = true
  await game.attempt(() => api.hangUpCrew(props.call.id))
  busy.value = false
}
function toMission() {
  const id = props.call.missionId
  emit('close')
  if (game.missions.has(id)) game.dialog = { kind: 'mission', id }
}
</script>

<template>
  <BaseDialog wide :title="`Einzelruf: ${call.callsign}`" @close="emit('close')">
    <div class="call">
      <section>
        <h3>Gespräch</h3>
        <dl class="transcript" aria-live="polite">
          <dt class="crew">Besatzung</dt><dd class="crew">{{ call.opening }} <ListenButton :crew="call" :at="0" :text="call.opening" /></dd>
          <template v-for="(turn, i) in call.talk" :key="i">
            <dt>Leitstelle</dt><dd>{{ turn.said }}</dd>
            <dt class="crew">Besatzung</dt><dd class="crew">{{ turn.reply }} <ListenButton :crew="call" :at="i + 1" :text="turn.reply" /></dd>
          </template>
          <template v-if="pending"><dt>Leitstelle</dt><dd>{{ pending }}</dd><dt class="crew">Besatzung</dt><dd class="muted">überlegt …</dd></template>
        </dl>
        <PhoneVoice />
        <template v-if="!ended">
          <form class="talk" @submit.prevent="say(words)">
            <input ref="field" v-model="words" class="input" :maxlength="LENGTH" :readonly="busy" autocomplete="off" autofocus aria-label="Deine Auskunft" placeholder="Antworte frei, z. B. „Der ist in vier Minuten bei Ihnen.“" />
            <button class="btn btn-primary" :disabled="busy || !words.trim()">Sagen</button>
          </form>
          <p class="muted">Oder wähle eine Auskunft. Nicht jede stimmt, sieh vorher rechts nach.</p>
          <div class="options">
            <button v-for="option in call.options" :key="option" class="btn" :disabled="busy" @click="say(option)">{{ option }}</button>
          </div>
        </template>
        <p v-else class="result" :class="call.rating" role="status">{{ result }}</p>
      </section>
      <section>
        <h3>{{ call.keyword }}</h3>
        <p v-if="mission" class="muted">{{ mission.address }}</p>
        <h4>Auf Anfahrt</h4>
        <ul v-if="coming.length">
          <li v-for="v in coming" :key="v.id"><span>{{ v.callsign }} <small class="muted">{{ v.type }}</small></span><strong>{{ v.minutes }} min</strong></li>
        </ul>
        <p v-else class="muted">Gerade ist niemand unterwegs.</p>
        <h4>Fehlt vor Ort</h4>
        <ul v-if="missing.length">
          <li v-for="r in missing" :key="r.label"><span>{{ r.label }}</span><strong>{{ r.required - r.present }}</strong></li>
        </ul>
        <p v-else class="muted">Inzwischen sind genug Kräfte da.</p>
        <div class="buttons">
          <button v-if="mission" class="btn" @click="toMission">Zum Einsatz</button>
          <button v-if="!ended" class="btn" :disabled="busy" @click="hangUp">Auflegen</button>
          <button v-else class="btn btn-primary" @click="emit('close')">Schließen</button>
        </div>
      </section>
    </div>
  </BaseDialog>
</template>

<style scoped>
.call { display: grid; grid-template-columns: 1.6fr 1fr; gap: 24px; padding: 12px; }
section { min-width: 0; }
h3 { margin: 0 0 8px; font-size: 16px; }
h4 { margin: 14px 0 4px; font-size: 13px; }
.transcript { display: grid; grid-template-columns: max-content 1fr; gap: 6px 12px; margin: 0 0 14px; }
dt { color: var(--text-muted); font-size: 11px; line-height: 19px; }
dd { margin: 0; overflow-wrap: anywhere; color: var(--text-muted); }
dd.crew { color: #fff; }
.talk { display: flex; gap: 6px; margin-bottom: 12px; }
.options { display: grid; gap: 6px; margin-top: 6px; }
.options .btn { text-align: left; white-space: normal; }
ul { margin: 0; padding: 0; list-style: none; }
li { display: flex; justify-content: space-between; gap: 10px; padding: 4px 0; border-bottom: 1px solid var(--line); }
.result { padding: 10px 12px; border-left: 3px solid var(--border); background: var(--surface-2); color: #fff; }
.result.WRONG { border-color: var(--brand-red); }
.result.RIGHT { border-color: var(--success, #3d9b5c); }
.buttons { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 16px; }
@media (max-width: 760px) { .call { grid-template-columns: minmax(0, 1fr); } }
</style>
