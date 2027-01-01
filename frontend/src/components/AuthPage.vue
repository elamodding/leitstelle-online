<script setup lang="ts">
import logo from '@branding/logo.png'
import FormattedText from './FormattedText.vue'
import LegalLinks from './LegalLinks.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { forgetInvite, invitedBy, rewardText } from '@/creator'
import { RESTORE_HINT } from '@/discordLink'
import { externalWaits, PROVIDERS } from '@/externalLogin'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { CreatorReward, ExternalOutcome, LoginProvider } from '@/lib/types'

const emit = defineEmits<{ done: [] }>()
const game = useGame()
type Mode = 'login' | 'register' | 'forgot' | 'reset' | 'name'
const invite = invitedBy()
/** Wer über den Link eines Creators kommt, landet gleich bei der Registrierung. */
const mode = ref<Mode>(invite && game.config?.registrationOpen && game.config.creatorCodes ? 'register' : 'login')
const form = reactive({ name: '', email: '', password: '', code: '', creator: invite })
const joining = computed(() => mode.value === 'register' || mode.value === 'name')
const offer = ref<{ code: string; creator: string; reward: CreatorReward }>()
const creatorError = ref('')
/** Ohne gültige Codes gibt es das Feld nicht, dann darf auch ein gemerkter Code aus einem alten Link niemanden aufhalten. */
const creatorCode = () => (game.config?.creatorCodes ? form.creator.trim() : '')
/** Prüft den Code schon vor dem Abschicken, damit man sieht, wem er gehört und was er bringt. */
async function checkCreator() {
  const code = form.creator.trim()
  if (!code || !game.config?.creatorCodes) return
  try {
    const found = await api.creatorOffer(code)
    if (form.creator.trim() === code) offer.value = found
  } catch (e) {
    if (form.creator.trim() === code) creatorError.value = e instanceof Error ? e.message : ''
  }
}
watch(() => form.creator, () => {
  offer.value = undefined
  creatorError.value = ''
})
watch(joining, (now) => { if (now) void checkCreator() }, { immediate: true })
const TITLES: Record<Mode, string> = { login: 'Anmelden', register: 'Konto erstellen', forgot: 'Passwort vergessen', reset: 'Neues Passwort', name: 'Fast geschafft' }
const SUBMIT: Record<Mode, string> = { login: 'Anmelden', register: 'Konto erstellen', forgot: 'Code schicken', reset: 'Passwort speichern', name: 'Konto erstellen' }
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

/** Beim Anbieter ausgewiesen, aber noch ohne Spielkonto. */
const pending = ref<ExternalOutcome['pending']>()

onMounted(async () => {
  window.addEventListener('pageshow', (e) => { if (e.persisted) busy.value = false })
  if (!externalWaits(location.search)) return
  history.replaceState(history.state, '', location.pathname)
  const outcome = await api.external().catch(() => undefined)
  error.value = outcome?.error ?? ''
  if (!outcome?.pending || outcome.error) return
  pending.value = outcome.pending
  form.name = outcome.pending.name
  mode.value = 'name'
})

/** Zum Anbieter, von dort geht es nach der Zustimmung von selbst zurück. */
async function external(provider: LoginProvider) {
  busy.value = true
  error.value = ''
  try {
    location.assign((await api.startExternal(provider)).url)
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
    busy.value = false
  }
}

