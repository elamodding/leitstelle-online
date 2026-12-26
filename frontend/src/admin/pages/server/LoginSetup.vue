<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { LoginsState } from '../../types'

const admin = useAdmin()
const state = ref<LoginsState>()
const form = reactive({ discord: true, google: true, googleId: '', googleSecret: '' })
const busy = ref(false)
const kept = computed(() => !!state.value?.hasSecret && form.googleId.trim() === state.value.googleId)

function show(next: LoginsState) {
  state.value = next
  Object.assign(form, { discord: next.discord, google: next.google, googleId: next.googleId, googleSecret: '' })
}
onMounted(async () => {
  const now = await admin.attempt(adminApi.loginSetup)
  if (now) show(now)
})
async function save() {
  busy.value = true
  const next = await admin.attempt(() => adminApi.saveLoginSetup({ ...form }))
  busy.value = false
  if (!next) return
  show(next)
  admin.notify('Anmeldung gespeichert')
}
</script>

<template>
  <form v-if="state" class="boxes" @submit.prevent="save">
    <section class="box">
      <h2>Anmelden mit Discord <span class="tag" :class="{ 'tag-good': state.ready.includes('DISCORD') }">{{ state.ready.includes('DISCORD') ? 'geht' : 'aus' }}</span></h2>
      <label class="check"><input v-model="form.discord" type="checkbox" /> Auf der Anmeldeseite anbieten</label>
      <p v-if="form.discord && !state.ready.includes('DISCORD')" class="muted">Trage dafür unter „Discord“ das Client-Secret deines Bots ein. Der Bot muss verbunden sein.</p>
      <p class="muted">Wer sich so registriert, hat zuerst keine E-Mail-Adresse und bekommt für das Bestätigen einer Adresse einmalig Credits. Wie viele, steht unter Einstellungen bei „Start“. Verschickt werden die Codes über „E-Mail“.</p>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Speichern</button></div>
    </section>
    <section class="box">
      <h2>Anmelden mit Google <span class="tag" :class="{ 'tag-good': state.ready.includes('GOOGLE') }">{{ state.ready.includes('GOOGLE') ? 'geht' : 'aus' }}</span></h2>
      <label class="check"><input v-model="form.google" type="checkbox" /> Auf der Anmeldeseite anbieten</label>
      <ol>
        <li>Öffne die <a class="link" href="https://console.cloud.google.com/auth/clients" target="_blank" rel="noopener noreferrer">Google Cloud Console</a> und lege ein Projekt an, falls du noch keins hast. Das ist kostenlos.</li>
        <li>Richte den Zustimmungsbildschirm ein: Zielgruppe „Extern“, danach „App veröffentlichen“. Sonst können sich nur eingetragene Testpersonen anmelden.</li>
        <li>Erstelle einen Client vom Typ „Webanwendung“ und trage diese autorisierte Weiterleitungs-URI ein:
          <input v-if="state.redirect" class="input" readonly :value="state.redirect" aria-label="Weiterleitungs-URI" @focus="($event.target as HTMLInputElement).select()" />
          <strong v-else>Die Adresse des Spiels fehlt noch. Google verlangt eine eigene Domain mit HTTPS, trage sie unter „Discord“ als Adresse des Spiels ein.</strong>
        </li>
        <li>Kopiere Client-ID und Client-Secret hierher.</li>
      </ol>
      <label class="field">Client-ID <input v-model="form.googleId" class="input" maxlength="200" autocomplete="off" placeholder="….apps.googleusercontent.com" /></label>
      <label v-if="form.googleId" class="field">Client-Secret <input v-model="form.googleSecret" class="input" type="password" maxlength="200" autocomplete="new-password" :required="!kept" :placeholder="kept ? 'gespeichert, leer lassen zum Behalten' : ''" /></label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Speichern</button></div>
    </section>
  </form>
</template>

<style scoped>
ol { margin: 0; padding-left: 20px; display: grid; gap: 8px; }
ol .input { width: 100%; margin-top: 4px; }
.check { display: flex; align-items: center; gap: 8px; }
</style>
