<script setup lang="ts">
import { reactive, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import AudienceSelect, { type Audience } from '../../components/AudienceSelect.vue'
import { useAdmin } from '../../store'

const emit = defineEmits<{ sent: [] }>()
const admin = useAdmin()
const audience = ref<Audience>({ kind: 'ALL', names: '' })
const form = reactive({ title: '', text: '' })
const busy = ref(false)

async function send() {
  const { kind, allianceId, level, names } = audience.value
  busy.value = true
  const result = await admin.attempt(() => adminApi.sendMessage({
    allianceId: kind === 'ALLIANCE' ? allianceId : undefined, level: kind === 'LEVEL' ? level : undefined,
    names: kind === 'PLAYERS' ? names.split('\n').map((n) => n.trim()).filter(Boolean) : undefined, title: form.title, text: form.text,
  }))
  busy.value = false
  if (!result) return
  admin.notify(`Nachricht geht an ${formatNumber(result.count)} Spieler`)
  form.title = ''
  form.text = ''
  emit('sent')
}
</script>

<template>
  <form class="box" @submit.prevent="send">
    <h2>Nachricht ins Postfach</h2>
    <div class="fields">
      <AudienceSelect v-model="audience" players />
      <label class="field full">Betreff <input v-model="form.title" class="input" maxlength="100" required /></label>
      <label class="field full">Text <textarea v-model="form.text" class="input" rows="5" maxlength="4000" required /></label>
    </div>
    <div class="actions"><button class="btn btn-primary" :disabled="busy">Senden</button></div>
  </form>
</template>
