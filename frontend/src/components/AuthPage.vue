<script setup lang="ts">
import logo from '@branding/logo.png'
import { computed, reactive, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'

const emit = defineEmits<{ done: [] }>()
const game = useGame()
type Mode = 'login' | 'register' | 'forgot' | 'reset'
const mode = ref<Mode>('login')
const form = reactive({ name: '', email: '', password: '', code: '' })
const TITLES: Record<Mode, string> = { login: 'Anmelden', register: 'Konto erstellen', forgot: 'Passwort vergessen', reset: 'Neues Passwort' }
const SUBMIT: Record<Mode, string> = { login: 'Anmelden', register: 'Konto erstellen', forgot: 'Code schicken', reset: 'Passwort speichern' }
/** Wege, auf denen der Code kommt. */
const ways = computed(() => game.config?.passwordReset ?? [])
const sentTo = computed(() => [
  ways.value.includes('MAIL') && 'an die E-Mail-Adresse deines Kontos',
  ways.value.includes('DISCORD') && 'als Discord-Nachricht, wenn dein Discord-Konto seit mindestens sieben Tagen verknüpft ist',
].filter(Boolean).join(' und '))
/** Der Code gilt nur zusammen mit der Anforderung, die ihn ausgelöst hat. */
let ticket = ''
const error = ref('')
const busy = ref(false)

async function submit() {
  busy.value = true
  error.value = ''
  try {
    if (mode.value === 'login') await api.login(form.name, form.password)
    else if (mode.value === 'register') await api.register(form.name, form.email, form.password)
    else if (mode.value === 'forgot') {
      const { request } = await api.forgotPassword(form.name)
      switchTo('reset')
      ticket = request
      return
    } else {
      await api.resetPassword(form.name, ticket, form.code, form.password)
      // Ab hier gilt das neue Passwort. Scheitert die Anmeldung, etwa wegen einer Sperre, steht der Grund im normalen Formular.
      mode.value = 'login'
      await api.login(form.name, form.password)
    }
    emit('done')
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
  } finally {
    busy.value = false
  }
}

function switchTo(next: Mode) {
  form.password = ''
  form.code = ''
  mode.value = next
  error.value = ''
}
</script>

<template>
  <main class="page">
    <img :src="logo" alt="Leitstelle-Live" />
    <form class="card" @submit.prevent="submit">
      <h1>{{ TITLES[mode] }}</h1>
      <p v-if="mode === 'forgot' && !ways.length">Neue Passwörter vergibt hier das Team. Melde dich dort und nenne deinen Spielnamen.</p>
      <p v-else-if="mode === 'forgot'">Wir schicken dir einen Code {{ sentTo }}.</p>
      <p v-else-if="mode === 'reset'" role="status">Gibt es das Konto, ist der Code unterwegs: {{ sentTo }}. Er gilt 15 Minuten. Sieh auch im Spam-Ordner nach.</p>
      <label v-if="mode !== 'forgot' || ways.length">
        {{ mode === 'register' ? 'Spielername' : 'Spielername oder E-Mail-Adresse' }}
        <input v-model="form.name" class="input" name="username" autocomplete="username" required autofocus />
      </label>
      <label v-if="mode === 'register'">
        E-Mail-Adresse
        <input v-model="form.email" class="input" type="email" name="email" autocomplete="email" required />
      </label>
      <label v-if="mode === 'reset'">
        Code
        <input v-model="form.code" class="input code" name="code" autocomplete="one-time-code" autocapitalize="characters" maxlength="12" required />
      </label>
      <label v-if="mode !== 'forgot'">
        {{ mode === 'reset' ? 'Neues Passwort' : 'Passwort' }}
        <input
          v-model="form.password" class="input" type="password" name="password" required
          :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
          :minlength="mode === 'login' ? undefined : 10"
        />
        <small v-if="mode !== 'login'" class="muted">Mindestens 10 Zeichen</small>
      </label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button v-if="mode !== 'forgot' || ways.length" class="btn btn-primary" :disabled="busy">{{ SUBMIT[mode] }}</button>
      <p v-if="mode === 'login'" class="muted"><button type="button" class="link switch" @click="switchTo('forgot')">Passwort vergessen?</button></p>
      <p v-else-if="mode === 'reset'" class="muted">Nichts angekommen? <button type="button" class="link switch" @click="switchTo('forgot')">Noch einmal anfordern</button></p>
      <p v-else-if="mode === 'forgot'" class="muted"><button type="button" class="link switch" @click="switchTo('login')">Zurück zur Anmeldung</button></p>
      <p v-if="mode === 'login' && game.config?.registrationOpen" class="muted">
        Noch kein Konto?
        <button type="button" class="link switch" @click="switchTo('register')">Konto erstellen</button>
      </p>
      <p v-else-if="mode === 'register'" class="muted">
        Schon ein Konto?
        <button type="button" class="link switch" @click="switchTo('login')">Anmelden</button>
      </p>
    </form>
  </main>
</template>

<style scoped>
.page { height: 100%; overflow: auto; display: grid; grid-template-columns: minmax(0, 1fr); align-content: center; justify-items: center; gap: 26px; padding: 24px; }
img { mix-blend-mode: lighten; width: min(560px, 100%); }
.card { width: min(380px, 100%); display: grid; gap: 14px; }
h1 { font-size: 22px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; font-size: 15px; padding: 9px 10px; }
.btn { padding: 10px; font-size: 15px; }
.error { background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); padding: 8px 10px; color: #fff; }
.code { font-family: ui-monospace, monospace; letter-spacing: 0.15em; text-transform: uppercase; }
.switch { text-decoration: underline; color: #fff; }
</style>
