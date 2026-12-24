<script setup lang="ts">
import { ref } from 'vue'
import { adminApi } from '../../api'
import { ROLE_LABEL, useAdmin } from '../../store'
import type { Role } from '../../types'

defineProps<{ roles: Role[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const name = ref('')
const email = ref('')
const role = ref<Role>('SUPPORT')
/** Nur bis zum Ausblenden vorhanden, der Server zeigt das Passwort nicht noch einmal. */
const created = ref<{ name: string; password: string }>()
const busy = ref(false)

async function create() {
  busy.value = true
  const answer = await admin.attempt(() => adminApi.createMember({ name: name.value, email: email.value }, role.value))
  busy.value = false
  if (!answer) return
  created.value = { name: name.value, password: answer.password }
  name.value = email.value = ''
  admin.notify('Teamkonto angelegt')
  emit('changed')
}
</script>

<template>
  <form class="box" @submit.prevent="create">
    <h2>Neues Teamkonto</h2>
    <div class="fields">
      <label class="field">Name <input v-model.trim="name" class="input" minlength="3" maxlength="24" autocomplete="off" required /></label>
      <label class="field">E-Mail <input v-model.trim="email" class="input" type="email" maxlength="200" autocomplete="off" required /></label>
      <label class="field">Rolle <select v-model="role" class="input"><option v-for="r in roles" :key="r" :value="r">{{ ROLE_LABEL[r] }}</option></select></label>
    </div>
    <div class="actions"><button class="btn btn-primary" :disabled="busy">Anlegen</button></div>
    <div v-if="created" class="actions" role="status">
      <label class="field">Passwort für „{{ created.name }}“ (nur jetzt sichtbar) <input class="input" readonly :value="created.password" @focus="($event.target as HTMLInputElement).select()" /></label>
      <button type="button" class="btn btn-small" @click="created = undefined">Ausblenden</button>
    </div>
  </form>
</template>
