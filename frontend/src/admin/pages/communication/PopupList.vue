<script setup lang="ts">
import { reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import FormatField from '@/components/FormatField.vue'
import PopupDialog from '@/components/PopupDialog.vue'
import { hasOptions } from '@/lib/feedback'
import { formatNumber } from '@/lib/format'
import type { PopupQuestion } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import AudienceSelect, { type Audience } from '../../components/AudienceSelect.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp, fromLocalInput, toLocalInput } from '../../dates'
import { useAdmin } from '../../store'
import type { AdminPopup } from '../../types'
import { useUnsaved } from '../../unsaved'
import AnswersDialog from './AnswersDialog.vue'
import QuestionFields from './QuestionFields.vue'

defineProps<{ items: AdminPopup[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const edited = ref<Partial<AdminPopup>>()
const audience = ref<Audience>({ kind: 'ALL', names: '' })
const form = reactive({ title: '', button: '', link: '', again: false, text: '', level: 'INFO' as AdminPopup['level'], start: '', end: '', question: undefined as PopupQuestion | undefined })
const read = ref<AdminPopup>()
const busy = ref(false)
const preview = ref(false)
const snapshot = () => JSON.stringify([form, audience.value])
const original = ref('')
useUnsaved(() => !!edited.value && snapshot() !== original.value)

function open(item?: AdminPopup) {
  audience.value = { kind: item?.audience ?? 'ALL', allianceId: item?.allianceId, rankFrom: item?.rankFrom, rankTo: item?.rankTo, names: '' }
  form.title = item?.title ?? ''
  form.text = item?.text ?? ''
  form.button = item?.button ?? ''
  form.link = item?.link ?? ''
  form.again = false
  form.level = item?.level ?? 'INFO'
  // Zwei leere Zeilen, falls jemand auf eine Auswahl wechselt.
  form.question = item?.question && { ...item.question, options: item.question.options.length ? [...item.question.options] : ['', ''] }
  form.start = toLocalInput(item?.startAt ?? new Date().toISOString())
  form.end = toLocalInput(item?.endAt ?? new Date(Date.now() + 7 * 86_400_000).toISOString())
  original.value = snapshot()
  edited.value = item ?? {}
}

async function save() {
  const kind = audience.value.kind
  if (kind === 'PLAYERS' || !edited.value) return
  busy.value = true
  const done = await admin.run('Pop-up gespeichert', () => adminApi.savePopup(edited.value?.id ?? 0, {
    title: form.title, text: form.text, button: form.button.trim() || null, link: form.link.trim() || null, again: form.again, question: form.question && { ...form.question, options: hasOptions(form.question.kind) ? form.question.options : [] }, level: form.level, audience: kind,
    allianceId: kind === 'ALLIANCE' ? audience.value.allianceId : undefined, ...(kind === 'LEVEL' ? { rankFrom: audience.value.rankFrom, rankTo: audience.value.rankTo } : {}),
    startAt: fromLocalInput(form.start, edited.value?.startAt) ?? '', endAt: fromLocalInput(form.end, edited.value?.endAt) ?? '',
  }))
  busy.value = false
  if (!done) return
  edited.value = undefined
  emit('changed')
}
async function remove(id: number) {
  if (await admin.run('Pop-up gelöscht', () => adminApi.deletePopup(id))) emit('changed')
}

function target(item: AdminPopup) {
  if (item.audience === 'ALLIANCE') return `Verbund ${item.alliance ?? '–'}`
  return item.audience === 'LEVEL' ? `Rang: ${admin.rankSpan(item.rankFrom, item.rankTo)}` : 'Alle Spieler'
}
function state(item: AdminPopup) {
  if (new Date(item.startAt).getTime() > Date.now()) return 'geplant'
  return new Date(item.endAt).getTime() > Date.now() ? 'läuft' : 'beendet'
}
</script>

<template>
  <div class="actions"><button v-if="admin.can('COMMUNICATION_ANNOUNCE')" class="btn btn-primary" @click="open()">Neues Pop-up</button><span class="muted">Geht bei jedem Spieler einmal als Fenster im Spiel auf, sofort oder sobald er sich im Zeitraum anmeldet.</span></div>
  <div v-if="items.length" class="scroll">
    <table class="table">
      <thead><tr><th>Überschrift</th><th>Art</th><th>Für</th><th>Zeitraum</th><th>Stand</th><th class="num" title="Wie viele es schon geschlossen haben">Gelesen</th><th>Feedback</th><th /></tr></thead>
      <tbody>
        <tr v-for="item in items" :key="item.id">
          <td>{{ item.title }}</td><td>{{ item.level === 'WARNING' ? 'Wichtig' : 'Normal' }}</td><td>{{ target(item) }}</td>
          <td>{{ formatStamp(item.startAt) }} bis {{ formatStamp(item.endAt) }}</td>
          <td><span class="tag" :class="{ 'tag-good': state(item) === 'läuft' }">{{ state(item) }}</span></td>
          <td class="num">{{ formatNumber(item.read) }} / {{ formatNumber(item.reach) }}</td>
          <td><button v-if="item.question" type="button" class="btn btn-small" @click="read = item">{{ formatNumber(item.answers) }} {{ item.answers === 1 ? 'Antwort' : 'Antworten' }}<template v-if="item.average != null">, Ø {{ item.average.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }}</template></button><span v-else class="muted">keine Frage</span></td>
          <td class="actions">
            <button class="btn btn-small" @click="open(item)">{{ admin.can('COMMUNICATION_ANNOUNCE') ? 'Bearbeiten' : 'Ansehen' }}</button>
            <ConfirmButton v-if="admin.can('COMMUNICATION_ANNOUNCE')" small title="Löschen" :text="`Dieses Pop-up löschen? Wer es noch nicht gesehen hat, bekommt es nicht mehr.${item.answers ? ` Auch ${item.answers === 1 ? 'die Antwort' : `alle ${formatNumber(item.answers)} Antworten`} darauf ${item.answers === 1 ? 'geht' : 'gehen'} verloren.` : ''}`" @confirm="remove(item.id)">Löschen</ConfirmButton>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
  <EmptyNote v-else icon="windows" title="Noch keine Pop-ups">Ein Pop-up öffnet sich bei jedem Spieler einmal. Du kannst darin auch eine Frage stellen und die Antworten hier auswerten.</EmptyNote>

  <BaseDialog v-if="edited" :title="edited.id ? 'Pop-up bearbeiten' : 'Neues Pop-up'" :may-close="admin.mayLeave" @close="edited = undefined">
    <form class="form" @submit.prevent="save">
      <RightBox right="COMMUNICATION_ANNOUNCE">
      <label class="field">Überschrift <input v-model="form.title" class="input" maxlength="100" required /></label>
      <FormatField v-model="form.text" label="Text" :rows="8" :maxlength="4000" />
      <QuestionFields v-model="form.question" :locked="!!edited.id && !!edited.answers" />
      <div class="fields">
        <label class="field">Knopf, freiwillig <input v-model="form.button" class="input" maxlength="40" placeholder="Zum Beispiel: Mehr erfahren" :required="!!form.link.trim()" /></label>
        <label class="field">Link zum Knopf <input v-model="form.link" class="input" type="url" pattern="https://.*" title="Der Link muss mit https:// beginnen" maxlength="500" placeholder="https://" :required="!!form.button.trim()" /></label>
      </div>
      <div class="fields">
        <label class="field">Art <select v-model="form.level" class="input"><option value="INFO">Normal</option><option value="WARNING">Wichtig, orange markiert</option></select></label>
        <label class="field">Beginn <input v-model="form.start" class="input" type="datetime-local" required /></label>
        <label class="field">Ende <input v-model="form.end" class="input" type="datetime-local" required /></label>
        <AudienceSelect v-model="audience" />
      </div>
      <label v-if="edited.id" class="check"><input v-model="form.again" type="checkbox" /> Allen noch einmal zeigen, auch wer es schon geschlossen hat</label>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !form.text.trim()">{{ edited.id ? 'Speichern' : 'Senden' }}</button>
        <button class="btn" type="button" :disabled="!form.title.trim() || !form.text.trim()" @click="preview = true">Vorschau</button>
      </div>
      </RightBox>
    </form>
  </BaseDialog>
  <AnswersDialog v-if="read" :popup="read" @close="read = undefined" />
  <PopupDialog v-if="preview" :popup="form" @close="preview = false" />
</template>
