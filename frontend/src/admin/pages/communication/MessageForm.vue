<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../api'
import AudienceSelect, { type Audience } from '../../components/AudienceSelect.vue'
import { LEVEL_LABEL } from '../../labels'
import { useAdmin } from '../../store'
import { useUnsaved } from '../../unsaved'

const emit = defineEmits<{ sent: [] }>()
const admin = useAdmin()
const audience = ref<Audience>({ kind: 'ALL', names: '' })
const form = reactive({ title: '', text: '' })
const busy = ref(false)
const asking = ref(false)
useUnsaved(() => !!(form.title.trim() || form.text.trim()))
const target = computed(() => {
  const { kind, level, names } = audience.value
  if (kind === 'ALL') return 'alle Spieler'
  if (kind === 'LEVEL') return `die Spielerstufe „${level ? LEVEL_LABEL[level] : ''}“`
  return kind === 'ALLIANCE' ? 'den ausgewählten Verbund' : `${names.split('\n').filter((n) => n.trim()).length} einzelne Spieler`
})

async function send() {
  const { kind, allianceId, level, names } = audience.value
  asking.value = false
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
  <form class="box" @submit.prevent="asking = true">
    <h2>Nachricht ins Postfach</h2>
    <div class="fields">
      <AudienceSelect v-model="audience" players />
      <label class="field full">Betreff <input v-model="form.title" class="input" maxlength="100" required /></label>
      <label class="field full">Text <textarea v-model="form.text" class="input" rows="5" maxlength="4000" required /></label>
    </div>
    <div class="actions"><button class="btn btn-primary" :disabled="busy">Senden …</button></div>
  </form>
  <BaseDialog v-if="asking" title="Nachricht senden" @close="asking = false">
    <div class="form">
      <p>„{{ form.title }}“ an {{ target }} senden? Zurückholen lässt sie sich nicht.</p>
      <div class="actions">
        <button type="button" class="btn btn-primary" @click="send">Senden</button>
        <button type="button" class="btn" @click="asking = false">Abbrechen</button>
      </div>
    </div>
  </BaseDialog>
</template>
