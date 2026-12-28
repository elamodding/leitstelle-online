<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { confirmedText, needsPassword, PROVIDERS } from '@/externalLogin'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber } from '@/lib/format'
import type { EmailState, LoginProvider } from '@/lib/types'

/** E-Mail-Adresse und Anmeldewege des eigenen Kontos. */
const emit = defineEmits<{ confirmed: [] }>()
const game = useGame()
const state = ref<EmailState>()
const email = ref('')
const password = ref('')
const code = ref('')
const busy = ref(false)
/** Die Adresse steht gerade zum Ändern offen. */
const editing = ref(false)
/** Verbinden braucht das Passwort, wenn das Konto eins hat. */
const connecting = ref<LoginProvider>()
const open = computed(() => (game.config?.logins ?? []).filter((p) => !state.value?.logins.includes(p)))

function show(next: EmailState) {
  state.value = next
  email.value = next.waiting ?? next.email ?? ''
  password.value = ''
}
async function act<T>(action: () => Promise<T>): Promise<T | undefined> {
  busy.value = true
  const answer = await game.attempt(action)
  busy.value = false
  return answer
}
onMounted(async () => {
  const now = await api.account().catch(() => undefined)
  if (now) show(now)
})
async function send() {
  const next = await act(() => api.setEmail(email.value.trim(), password.value))
  if (!next) return
  show(next)
  editing.value = false
  code.value = ''
  game.toast('Code verschickt, sieh auch im Spam-Ordner nach', 'success')
}
async function confirm() {
  const done = await act(() => api.confirmEmail(code.value))
  if (!done) return
  show(done.account)
  code.value = ''
  game.toast(confirmedText(done.credits), 'success')
  emit('confirmed')
}
async function connect(provider: LoginProvider) {
  if (state.value?.password && connecting.value !== provider) {
    connecting.value = provider
    password.value = ''
    return
  }
  const page = await act(() => api.connectLogin(provider, password.value))
  if (page) location.assign(page.url)
}
async function disconnect(provider: LoginProvider) {
  const next = await act(async () => {
    await api.disconnectLogin(provider)
    return api.account()
  })
  if (next) show(next)
}
</script>

<template>
  <section v-if="state" class="account">
    <h3>E-Mail-Adresse und Anmeldung</h3>
    <p v-if="state.email">
      E-Mail-Adresse: <strong>{{ state.email }}</strong>
      <span class="muted">{{ state.verified ? ' (bestätigt)' : ' (noch nicht bestätigt)' }}</span>
    </p>
    <p v-else class="muted">Du hast noch keine E-Mail-Adresse hinterlegt. Mit ihr kommst du auch dann in dein Konto, wenn du dich sonst nicht mehr anmelden kannst.</p>
    <p v-if="state.reward && state.available" class="gift">Einmalig {{ formatNumber(state.reward) }} Credits, sobald du eine Adresse bestätigst</p>
    <template v-if="state.available">
      <form v-if="state.waiting && !editing" class="row" @submit.prevent="confirm">
        <label>Code aus der E-Mail an {{ state.waiting }}
          <input v-model="code" class="input code" maxlength="12" autocomplete="one-time-code" autocapitalize="characters" required />
        </label>
        <div class="buttons">
          <button class="btn btn-small btn-primary" :disabled="busy">Bestätigen</button>
          <button type="button" class="btn btn-small" :disabled="busy" @click="editing = true">Neuer Code oder andere Adresse</button>
        </div>
      </form>
      <form v-else-if="editing || !state.verified" class="row" @submit.prevent="send">
        <label>{{ state.email ? 'Adresse' : 'Deine E-Mail-Adresse' }}
          <input v-model="email" class="input" type="email" maxlength="200" autocomplete="email" required />
        </label>
        <label v-if="needsPassword(state, email)">Dein Passwort
          <input v-model="password" class="input" type="password" autocomplete="current-password" required />
        </label>
        <div class="buttons">
          <button class="btn btn-small btn-primary" :disabled="busy">Code schicken</button>
          <button v-if="editing" type="button" class="btn btn-small" @click="show(state); editing = false">Abbrechen</button>
        </div>
      </form>
      <div v-else class="buttons"><button type="button" class="btn btn-small" @click="editing = true">Adresse ändern</button></div>
    </template>
    <template v-if="state.logins.length || open.length">
      <p>Anmelden mit:</p>
      <ul>
        <li v-if="state.password">Name oder E-Mail-Adresse und Passwort</li>
        <li v-for="p in state.logins" :key="p">{{ PROVIDERS[p] }} <button type="button" class="btn btn-small" :disabled="busy" @click="disconnect(p)">Trennen</button></li>
      </ul>
      <form v-if="connecting" class="row" @submit.prevent="connect(connecting)">
        <label>Dein Passwort, dann geht es weiter zu {{ PROVIDERS[connecting] }}
          <input v-model="password" class="input" type="password" autocomplete="current-password" required />
        </label>
        <div class="buttons">
          <button class="btn btn-small btn-primary" :disabled="busy">Weiter</button>
          <button type="button" class="btn btn-small" @click="connecting = undefined">Abbrechen</button>
        </div>
      </form>
      <div v-else-if="open.length" class="buttons">
        <button v-for="p in open" :key="p" type="button" class="btn btn-small" :disabled="busy" @click="connect(p)">{{ PROVIDERS[p] }} hinzufügen</button>
      </div>
    </template>
  </section>
</template>

<style scoped>
.account { display: grid; gap: 8px; border-top: 1px solid var(--line, #333); margin: 0 16px; padding: 14px 0 16px; }
.account h3, .account p, ul { margin: 0; }
ul { padding-left: 18px; display: grid; gap: 6px; }
.gift { font-weight: 600; color: var(--credits, #7ddc8a); }
.row { display: grid; gap: 8px; }
.row label { display: grid; gap: 5px; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.code { font-family: ui-monospace, monospace; letter-spacing: 0.15em; text-transform: uppercase; }
</style>
