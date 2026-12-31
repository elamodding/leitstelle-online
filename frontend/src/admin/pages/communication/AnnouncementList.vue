<script setup lang="ts">
import { reactive, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import AudienceSelect, { type Audience } from '../../components/AudienceSelect.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp, fromLocalInput, toLocalInput } from '../../dates'
import { useAdmin } from '../../store'
import type { Announcement } from '../../types'
import { useUnsaved } from '../../unsaved'

defineProps<{ items: Announcement[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const edited = ref<Partial<Announcement>>()
const audience = ref<Audience>({ kind: 'ALL', names: '' })
const form = reactive({ text: '', level: 'INFO' as Announcement['level'], start: '', end: '' })
const busy = ref(false)
const snapshot = () => JSON.stringify([form, audience.value])
const original = ref('')
useUnsaved(() => !!edited.value && snapshot() !== original.value)

function open(item?: Announcement) {
  audience.value = { kind: item?.audience ?? 'ALL', allianceId: item?.allianceId, rankFrom: item?.rankFrom, rankTo: item?.rankTo, names: '' }
  form.text = item?.text ?? ''
  form.level = item?.level ?? 'INFO'
  form.start = toLocalInput(item?.startAt ?? new Date().toISOString())
  form.end = toLocalInput(item?.endAt ?? new Date(Date.now() + 86_400_000).toISOString())
  original.value = snapshot()
  edited.value = item ?? {}
}

async function save() {
  const kind = audience.value.kind
  if (kind === 'PLAYERS' || !edited.value) return
  busy.value = true
  const done = await admin.run('Ankündigung gespeichert', () => adminApi.saveAnnouncement(edited.value?.id ?? 0, {
    text: form.text, level: form.level, audience: kind,
    allianceId: kind === 'ALLIANCE' ? audience.value.allianceId : undefined, ...(kind === 'LEVEL' ? { rankFrom: audience.value.rankFrom, rankTo: audience.value.rankTo } : {}),
    startAt: fromLocalInput(form.start, edited.value?.startAt) ?? '', endAt: fromLocalInput(form.end, edited.value?.endAt) ?? '',
  }))
  busy.value = false
  if (!done) return
  edited.value = undefined
  emit('changed')
}
async function remove(id: number) {
  if (await admin.run('Ankündigung gelöscht', () => adminApi.deleteAnnouncement(id))) emit('changed')
}

function target(item: Announcement) {
  if (item.audience === 'ALLIANCE') return `Verbund ${item.alliance ?? '–'}`
  return item.audience === 'LEVEL' ? `Rang: ${admin.rankSpan(item.rankFrom, item.rankTo)}` : 'Alle Spieler'
}
function state(item: Announcement) {
  if (new Date(item.startAt).getTime() > Date.now()) return 'geplant'
  return new Date(item.endAt).getTime() > Date.now() ? 'sichtbar' : 'beendet'
}
</script>

<template>
  <div class="actions"><button v-if="admin.can('COMMUNICATION_ANNOUNCE')" class="btn btn-primary" @click="open()">Neue Ankündigung</button><span class="muted">Erscheint als Zeile über dem Spiel, Spieler können sie schließen.</span></div>
  <div v-if="items.length" class="scroll">
    <table class="table">
      <thead><tr><th>Text</th><th>Art</th><th>Für</th><th>Zeitraum</th><th>Stand</th><th /></tr></thead>
      <tbody>
        <tr v-for="item in items" :key="item.id">
          <td>{{ item.text }}</td><td>{{ item.level === 'WARNING' ? 'Warnung' : 'Info' }}</td><td>{{ target(item) }}</td>
          <td>{{ formatStamp(item.startAt) }} bis {{ formatStamp(item.endAt) }}</td>
          <td><span class="tag" :class="{ 'tag-good': state(item) === 'sichtbar' }">{{ state(item) }}</span></td>
          <td class="actions">
            <button class="btn btn-small" @click="open(item)">{{ admin.can('COMMUNICATION_ANNOUNCE') ? 'Bearbeiten' : 'Ansehen' }}</button>
            <ConfirmButton v-if="admin.can('COMMUNICATION_ANNOUNCE')" small title="Löschen" text="Diese Ankündigung löschen?" @confirm="remove(item.id)">Löschen</ConfirmButton>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
  <EmptyNote v-else icon="bell" title="Noch keine Ankündigungen">Eine Ankündigung steht als Leiste oben im Spiel, sofort oder in einem Zeitraum.</EmptyNote>

  <BaseDialog v-if="edited" :title="edited.id ? 'Ankündigung bearbeiten' : 'Neue Ankündigung'" :may-close="admin.mayLeave" @close="edited = undefined">
    <form class="form" @submit.prevent="save">
      <RightBox right="COMMUNICATION_ANNOUNCE">
      <label class="field">Text <textarea v-model="form.text" class="input" rows="3" maxlength="300" required /></label>
      <div class="fields">
        <label class="field">Art <select v-model="form.level" class="input"><option value="INFO">Info</option><option value="WARNING">Warnung</option></select></label>
        <label class="field">Beginn <input v-model="form.start" class="input" type="datetime-local" required /></label>
        <label class="field">Ende <input v-model="form.end" class="input" type="datetime-local" required /></label>
        <AudienceSelect v-model="audience" />
      </div>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Speichern</button></div>
      </RightBox>
    </form>
  </BaseDialog>
</template>
