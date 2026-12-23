<script setup lang="ts">
import { ref } from 'vue'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'

const props = defineProps<{ id: number }>()
const admin = useAdmin()
const title = ref('')
const text = ref('')
const busy = ref(false)

async function send() {
  if (!title.value.trim() || !text.value.trim()) return
  busy.value = true
  if (await admin.run('Nachricht gesendet', () => adminApi.message(props.id, title.value.trim(), text.value.trim()))) {
    title.value = ''
    text.value = ''
  }
  busy.value = false
}
</script>

<template>
  <form class="box" @submit.prevent="send">
    <h2>Nachricht ins Postfach</h2>
    <label class="field">Betreff <input v-model="title" class="input" maxlength="100" required /></label>
    <label class="field">Text <textarea v-model="text" class="input" maxlength="4000" rows="4" required /></label>
    <div class="actions"><button class="btn btn-primary" :disabled="busy || !title.trim() || !text.trim()">Senden</button></div>
  </form>
</template>
