<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { MailState } from '../../types'

const admin = useAdmin()
const state = ref<MailState>()
const form = reactive({ host: '', port: 587, security: 'STARTTLS' as MailState['security'], username: '', password: '', sender: '' })
const to = ref('')
const busy = ref(false)
const design = ref<'TODAY' | 'NORMAL' | 'CHRISTMAS'>('TODAY')
/** Das gespeicherte Passwort geht nur an den Server, für den es eingegeben wurde. */
const kept = computed(() => !!state.value?.hasPassword && form.host.trim() === state.value.host && form.username.trim() === state.value.username)

function show(next: MailState) {
  state.value = next
  const { host, port, security, username, sender } = next
  Object.assign(form, { host, port, security, username, sender, password: '' })
}
async function act<T>(action: () => Promise<T>): Promise<T | undefined> {
  busy.value = true
  const answer = await admin.attempt(action)
  busy.value = false
  return answer
}
onMounted(async () => {
  const now = await act(adminApi.mail)
  if (now) show(now)
})
/** Der übliche Port zur gewählten Verschlüsselung. */
function suggestPort() {
  if ([25, 465, 587].includes(form.port)) form.port = { TLS: 465, STARTTLS: 587, NONE: 25 }[form.security]
}
async function save() {
  const next = await act(() => adminApi.saveMail(form.security === 'NONE' ? { ...form, username: '', password: '' } : { ...form }))
  if (!next) return
  show(next)
  admin.notify('Mailversand eingerichtet')
}
async function off() {
  const next = await act(adminApi.mailOff)
  if (!next) return
  show(next)
  admin.notify('Mailversand abgeschaltet')
}
async function test() {
  busy.value = true
  await admin.run('Probe verschickt, sieh auch im Spam-Ordner nach', () => adminApi.testMail(to.value.trim(), { TODAY: undefined, NORMAL: false, CHRISTMAS: true }[design.value]))
  busy.value = false
}
</script>

<template>
  <div v-if="state" class="boxes">
    <section class="box">
      <h2>Passwort vergessen</h2>
      <p>Auf der Anmeldeseite können Spieler einen Code anfordern und damit selbst ein neues Passwort setzen. Der Code gilt 15 Minuten.</p>
      <dl class="facts">
        <dt>Per Discord</dt><dd><span class="tag" :class="{ 'tag-good': state.channels.includes('DISCORD') }">{{ state.channels.includes('DISCORD') ? 'geht' : 'aus' }}</span> Direktnachricht vom Bot, wenn das Discord-Konto verknüpft ist</dd>
        <dt>Per E-Mail</dt><dd><span class="tag" :class="{ 'tag-good': state.active }">{{ state.active ? 'geht' : 'aus' }}</span> an die Adresse des Kontos</dd>
      </dl>
      <p v-if="!state.channels.length" class="muted">Zurzeit geht beides nicht. Spieler lesen dann, dass sie sich an das Team wenden sollen. Ein neues Passwort erzeugst du unter Spieler.</p>
    </section>

    <form class="box" @submit.prevent="save">
      <h2>Mailserver</h2>
      <p class="muted">Die Angaben stehen bei deinem Mailanbieter unter „Postausgang“ oder „SMTP“. Am besten legst du dafür ein eigenes Postfach an.</p>
      <label class="field">Postausgangsserver <input v-model="form.host" class="input" required maxlength="250" placeholder="smtp.beispiel.de" autocomplete="off" /></label>
      <label class="field">Verschlüsselung
        <select v-model="form.security" class="input" @change="suggestPort">
          <option value="STARTTLS">STARTTLS (meist Port 587)</option>
          <option value="TLS">SSL/TLS (meist Port 465)</option>
          <option value="NONE">Keine, nur für einen Mailserver auf diesem Rechner</option>
        </select>
      </label>
      <label class="field">Port <input v-model.number="form.port" class="input" type="number" min="1" max="65535" required /></label>
      <template v-if="form.security !== 'NONE'">
        <label class="field">Benutzername <input v-model="form.username" class="input" maxlength="200" autocomplete="off" /></label>
        <label v-if="form.username" class="field">Passwort <input v-model="form.password" class="input" type="password" maxlength="500" autocomplete="new-password" :required="!kept" :placeholder="kept ? 'gespeichert, leer lassen zum Behalten' : ''" /></label>
      </template>
      <label class="field">Absenderadresse <input v-model="form.sender" class="input" type="email" maxlength="200" required placeholder="spiel@beispiel.de" /></label>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy">Speichern</button>
        <ConfirmButton v-if="state.active" title="Mailversand abschalten" text="Die Zugangsdaten werden gelöscht. Codes für neue Passwörter kommen dann nur noch über Discord." :disabled="busy" @confirm="off">Abschalten</ConfirmButton>
      </div>
    </form>

    <form v-if="state.active" class="box" @submit.prevent="test">
      <h2>Probe</h2>
      <label class="field">Empfänger <input v-model="to" class="input" type="email" maxlength="200" required /></label>
      <label class="field">Gestaltung
        <select v-model="design" class="input">
          <option value="TODAY">So, wie sie heute aussieht</option>
          <option value="NORMAL">Normal</option>
          <option value="CHRISTMAS">Weihnachtlich</option>
        </select>
      </label>
      <p class="muted">Vom 1. Dezember bis kurz nach Weihnachten sehen Bestätigungen von selbst weihnachtlich aus. Abschalten oder verlängern kannst du das unter „Einstellungen“ bei „E-Mail“.</p>
      <div class="actions"><button class="btn" :disabled="busy">{{ busy ? 'Bitte warten …' : 'Probe schicken' }}</button></div>
    </form>
  </div>
</template>
