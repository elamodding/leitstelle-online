<script setup lang="ts">
import qrcode from 'qrcode-generator'
import { computed, ref } from 'vue'
import { adminApi } from './api'
import { useAdmin } from './store'

const admin = useAdmin()
const password = ref('')
const code = ref('')
const remember = ref(false)
const days = computed(() => admin.session?.deviceDays ?? 0)
const setup = ref<{ secret: string; uri: string }>()
const error = ref('')
const busy = ref(false)

/** Der QR-Code entsteht im Browser, das Geheimnis geht an keinen anderen Dienst. */
const image = computed(() => {
  if (!setup.value) return ''
  const qr = qrcode(0, 'M')
  qr.addData(setup.value.uri)
  qr.make()
  return qr.createDataURL(5, 20)
})
const secret = computed(() => setup.value?.secret.match(/.{4}/g)?.join(' '))

async function act(action: () => Promise<void>) {
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
  } finally {
    busy.value = false
  }
}

const begin = () => act(async () => {
  setup.value = await adminApi.setup(password.value)
  password.value = ''
})
const verify = () => act(async () => {
  try {
    await admin.enter(await adminApi.verify(code.value.replace(/\s/g, ''), remember.value))
  } finally {
    code.value = ''
  }
})
</script>

<template>
  <main class="page">
    <form v-if="!admin.session?.enrolled && !setup" class="card" @submit.prevent="begin">
      <h1>Zweiten Faktor einrichten</h1>
      <p>Für die Verwaltung brauchst du eine Authenticator-App auf deinem Telefon. Bestätige zuerst dein Passwort.</p>
      <label>Passwort <input v-model="password" class="input" type="password" autocomplete="current-password" required autofocus /></label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button class="btn btn-primary" :disabled="busy">Weiter</button>
      <a class="muted" href="/">Zurück zum Spiel</a>
    </form>
    <form v-else class="card" @submit.prevent="verify">
      <h1>{{ setup ? 'App verbinden' : 'Code eingeben' }}</h1>
      <template v-if="setup">
        <p>Scanne den Code mit deiner Authenticator-App oder gib den Schlüssel von Hand ein.</p>
        <img :src="image" alt="QR-Code für die Authenticator-App" />
        <p class="secret">{{ secret }}</p>
      </template>
      <label>
        Sechsstelliger Code aus der App
        <input v-model="code" class="input code" inputmode="numeric" autocomplete="one-time-code" pattern="\d{3}\s?\d{3}" title="Sechs Ziffern" required autofocus />
      </label>
      <label v-if="days" class="check"><input v-model="remember" type="checkbox" /> <span>Dieses Gerät {{ days === 1 ? 'einen Tag' : `${days} Tage` }} merken<small class="muted">Bis dahin brauchst du hier keinen neuen Code. Nur auf eigenen Geräten ankreuzen.</small></span></label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button class="btn btn-primary" :disabled="busy">Bestätigen</button>
      <p v-if="!setup" class="muted">Telefon verloren? Der Owner kann den zweiten Faktor zurücksetzen.</p>
      <a class="muted" href="/">Zurück zum Spiel</a>
    </form>
  </main>
</template>

<style scoped>
.page { height: 100%; overflow: auto; display: grid; grid-template-columns: auto; place-content: center; padding: 24px; }
.card { width: min(380px, 90vw); display: grid; gap: 14px; }
h1 { font-size: 22px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; font-size: 15px; padding: 9px 10px; }
.code { font-size: 22px; letter-spacing: 4px; text-align: center; font-variant-numeric: tabular-nums; }
.check { display: flex; align-items: start; gap: 9px; }
.check input { margin-top: 3px; }
.check small { display: block; font-weight: 400; }
.btn { padding: 10px; font-size: 15px; }
img { justify-self: center; width: 230px; border-radius: var(--radius); image-rendering: pixelated; }
.secret { text-align: center; font-family: monospace; font-size: 14px; user-select: all; }
.error { background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); padding: 8px 10px; color: #fff; }
</style>
