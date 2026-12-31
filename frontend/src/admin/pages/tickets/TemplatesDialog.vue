<script setup lang="ts">
import { reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { CATEGORY_LABEL } from '@/lib/tickets'
import type { TicketCategory } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { TicketTemplate } from '../../types'

/** Antwortvorlagen ansehen und mit dem Recht „Spielinhalte“ ändern. */
defineProps<{ templates: TicketTemplate[] }>()
const emit = defineEmits<{ close: []; change: [templates: TicketTemplate[]] }>()
const admin = useAdmin()
const editing = ref(false)
const busy = ref(false)
const draft = reactive({ id: undefined as number | undefined, title: '', category: '' as TicketCategory | '', text: '' })

function edit(template?: TicketTemplate) {
  Object.assign(draft, { id: template?.id, title: template?.title ?? '', category: template?.category ?? '', text: template?.text ?? '' })
  editing.value = true
}
async function run(action: () => Promise<TicketTemplate[]>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  emit('change', result)
  editing.value = false
}
const save = () => run(() => adminApi.saveTicketTemplate(draft.id, { title: draft.title.trim(), category: draft.category || undefined, text: draft.text.trim() }))
</script>

<template>
  <BaseDialog title="Antwortvorlagen" wide @close="emit('close')">
    <form v-if="editing" class="form" @submit.prevent="save">
      <label class="field">Titel <input v-model="draft.title" class="input" maxlength="60" required /></label>
      <label class="field">Steht vorn bei
        <select v-model="draft.category" class="input"><option value="">allen Tickets</option><option v-for="(name, key) in CATEGORY_LABEL" :key="key" :value="key">{{ name }}</option></select>
      </label>
      <label class="field">Text <textarea v-model="draft.text" class="input" rows="7" maxlength="2000" required /></label>
      <p class="muted">{spieler}, {nummer} und {betreff} ersetzt das Spiel beim Einfügen.</p>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !draft.title.trim() || !draft.text.trim()">Speichern</button>
        <button type="button" class="btn" @click="editing = false">Abbrechen</button>
      </div>
    </form>
    <div v-else class="form">
      <button v-if="admin.can('TICKETS_TEMPLATES')" type="button" class="btn btn-primary add" @click="edit()">Neue Vorlage</button>
      <p v-else class="muted">Ändern kann sie, wer das Recht „Antwortvorlagen ändern“ hat.</p>
      <article v-for="template in templates" :key="template.id" class="box">
        <div class="actions"><strong>{{ template.title }}</strong><span v-if="template.category" class="tag">{{ CATEGORY_LABEL[template.category] }}</span></div>
        <p class="text">{{ template.text }}</p>
        <div v-if="admin.can('TICKETS_TEMPLATES')" class="actions">
          <button type="button" class="btn btn-small" @click="edit(template)">Ändern</button>
          <ConfirmButton small title="Vorlage löschen" :text="`„${template.title}“ löschen?`" :disabled="busy" @confirm="run(() => adminApi.deleteTicketTemplate(template.id))">Löschen</ConfirmButton>
        </div>
      </article>
      <p v-if="!templates.length" class="empty">Noch keine Vorlagen.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.add { justify-self: start; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
