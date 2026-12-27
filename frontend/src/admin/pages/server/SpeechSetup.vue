<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { audio, bus } from '@/lib/sound'
import type { Speaker } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { SpeechChoices, SpeechState } from '../../types'

/** Echte Stimmen für Notrufe und Einzelrufe. Ohne sie spricht der Browser der Spieler. */
const admin = useAdmin()
const SPEAKERS: { key: Speaker; label: string; hint: string }[] = [
  { key: 'FEMALE', label: 'Anruferinnen', hint: 'Frauen, die den Notruf wählen' },
  { key: 'MALE', label: 'Anrufer', hint: 'Männer, die den Notruf wählen' },
  { key: 'CHILD', label: 'Kinder', hint: 'Ohne Auswahl spricht eine Anruferin' },
  { key: 'CREW', label: 'Besatzungen', hint: 'Einzelrufe, ohne Auswahl spricht ein Anrufer' },
]
const state = ref<SpeechState>()
const key = ref('')
const choices = ref<SpeechChoices>()
const model = ref('')
const chosen = ref<Partial<Record<Speaker, string[]>>>({})
const sample = ref('Kommen Sie schnell, hier brennt es im Treppenhaus!')
const busy = ref(false)
const picked = computed(() => !!chosen.value.FEMALE?.length || !!chosen.value.MALE?.length)

function show(next: SpeechState) {
  state.value = next
  model.value = next.model
  chosen.value = { ...next.voices }
  choices.value = undefined
  key.value = ''
}
async function act<T>(action: () => Promise<T>): Promise<T | undefined> {
  busy.value = true
  const answer = await admin.attempt(action)
  busy.value = false
  return answer
}
onMounted(async () => {
  const now = await act(adminApi.speech)
  if (now) show(now)
})
async function check() {
  const found = await act(() => adminApi.speechChoices(key.value.trim()))
  if (!found) return
  choices.value = found
  if (!found.models.some((m) => m.id === model.value)) model.value = (found.models.find((m) => m.id.includes('flash')) ?? found.models[0]!).id
  const known = new Set(found.voices.map((v) => v.id))
  chosen.value = Object.fromEntries(SPEAKERS.map((s) => [s.key, (chosen.value[s.key] ?? []).filter((id) => known.has(id))]))
  admin.notify('Der Schlüssel funktioniert')
}
function toggle(speaker: Speaker, id: string) {
  const now = chosen.value[speaker] ?? []
  chosen.value = { ...chosen.value, [speaker]: now.includes(id) ? now.filter((v) => v !== id) : [...now, id] }
}
async function save() {
  const next = await act(() => adminApi.saveSpeech({ key: key.value.trim(), model: model.value, voices: chosen.value }))
  if (!next) return
  show(next)
  admin.notify('Echte Stimmen eingeschaltet')
}
async function off() {
  const next = await act(adminApi.speechOff)
  if (!next) return
  show(next)
  admin.notify('Echte Stimmen abgeschaltet')
}
async function clear() {
  const next = await act(adminApi.clearSpeech)
  if (next && state.value) state.value = { ...state.value, usage: next.usage }
}
async function listen(voice: string) {
  const context = audio()
  const file = await act(() => adminApi.speechSample({ key: key.value.trim(), model: model.value, voice, text: sample.value }))
  if (!file) return
  const clip = await context.decodeAudioData(file).catch(() => undefined)
  if (!clip) return admin.notify('Diese Aufnahme kann der Browser nicht abspielen')
  const source = context.createBufferSource()
  source.buffer = clip
  source.connect(bus('phone'))
  source.start()
}
const about = (v: SpeechChoices['voices'][number]) =>
  [{ female: 'weiblich', male: 'männlich' }[v.gender], { young: 'jung', middle_aged: 'mittleres Alter', 'middle-aged': 'mittleres Alter', old: 'älter' }[v.age], v.language].filter(Boolean).join(', ')
</script>

