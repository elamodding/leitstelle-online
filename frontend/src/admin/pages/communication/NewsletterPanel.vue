<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { NewsletterAdmin } from '../../types'
import { useUnsaved } from '../../unsaved'

const TOPICS = { UPDATES: 'Update', EVENTS: 'Event', NEWS: 'Neuigkeit' }
const admin = useAdmin()
const state = ref<NewsletterAdmin>()
const form = reactive({ subject: '', text: '' })
const imprint = ref('')
const busy = ref(false)
const asking = ref(false)
useUnsaved(() => !!(form.subject.trim() || form.text.trim()) || imprint.value !== (state.value?.overview.imprint ?? ''))

async function load() {
  const next = await admin.attempt(adminApi.newsletter)
  if (!next) return
  // Was gerade getippt wird, bleibt stehen.
  if (imprint.value === (state.value?.overview.imprint ?? '')) imprint.value = next.overview.imprint
  state.value = next
}
onMounted(load)
async function test() {
  busy.value = true
  await admin.run('Probe an deine eigene Adresse verschickt', () => adminApi.testNewsletter({ ...form }))
  busy.value = false
}
async function send() {
  asking.value = false
  busy.value = true
  const result = await admin.attempt(() => adminApi.sendNewsletter({ ...form }))
  busy.value = false
  if (!result) return
  admin.notify(`Newsletter geht an ${formatNumber(result.count)} Abonnenten`)
  form.subject = ''
  form.text = ''
  await load()
}
async function saveImprint() {
  if (await admin.run('Angaben gespeichert', () => adminApi.saveImprint(imprint.value))) {
    imprint.value = imprint.value.trim()
    state.value!.overview.imprint = imprint.value
  }
}
async function stop(id: number) {
  if (await admin.run('Newsletter angehalten', () => adminApi.stopNewsletter(id))) await load()
}
</script>

<template>
  <template v-if="state">
    <section class="box">
      <h2>Stand</h2>
      <p v-if="!state.overview.available" role="alert">Es geht nichts hinaus, solange der Mailversand unter „Server und KI“ → „E-Mail“ nicht eingerichtet ist.</p>
      <p v-if="state.problem" role="alert">Der Versand stockt und macht nach einer Pause weiter: {{ state.problem }}</p>
      <dl class="facts">
        <dt>Abonnenten</dt><dd>{{ formatNumber(state.overview.subscribers) }}</dd>
        <dt>Davon erreichbar</dt><dd>{{ formatNumber(state.overview.readers) }} <span class="muted">mit bestätigter Adresse und nicht gesperrt</span></dd>
        <dt>Updates verschickt bis</dt><dd>{{ state.overview.version ? `Version ${state.overview.version}` : 'noch keine' }}</dd>
        <dt>Link zum Abbestellen</dt><dd>{{ state.overview.address ?? 'fehlt, solange der Server seine Adresse nicht kennt. In der E-Mail steht dann der Weg über die Einstellungen.' }}</dd>
      </dl>
      <p class="muted">Neue Versionen, der Beginn von Events und besonderen Belohnungen sowie Neuigkeiten gehen von selbst hinaus, Neuigkeiten fünf Minuten nach dem Veröffentlichen. Was davon verschickt wird, wie schnell und wie viele Credits es für das Abonnieren gibt, stellst du unter „System“ in den Einstellungen bei „Newsletter“ und „Start“ ein.</p>
    </section>
    <form v-if="admin.can('COMMUNICATION_NEWSLETTER')" class="box" @submit.prevent="asking = true">
      <h2>Eigener Newsletter</h2>
      <div class="fields">
        <label class="field full">Betreff <input v-model="form.subject" class="input" maxlength="120" required /></label>
        <label class="field full">Text <textarea v-model="form.text" class="input" rows="8" maxlength="20000" required /></label>
      </div>
      <p class="muted">Eine Zeile mit „## “ davor wird zur Überschrift, mit „- “ davor zum Aufzählungspunkt, **so** wird Text fett. Anrede, Knopf zum Spiel und Abmeldelink kommen dazu.</p>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy">Senden …</button>
        <button type="button" class="btn" :disabled="busy || !form.subject.trim() || !form.text.trim()" @click="test">Probe an mich</button>
      </div>
    </form>
    <form class="box" @submit.prevent="saveImprint">
      <RightBox right="COMMUNICATION_NEWSLETTER">
      <h2>Angaben zum Betreiber</h2>
      <p class="muted">Stehen unter jedem Newsletter, zum Beispiel Name, Anschrift und eine Adresse für Rückfragen. Lässt du das Feld leer und hast das Impressum veröffentlicht, steht dort der Link dazu.</p>
      <textarea v-model="imprint" class="input" rows="4" maxlength="1000" aria-label="Angaben zum Betreiber" />
      <div class="actions"><button class="btn">Speichern</button></div>
      </RightBox>
    </form>
    <h2>Verlauf</h2>
    <div v-if="state.overview.issues.length" class="scroll">
      <table class="table">
        <thead><tr><th>Zeit</th><th>Anlass</th><th>Betreff</th><th>Von</th><th class="num">Verschickt</th><th class="num">Offen</th><th class="num">Gescheitert</th><th /></tr></thead>
        <tbody>
          <tr v-for="issue in state.overview.issues" :key="issue.id">
            <td>{{ formatStamp(issue.createdAt) }}</td><td>{{ TOPICS[issue.topic] }}</td>
            <td><details><summary>{{ issue.subject }}</summary><p class="text">{{ issue.text }}</p></details></td>
            <td>{{ issue.author ?? 'automatisch' }}</td>
            <td class="num">{{ formatNumber(issue.sent) }} / {{ formatNumber(issue.total) }}</td>
            <td class="num">{{ formatNumber(issue.open) }}</td><td class="num">{{ formatNumber(issue.failed) }}</td>
            <td><ConfirmButton v-if="issue.open && admin.can('COMMUNICATION_NEWSLETTER')" small title="Anhalten" text="Wer diesen Newsletter noch nicht hat, bekommt ihn dann nicht mehr." @confirm="stop(issue.id)">Anhalten</ConfirmButton></td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else icon="mail" title="Noch keine Newsletter" />
  </template>
  <BaseDialog v-if="asking" title="Newsletter senden" @close="asking = false">
    <div class="form">
      <p>„{{ form.subject }}“ an {{ formatNumber(state?.overview.readers ?? 0) }} Abonnenten senden? Verschickte E-Mails lassen sich nicht zurückholen.</p>
      <div class="actions">
        <button type="button" class="btn btn-primary" @click="send">Senden</button>
        <button type="button" class="btn" @click="asking = false">Abbrechen</button>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.text { white-space: pre-wrap; max-width: 640px; }
</style>
