<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { Account } from '../../types'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const name = ref('')
const email = ref('')
/** Nur bis zum Ausblenden oder Verlassen vorhanden, der Server zeigt es nicht noch einmal. */
const password = ref<string>()
const busy = ref(false)
watch(() => `${props.account.name}\n${props.account.email}`, () => {
  name.value = props.account.name
  email.value = props.account.email ?? ''
}, { immediate: true })
const changed = computed(() => name.value !== props.account.name || email.value !== (props.account.email ?? ''))

async function save() {
  busy.value = true
  if (await admin.run('Anmeldedaten gespeichert', () => adminApi.saveLogin(props.account.id, name.value, email.value))) emit('changed')
  busy.value = false
}

async function renew() {
  await admin.run('Neues Passwort erzeugt', async () => {
    password.value = (await adminApi.newPassword(props.account.id)).password
  })
}

async function reset() {
  if (await admin.run('Zweiter Faktor zurückgesetzt', () => adminApi.resetSecondFactor(props.account.id))) emit('changed')
}
</script>

<template>
  <section class="box">
    <h2>Anmeldung</h2>
    <form v-if="admin.can('PLAYERS_LOGIN')" class="login" @submit.prevent="save">
      <div class="fields">
        <label class="field">Name <input v-model.trim="name" class="input" minlength="3" maxlength="24" autocomplete="off" required /></label>
        <label class="field">E-Mail <input v-model.trim="email" class="input" type="email" maxlength="200" autocomplete="off" :required="!!account.email" /></label>
      </div>
      <div class="actions"><button class="btn btn-primary" :disabled="busy || !changed">Speichern</button></div>
    </form>
    <div class="actions">
      <ConfirmButton v-if="admin.can('PLAYERS_LOGIN')" title="Neues Passwort" text="Neues Passwort erzeugen? Alle Sitzungen dieses Kontos enden." @confirm="renew">Neues Passwort</ConfirmButton>
      <ConfirmButton v-if="admin.isOwner && account.secondFactor" title="2FA zurücksetzen" :text="`Zweiten Faktor von „${account.name}“ zurücksetzen?`" @confirm="reset">2FA zurücksetzen</ConfirmButton>
    </div>
    <div v-if="password" class="actions" role="status">
      <label class="field">Neues Passwort (nur jetzt sichtbar) <input class="input" readonly :value="password" @focus="($event.target as HTMLInputElement).select()" /></label>
      <button type="button" class="btn btn-small" @click="password = undefined">Ausblenden</button>
    </div>
  </section>
</template>

<style scoped>
.login { display: grid; gap: 10px; }
</style>