<template>
  <template v-if="state">
    <section class="box">
      <h2>Echte Stimmen am Telefon</h2>
      <p>
        <span class="tag" :class="{ 'tag-good': state.active }">{{ state.active ? 'eingeschaltet' : 'aus' }}</span>
        {{ state.active ? 'Anrufer und Besatzungen sprechen mit Stimmen von ElevenLabs. Ist die Grenze erreicht oder der Dienst gestört, spricht der Browser der Spieler.' : 'Zurzeit spricht der Browser der Spieler mit den Stimmen ihres Geräts. Das kostet nichts, klingt aber je nach Gerät blechern.' }}
      </p>
      <dl class="facts">
        <dt>Zeichen in diesem Monat</dt><dd>{{ formatNumber(state.usage.month) }} von höchstens {{ formatNumber(state.perMonth) }} <button type="button" class="link" @click="admin.go('system')">Grenzen ändern</button></dd>
        <dt>Gespeicherte Aufnahmen</dt><dd>{{ formatNumber(state.usage.clips) }} ({{ formatNumber(Math.ceil(state.usage.bytes / 1_000_000)) }} MB)</dd>
        <dt>Letzter Versuch</dt><dd>{{ state.last ? `${formatStamp(state.last.at)}: ${state.last.error ?? 'erfolgreich'}` : 'keiner seit dem Start' }}</dd>
      </dl>
      <div class="actions">
        <ConfirmButton v-if="state.active" title="Echte Stimmen abschalten" text="Der gespeicherte Schlüssel wird gelöscht, danach spricht der Browser der Spieler." :disabled="busy" @confirm="off">Abschalten</ConfirmButton>
        <ConfirmButton v-if="state.usage.clips" title="Aufnahmen löschen" text="Die gespeicherten Sätze werden gelöscht. Beim nächsten Mal nimmt ElevenLabs sie neu auf, das kostet wieder Zeichen." :disabled="busy" @confirm="clear">Aufnahmen löschen</ConfirmButton>
      </div>
      <p class="muted">Der gleiche Satz in der gleichen Stimme kostet nur einmal. An ElevenLabs geht, was der Anrufer oder die Besatzung sagt, auch Einsatzadresse, Funkrufname und Antworten der KI. Name und E-Mail der Spieler sind nicht dabei. Nenne den Dienst in deiner Datenschutzerklärung und prüfe, ob dein Tarif die Nutzung im Spiel erlaubt.</p>
    </section>

    <form class="box" :class="{ wide: choices }" @submit.prevent="choices ? save() : check()">
      <h2>{{ state.active ? 'Schlüssel oder Stimmen ändern' : 'Echte Stimmen einrichten' }}</h2>
      <p><a href="https://elevenlabs.io/app/settings/api-keys" target="_blank" rel="noopener noreferrer">Schlüssel bei ElevenLabs anlegen</a></p>
      <p class="muted">Er braucht Zugriff auf Sprachausgabe, Stimmen und Modelle. Zur Auswahl stehen die Stimmen, die in deinem Konto unter „My Voices“ liegen.</p>
      <label class="field">API-Schlüssel
        <input v-model="key" class="input" type="password" autocomplete="off" maxlength="300" :required="!state.active" :placeholder="state.active ? 'gespeichert, nur zum Ändern ausfüllen' : ''" @input="choices = undefined" />
      </label>
      <template v-if="choices">
        <label class="field">Modell
          <select v-model="model" class="input" required><option v-for="m in choices.models" :key="m.id" :value="m.id">{{ m.name }}</option></select>
        </label>
        <p class="muted">„Flash“ antwortet am schnellsten und verbraucht am wenigsten.</p>
        <label class="field">Satz zum Probehören <input v-model="sample" class="input" maxlength="200" /></label>
        <div class="voices">
          <table class="table">
            <thead><tr><th>Stimme</th><th v-for="s in SPEAKERS" :key="s.key" :title="s.hint">{{ s.label }}</th><th></th></tr></thead>
            <tbody>
              <tr v-for="v in choices.voices" :key="v.id">
                <td>{{ v.name }} <small class="muted">{{ about(v) }}</small></td>
                <td v-for="s in SPEAKERS" :key="s.key"><input type="checkbox" :checked="chosen[s.key]?.includes(v.id)" :aria-label="`${v.name} für ${s.label}`" @change="toggle(s.key, v.id)" /></td>
                <td><button type="button" class="btn btn-small" :disabled="busy || !sample.trim()" :aria-label="`${v.name} anhören`" @click="listen(v.id)">Anhören</button></td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="muted">Mindestens eine Anruferin oder ein Anrufer muss dabei sein, sie springen für leere Spalten ein. Mehrere Stimmen je Spalte sorgen für Abwechslung. Ein Anrufer behält seine Stimme das ganze Gespräch. Probehören verbraucht ebenfalls Zeichen.</p>
      </template>
      <div class="actions">
        <button v-if="choices" class="btn btn-primary" :disabled="busy || !model || !picked">Speichern und einschalten</button>
        <button v-else class="btn btn-primary" :disabled="busy">Schlüssel prüfen und Stimmen laden</button>
      </div>
      <p class="muted">Der Schlüssel wird auf dem Server gespeichert und nie wieder angezeigt.</p>
    </form>
  </template>
</template>

<style scoped>
.wide { grid-column: 1 / -1; }
.voices { max-height: 420px; overflow: auto; border: 1px solid var(--line); border-radius: var(--radius); }
</style>
