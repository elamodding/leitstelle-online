<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../../api'
import { formatStamp } from '../../../dates'
import { LINES } from '../../../discord'
import { useAdmin } from '../../../store'
import type { DiscordOptions, DiscordQuestion, QuestionTrial } from '../../../types'
import ConfirmButton from '../../../components/ConfirmButton.vue'

/** Der Kanal, in dem die KI Fragen beantwortet: Grenzen, eigene Hinweise, Probe und alles, was gefragt wurde. */
const form = defineModel<DiscordOptions>({ required: true })
const admin = useAdmin()
const FILTERS = [{ key: 'offen', label: 'Zu prüfen' }, { key: 'alle', label: 'Alle' }] as const
const rows = ref<DiscordQuestion[]>()
const filter = ref<(typeof FILTERS)[number]['key']>('offen')
const busy = ref(false)
const question = ref('')
const trial = ref<QuestionTrial>()
const channel = computed(() => form.value.life.questions)
const notes = computed({ get: () => LINES.text(channel.value.notes), set: (text) => { channel.value.notes = LINES.list(text) } })
const open = (q: DiscordQuestion) => !q.sure || q.helpful === false
const shown = computed(() => (filter.value === 'alle' ? rows.value : rows.value?.filter(open)) ?? [])
const verdict = (q: DiscordQuestion) => [
  q.answer === undefined ? 'Keine Antwort von der KI' : q.sure ? '' : 'Die KI war unsicher',
  q.helpful === undefined ? '' : q.helpful ? 'Hat geholfen' : 'Als falsch gemeldet',
].filter(Boolean).join(', ')

async function load(action: () => Promise<DiscordQuestion[]>) {
  busy.value = true
  rows.value = (await admin.attempt(action)) ?? rows.value
  busy.value = false
}
onMounted(() => load(adminApi.discordQuestions))
async function attempt() {
  if (!question.value.trim()) return
  busy.value = true
  trial.value = await admin.attempt(() => adminApi.tryDiscordQuestion(question.value))
  busy.value = false
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Fragen-Kanal</h2>
      <label class="check"><input v-model="channel.on" type="checkbox" /> Im Kanal „frag-die-ki“ und mit /frage beantwortet die KI Fragen zum Spiel</label>
      <p class="muted">Sie kennt das Handbuch, Fahrzeuge, Gebäude, Lehrgänge und Einsätze mit den geltenden Preisen, deine Einstellungen und die letzten Änderungen. Dafür braucht es einen Schlüssel unter „KI“. Mitglieder fragen über den Knopf, schreiben können sie im Kanal nicht.</p>
      <label class="field">Fragen je Mitglied und Stunde <input v-model.number="channel.perHour" class="input" type="number" min="1" max="100" required /></label>
      <label class="field">Fragen am Tag insgesamt <input v-model.number="channel.perDay" class="input" type="number" min="1" max="10000" required /></label>
      <label class="field">Fragen und Antworten im Kanal löschen nach … Stunden, 0 = nie <input v-model.number="channel.hours" class="input" type="number" min="0" max="720" required /></label>
      <p class="muted">Nur die Nachricht mit dem Knopf „Frage stellen“ bleibt stehen. Ins Protokoll unten kommt weiter alles, dort bleibt es 90 Tage.</p>
      <label class="field">Eigene Hinweise, einer je Zeile <textarea v-model.lazy="notes" class="input" rows="10" placeholder="Auf unserem Server dürfen nur Verbände ab 5 Mitgliedern werben." /></label>
      <p class="muted">Hinweise gehen vor allem anderen vor. So berichtigst du falsche Antworten und ergänzt, was die KI nicht wissen kann.</p>
    </section>

    <section class="box">
      <h2>Ausprobieren</h2>
      <label class="field">Frage <input v-model="question" class="input" maxlength="500" placeholder="Löschen sich Einsätze von allein?" @keydown.enter.prevent="attempt" /></label>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !question.trim()" @click="attempt">Fragen</button></div>
      <template v-if="trial">
        <p class="answer">{{ trial.answer }}</p>
        <p class="muted">{{ trial.sure ? 'Die KI ist sich sicher.' : 'Die KI ist unsicher, auf Discord steht dann ein Knopf für ein Ticket darunter.' }}</p>
        <details>
          <summary>Dieses Wissen hat sie bekommen</summary>
          <ul><li v-for="s in trial.sources" :key="s">{{ s }}</li></ul>
        </details>
      </template>
      <p class="muted">Erscheint nicht auf Discord. Neue Hinweise gelten erst nach dem Speichern.</p>
    </section>

    <section class="box wide">
      <h2>Gefragt wurde</h2>
      <div class="actions">
        <button v-for="f in FILTERS" :key="f.key" type="button" class="btn btn-small" :class="{ 'btn-primary': filter === f.key }" :aria-pressed="filter === f.key" @click="filter = f.key">{{ f.label }}</button>
        <button type="button" class="btn btn-small" :disabled="busy" @click="load(adminApi.discordQuestions)">Aktualisieren</button>
      </div>
      <p v-if="rows && !shown.length" class="muted">{{ rows.length ? 'Nichts zu prüfen.' : 'Noch keine Fragen.' }}</p>
      <ul class="rows">
        <li v-for="q in shown" :key="q.id">
          <strong>{{ q.question }}</strong>
          <span v-if="q.answer" class="answer">{{ q.answer }}</span>
          <span class="muted">{{ q.name }}, {{ formatStamp(q.createdAt) }}<template v-if="verdict(q)">. {{ verdict(q) }}</template></span>
          <ConfirmButton small title="Frage löschen" text="Frage und Antwort verschwinden aus dieser Liste, auf Discord bleiben sie stehen." :disabled="busy" @confirm="load(() => adminApi.deleteDiscordQuestion(q.id))">Löschen</ConfirmButton>
        </li>
      </ul>
      <p class="muted">Die letzten 200, gelöscht wird nach 90 Tagen.</p>
    </section>
  </div>
</template>

<style scoped>
.rows { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.9rem; }
.rows li { display: grid; gap: 0.15rem; justify-items: start; min-width: 0; overflow-wrap: anywhere; }
.answer { white-space: pre-line; overflow-wrap: anywhere; margin: 0; }
.wide { grid-column: 1 / -1; }
</style>
