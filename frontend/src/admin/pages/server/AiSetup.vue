<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import { AI_PROVIDERS, OTHER, preferredModel, providerOf } from '../../ai'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { AiAttempt, AiState } from '../../types'
import AiRadio from './AiRadio.vue'
import SpeechSetup from './SpeechSetup.vue'

const admin = useAdmin()
const state = ref<AiState>()
const key = ref('')
const url = ref(AI_PROVIDERS[0]!.url)
const provider = computed(() => providerOf(url.value))
const models = ref<string[]>([])
const model = ref('')
const sample = ref('Am Samstag zeigen wir von 10 bis 14 Uhr am Marktplatz unser Löschfahrzeug, Kinder dürfen spritzen und unser Wehrführer berät Interessierte.')
const result = ref<AiAttempt>()
const busy = ref(false)
/** Der gespeicherte Schlüssel geht nur an die Adresse, für die er eingegeben wurde. */
const needsKey = computed(() => !state.value?.hasKey || url.value.trim() !== state.value.url)

function show(next: AiState) {
  state.value = next
  // Ohne Schlüssel steht hier nur eine Vorgabe des Servers, dann gilt der Vorschlag.
  url.value = next.hasKey ? next.url : AI_PROVIDERS[0]!.url
  model.value = next.model
  models.value = []
  key.value = ''
}
async function act<T>(action: () => Promise<T>): Promise<T | undefined> {
  busy.value = true
  const answer = await admin.attempt(action)
  busy.value = false
  return answer
}
onMounted(async () => {
  const now = await act(adminApi.ai)
  if (now) show(now)
})

function choose(event: Event) {
  const key = (event.target as HTMLSelectElement).value
  url.value = AI_PROVIDERS.find((p) => p.key === key)?.url ?? ''
  models.value = []
}

async function check() {
  const found = await act(() => adminApi.aiModels(key.value.trim(), url.value.trim()))
  if (!found) return
  models.value = found
  if (!found.includes(model.value)) model.value = preferredModel(url.value, found)
  admin.notify('Der Schlüssel funktioniert')
}
async function save() {
  const next = await act(() => adminApi.saveAi({ key: key.value.trim(), url: url.value.trim(), model: model.value }))
  if (!next) return
  show(next)
  admin.notify('KI eingerichtet')
}
async function off() {
  const next = await act(adminApi.aiOff)
  if (!next) return
  show(next)
  result.value = undefined
  admin.notify('KI abgeschaltet')
}
async function test() {
  result.value = await act(() => adminApi.testAi(sample.value))
  const now = await admin.attempt(adminApi.ai)
  if (now && state.value) state.value = now
}
</script>

<template>
  <div v-if="state" class="boxes">
    <section class="box">
      <h2>KI für Öffentlichkeitsarbeit und Funk</h2>
      <p>
        <span class="tag" :class="{ 'tag-good': state.active }">{{ state.active ? 'eingeschaltet' : 'aus' }}</span>
        {{ state.active ? 'Eine KI beurteilt, wie sinnvoll eine Aktion ist. Fällt sie aus, bewerten feste Regeln. Dazu schreibt sie neue Funksprüche.' : 'Zurzeit bewerten feste Regeln, und der Funk nutzt deine festen Texte.' }}
      </p>
      <dl v-if="state.active" class="facts">
        <dt>Modell</dt><dd>{{ state.model }}</dd>
        <dt>Anbieter</dt><dd>{{ state.url }}</dd>
        <dt>Bewertungen in 24 Stunden</dt><dd>{{ formatNumber(state.today) }} von höchstens {{ formatNumber(state.perDay) }} <button type="button" class="link" @click="admin.go('wirtschaft')">Grenze ändern</button></dd>
        <dt>Letzter Versuch</dt><dd>{{ state.last ? `${formatStamp(state.last.at)}: ${state.last.error ?? 'erfolgreich'}` : 'keiner seit dem Start' }}</dd>
      </dl>
      <div v-if="state.active" class="actions">
        <ConfirmButton title="KI abschalten" text="Der gespeicherte Schlüssel wird gelöscht, danach bewerten feste Regeln." :disabled="busy" @confirm="off">KI abschalten</ConfirmButton>
      </div>
      <p class="muted">Von Spielern wird nur der Text übertragen, den sie zu einer Aktion schreiben. Nenne das in deiner Datenschutzerklärung.</p>
    </section>

    <form class="box" @submit.prevent="models.length ? save() : check()">
      <h2>{{ state.active ? 'Schlüssel oder Modell ändern' : 'Einrichten' }}</h2>
      <label class="field">Anbieter
        <select :value="provider?.key ?? OTHER" class="input" @change="choose">
          <option v-for="p in AI_PROVIDERS" :key="p.key" :value="p.key">{{ p.name }}</option>
          <option :value="OTHER">Anderer Anbieter …</option>
        </select>
      </label>
      <label v-if="!provider" class="field">Adresse der OpenAI-kompatiblen Schnittstelle <input v-model="url" class="input" type="url" maxlength="200" required placeholder="https://" @input="models = []" /></label>
      <p v-if="provider" class="muted">{{ provider.cost }}</p>
      <p v-if="provider?.keys"><a :href="provider.keys" target="_blank" rel="noopener noreferrer">Schlüssel bei {{ provider.name }} anlegen</a></p>
      <p class="muted">Ganz ohne KI bewerten feste Regeln, das kostet nichts.</p>
      <label class="field">API-Schlüssel
        <input v-model="key" class="input" type="password" autocomplete="off" maxlength="300" :required="needsKey" :placeholder="needsKey ? '' : 'gespeichert, nur zum Ändern ausfüllen'" @input="models = []" />
      </label>
      <label v-if="models.length" class="field">Modell (ein Sprachmodell, keines für Audio)
        <select v-model="model" class="input" required><option value="" disabled>Bitte wählen</option><option v-for="m in models" :key="m" :value="m">{{ m }}</option></select>
      </label>
      <div class="actions">
        <button v-if="models.length" class="btn btn-primary" :disabled="busy || !model">Speichern und einschalten</button>
        <button v-else class="btn btn-primary" :disabled="busy">Schlüssel prüfen und Modelle laden</button>
      </div>
      <p class="muted">Der Schlüssel wird auf dem Server gespeichert und nie wieder angezeigt.</p>
    </form>

    <form v-if="state.active" class="box" @submit.prevent="test">
      <h2>Ausprobieren</h2>
      <label class="field">Beschreibung einer Aktion <textarea v-model="sample" class="input" rows="3" maxlength="1000" required /></label>
      <div class="actions"><button class="btn" :disabled="busy">Bewerten lassen</button></div>
      <p v-if="result" role="status">
        <template v-if="result.rating"><strong>{{ result.rating.strength }} von 5</strong>: {{ result.rating.reason }}</template>
        <template v-else>{{ result.error }}</template>
      </p>
    </form>

    <AiRadio :active="state.active" />
    <SpeechSetup />
  </div>
</template>
