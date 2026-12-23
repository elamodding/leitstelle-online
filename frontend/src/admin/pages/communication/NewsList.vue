<script setup lang="ts">
import { reactive, ref } from 'vue'
import type { Article } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import { useUnsaved } from '../../unsaved'

defineProps<{ items: Article[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
/** 0 = neuer Artikel. */
const editedId = ref<number>()
const form = reactive({ title: '', text: '', published: false })
const busy = ref(false)
const original = ref('')
useUnsaved(() => editedId.value !== undefined && form.title + form.text !== original.value)

function open(item?: Article) {
  form.title = item?.title ?? ''
  form.text = item?.text ?? ''
  form.published = !!item?.publishedAt
  original.value = form.title + form.text
  editedId.value = item?.id ?? 0
}
async function save(published: boolean) {
  const id = editedId.value
  if (id === undefined) return
  busy.value = true
  const done = await admin.run(published ? 'Neuigkeit veröffentlicht' : 'Entwurf gespeichert', () => adminApi.saveNews(id, { title: form.title, text: form.text, published }))
  busy.value = false
  if (!done) return
  editedId.value = undefined
  emit('changed')
}
async function remove(id: number) {
  if (await admin.run('Neuigkeit gelöscht', () => adminApi.deleteNews(id))) emit('changed')
}
</script>

<template>
  <form v-if="editedId !== undefined" class="box" @submit.prevent="save(true)">
    <label class="field">Überschrift <input v-model="form.title" class="input" maxlength="120" required /></label>
    <label class="field">Text, Absätze bleiben erhalten <textarea v-model="form.text" class="input" rows="14" maxlength="20000" required /></label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy">{{ form.published ? 'Änderung veröffentlichen' : 'Veröffentlichen' }}</button>
      <button type="button" class="btn" :disabled="busy || !form.title.trim() || !form.text.trim()" @click="save(false)">{{ form.published ? 'Zurückziehen und als Entwurf speichern' : 'Als Entwurf speichern' }}</button>
      <button type="button" class="btn" @click="admin.mayLeave() && (editedId = undefined)">Abbrechen</button>
    </div>
  </form>
  <template v-else>
    <div class="actions"><button class="btn btn-primary" @click="open()">Neuer Artikel</button><span class="muted">Spieler lesen Neuigkeiten unter „Hilfe“.</span></div>
    <article v-for="item in items" :key="item.id" class="box">
      <div class="page-head">
        <h2>{{ item.title }}</h2>
        <span class="tag" :class="{ 'tag-good': item.publishedAt }">{{ item.publishedAt ? `veröffentlicht ${formatStamp(item.publishedAt)}` : 'Entwurf' }}</span>
        <button class="btn btn-small" @click="open(item)">Bearbeiten</button>
        <ConfirmButton small title="Löschen" :text="`„${item.title}“ löschen?`" @confirm="remove(item.id)">Löschen</ConfirmButton>
      </div>
      <p class="text">{{ item.text.length > 300 ? `${item.text.slice(0, 300)} …` : item.text }}</p>
    </article>
    <p v-if="!items.length" class="empty">Noch keine Neuigkeiten.</p>
  </template>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
