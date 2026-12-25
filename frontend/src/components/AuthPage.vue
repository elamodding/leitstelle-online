<script setup lang="ts">
import logo from '@branding/logo.png'
import { reactive, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'

const emit = defineEmits<{ done: [] }>()
const game = useGame()
const mode = ref<'login' | 'register'>('login')
const form = reactive({ name: '', email: '', password: '' })
const error = ref('')
const busy = ref(false)

async function submit() {
  busy.value = true
  error.value = ''
  try {
    if (mode.value === 'login') await api.login(form.name, form.password)
    else await api.register(form.name, form.email, form.password)
    emit('done')
  } catch (e) {
    error.value = e instanceof Error ? e.message : 'Unbekannter Fehler'
  } finally {
    busy.value = false
  }
}

function switchTo(next: 'login' | 'register') {
  mode.value = next
  error.value = ''
}
</script>

<template>
  <main class="page">
    <img :src="logo" alt="Leitstelle-Live" />
    <form class="card" @submit.prevent="submit">
      <h1>{{ mode === 'login' ? 'Anmelden' : 'Konto erstellen' }}</h1>
      <label>
        {{ mode === 'login' ? 'Spielername oder E-Mail-Adresse' : 'Spielername' }}
        <input v-model="form.name" class="input" name="username" autocomplete="username" required autofocus />
      </label>
      <label v-if="mode === 'register'">
        E-Mail-Adresse
        <input v-model="form.email" class="input" type="email" name="email" autocomplete="email" required />
      </label>
      <label>
        Passwort
        <input
          v-model="form.password" class="input" type="password" name="password" required
          :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
          :minlength="mode === 'register' ? 10 : undefined"
        />
        <small v-if="mode === 'register'" class="muted">Mindestens 10 Zeichen</small>
      </label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <button class="btn btn-primary" :disabled="busy">
        {{ mode === 'login' ? 'Anmelden' : 'Konto erstellen' }}
      </button>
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
.page { height: 100%; overflow: auto; display: grid; align-content: center; justify-items: center; gap: 26px; padding: 24px; }
img { mix-blend-mode: lighten; width: min(560px, 92vw); }
.card { width: min(380px, 100%); display: grid; gap: 14px; }
h1 { font-size: 22px; }
label { display: grid; gap: 5px; font-weight: 600; }
.input { font-weight: 400; font-size: 15px; padding: 9px 10px; }
.btn { padding: 10px; font-size: 15px; }
.error { background: #3a1214; border: 1px solid var(--brand-red); border-radius: var(--radius); padding: 8px 10px; color: #fff; }
.switch { text-decoration: underline; color: #fff; }
</style>