async function submit() {
  busy.value = true
  error.value = ''
  try {
    if (mode.value === 'login') await api.login(form.name, form.password)
    else if (mode.value === 'register') {
      await api.register(form.name, form.email, form.password, creatorCode())
      forgetInvite()
    }
    else if (mode.value === 'name') {
      await api.registerExternal(form.name, creatorCode())
      forgetInvite()
      const account = await api.account().catch(() => undefined)
      if (account?.reward && account.available) game.toast(`Bestätige in den Einstellungen deine E-Mail-Adresse und bekomme ${formatNumber(account.reward)} Credits.`)
    }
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
/** Beschreibung des Spiels für alle, die es noch nicht kennen. Fehlt sie, geht das Anmelden trotzdem. */
const intro = ref('')
onMounted(() => api.intro().then((r) => (intro.value = r.text)).catch(() => {}))
</script>

<template>
  <main class="page">
    <img :src="logo" alt="Leitstelle-Live" />
    <form class="card" @submit.prevent="submit">
      <h1>{{ TITLES[mode] }}</h1>
      <template v-if="(mode === 'login' || mode === 'register') && game.config?.logins.length">
        <button v-for="p in game.config.logins" :key="p" type="button" class="btn provider" :disabled="busy" @click="external(p)">
          <svg v-if="p === 'DISCORD'" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M20.3 4.4A19.8 19.8 0 0 0 15.4 3l-.6 1.2a18.3 18.3 0 0 0-5.6 0L8.6 3a19.7 19.7 0 0 0-4.9 1.4C.6 9-.3 13.6.1 18.1a19.9 19.9 0 0 0 6 3l1.3-2a13 13 0 0 1-2-1l.5-.4a14.2 14.2 0 0 0 12.2 0l.5.4a13 13 0 0 1-2 1l1.3 2a19.8 19.8 0 0 0 6-3c.5-5.2-.8-9.8-3.6-13.7ZM8 15.3c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4Zm8 0c-1.2 0-2.2-1.1-2.2-2.4s1-2.4 2.2-2.4 2.2 1.1 2.2 2.4-1 2.4-2.2 2.4Z" /></svg>
          <svg v-else viewBox="0 0 24 24" aria-hidden="true"><path fill="#4285F4" d="M23 12.3c0-.8-.1-1.6-.2-2.3H12v4.4h6.2a5.3 5.3 0 0 1-2.3 3.5v2.9h3.7c2.200-2 3.4-5 3.4-8.5Z" /><path fill="#34A853" d="M12 23.5c3.100 0 5.7-1 7.6-2.8l-3.7-2.9c-1 .7-2.3 1.1-3.9 1.1-3 0-5.5-2-6.4-4.7H1.800v3A11.5 11.5 0 0 0 12 23.5Z" /><path fill="#FBBC05" d="M5.600 14.200a6.9 6.9 0 0 1 0-4.4v-3H1.800a11.5 11.5 0 0 0 0 10.3l3.8-2.9Z" /><path fill="#EA4335" d="M12 5.100c1.7 0 3.200.6 4.4 1.7l3.3-3.3A11.5 11.5 0 0 0 1.800 6.800l3.8 3C6.500 7.100 9 5.100 12 5.100Z" /></svg>
          {{ mode === 'login' ? 'Anmelden' : 'Registrieren' }} mit {{ PROVIDERS[p] }}
        </button>
        <p v-if="game.config.discordRestore && game.config.logins.includes('DISCORD')" class="muted">Mit Discord: {{ RESTORE_HINT }}</p>
        <p class="or muted">oder mit {{ mode === 'login' ? 'Passwort' : 'E-Mail-Adresse' }}</p>
      </template>
      <p v-if="mode === 'name' && pending">{{ PROVIDERS[pending.provider] }} hat dich bestätigt. Wähle nur noch deinen Spielernamen.</p>
      <p v-if="mode === 'forgot' && !ways.length">Neue Passwörter vergibt hier das Team. Melde dich dort und nenne deinen Spielnamen.</p>
      <p v-else-if="mode === 'forgot'">Wir schicken dir einen Code {{ sentTo }}.</p>
      <p v-else-if="mode === 'reset'" role="status">Gibt es das Konto, ist der Code unterwegs: {{ sentTo }}. Er gilt 15 Minuten. Sieh auch im Spam-Ordner nach.</p>
      <label v-if="mode !== 'forgot' || ways.length">
        {{ mode === 'register' || mode === 'name' ? 'Spielername' : 'Spielername oder E-Mail-Adresse' }}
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
      <label v-if="mode !== 'forgot' && mode !== 'name'">
        {{ mode === 'reset' ? 'Neues Passwort' : 'Passwort' }}
        <input
          v-model="form.password" class="input" type="password" name="password" required
          :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
          :minlength="mode === 'login' ? undefined : 10"
        />
        <small v-if="mode !== 'login'" class="muted">Mindestens 10 Zeichen</small>
      </label>
      <label v-if="joining && game.config?.creatorCodes">
        Creator-Code (freiwillig)
        <input v-model="form.creator" class="input" name="creator" autocomplete="off" autocapitalize="none" spellcheck="false" maxlength="40" @change="checkCreator" />
        <small v-if="offer" class="offer" role="status">Code von {{ offer.creator }}. Du bekommst zum Start: {{ rewardText(offer.reward) }}</small>
        <small v-else-if="creatorError" class="wrong" role="alert">{{ creatorError }}</small>
        <small v-else class="muted">Bringt dir eine Belohnung. Nach der Registrierung geht es nicht mehr.</small>
      </label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button v-if="mode !== 'forgot' || ways.length" class="btn btn-primary" :disabled="busy">{{ SUBMIT[mode] }}</button>
      <p v-if="mode === 'login'" class="muted"><button type="button" class="link switch" @click="switchTo('forgot')">Passwort vergessen?</button></p>
      <p v-else-if="mode === 'reset'" class="muted">Nichts angekommen? <button type="button" class="link switch" @click="switchTo('forgot')">Noch einmal anfordern</button></p>
      <p v-else-if="mode === 'forgot'" class="muted"><button type="button" class="link switch" @click="switchTo('login')">Zurück zur Anmeldung</button></p>
      <p v-if="mode === 'name'" class="muted">Du spielst schon? <button type="button" class="link switch" @click="switchTo('login')">Mit Passwort anmelden</button> und das Konto danach in den Einstellungen verbinden.</p>
      <p v-if="mode === 'login' && game.config?.registrationOpen" class="muted">
        Noch kein Konto?
        <button type="button" class="link switch" @click="switchTo('register')">Konto erstellen</button>
      </p>
      <p v-else-if="mode === 'register'" class="muted">
        Schon ein Konto?
        <button type="button" class="link switch" @click="switchTo('login')">Anmelden</button>
      </p>
    </form>
    <footer class="legal muted"><LegalLinks /></footer>
    <section v-if="intro && mode !== 'name'" class="intro" aria-label="Über das Spiel">
      <FormattedText :text="intro" />
      <p><a class="link" href="/neuigkeiten">Neuigkeiten und Updates</a></p>
    </section>
  </main>
</template>

<style scoped>
.page { height: 100%; overflow: auto; display: grid; grid-template-columns: minmax(0, 1fr); align-content: safe center; justify-items: center; gap: 26px; padding: 24px; }
.legal { display: flex; flex-wrap: wrap; justify-content: center; gap: 4px 22px; }
.legal:empty { display: none; }
.legal :deep(a) { padding: 6px 0; color: inherit; }
.intro { width: min(760px, 100%); border-top: 1px solid var(--line); padding-top: 18px; line-height: 1.55; }
img { mix-blend-mode: lighten; width: min(560px, 100%); }
.card { width: min(380px, 100%); display: grid; gap: 14px; }
h1 { font-size: 22px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; font-size: 15px; padding: 9px 10px; }
.btn { padding: 10px; font-size: 15px; }
.provider { display: flex; align-items: center; justify-content: center; gap: 10px; }
.provider svg { width: 20px; height: 20px; }
.or { display: flex; align-items: center; gap: 10px; margin: 0; }
.or::before, .or::after { content: ''; flex: 1; border-top: 1px solid var(--line, #333); }
.error { background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); padding: 8px 10px; color: #fff; }
.offer, .wrong { font-weight: 400; }
.offer { color: var(--credits, #7ddc8a); }
.wrong { color: #ff8f8f; }
.code { font-family: ui-monospace, monospace; letter-spacing: 0.15em; text-transform: uppercase; }
.switch { text-decoration: underline; color: #fff; }
</style>
