<script setup lang="ts">
import { reactive, ref, useTemplateRef } from 'vue'
import FormattedText from '@/components/FormattedText.vue'
import FormatField from '@/components/FormatField.vue'
import { shrinkPicture } from '@/lib/tickets'
import type { Article } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import { useUnsaved } from '../../unsaved'

defineProps<{ items: Article[] }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
/** 0 = neuer Artikel. */
const editedId = ref<number>()
const form = reactive({ title: '', text: '', published: false, onSite: true, pinned: false })
/** Neues Bild, `null` = Bild entfernen, `undefined` = bleibt, wie es ist. */
const picture = ref<Blob | null>()
const preview = ref('')
const file = useTemplateRef('file')
const busy = ref(false)
const original = ref('')
const state = () => JSON.stringify([form.title, form.text, form.onSite, form.pinned])
useUnsaved(() => editedId.value !== undefined && (state() !== original.value || picture.value !== undefined))

function open(item?: Article) {
  form.title = item?.title ?? ''
  form.text = item?.text ?? ''
  form.published = !!item?.publishedAt
  form.onSite = item?.onSite ?? true
  form.pinned = item?.pinned ?? false
  original.value = state()
  picture.value = undefined
  preview.value = item?.imageAt ? adminApi.newsImage(item.id, item.imageAt) : ''
  editedId.value = item?.id ?? 0
}
async function choose() {
  const chosen = file.value?.files?.[0]
  if (!chosen) return
  const small = await admin.attempt(() => shrinkPicture(chosen))
  if (file.value) file.value.value = ''
  if (!small) return
  picture.value = small
  // Als Text eingebettet, denn Adressen auf den Speicher des Browsers verbietet die Seite.
  const reader = new FileReader()
  reader.onload = () => { preview.value = String(reader.result) }
  reader.readAsDataURL(small)
}
function dropPicture() {
  picture.value = null
  preview.value = ''
}
async function save(published: boolean) {
  const id = editedId.value
  if (id === undefined) return
  busy.value = true
  let drafted = false
  const done = await admin.run(published ? 'Neuigkeit veröffentlicht' : 'Entwurf gespeichert', async () => {
    const body = { title: form.title, text: form.text, onSite: form.onSite, pinned: form.pinned }
    // Wird ein Artikel zurückgezogen, darf das neue Bild nicht vorher öffentlich sein.
    if (id && !published) await adminApi.saveNews(id, { ...body, published })
    // Das Bild kommt vor der Veröffentlichung, sonst stünde der Artikel erst einmal ohne da. Ein ganz neuer braucht dafür eine Nummer.
    const saved = id || !picture.value ? id : (await adminApi.saveNews(0, { ...body, published: false })).id
    drafted = !id && !!saved
    if (saved) editedId.value = saved
    if (picture.value) await adminApi.saveNewsImage(saved, picture.value)
    else if (picture.value === null && saved) await adminApi.removeNewsImage(saved)
    picture.value = undefined
    if (published || !id) await adminApi.saveNews(saved, { ...body, published })
  })
  busy.value = false
  if (done) editedId.value = undefined
  // Auch wenn das Bild scheitert, ist der Entwurf schon da und gehört in die Liste.
  if (done || drafted) emit('changed')
}
async function remove(id: number) {
  if (await admin.run('Neuigkeit gelöscht', () => adminApi.deleteNews(id))) emit('changed')
}
</script>

<template>
  <form v-if="editedId !== undefined" class="box" @submit.prevent="save(true)">
    <RightBox right="COMMUNICATION_NEWS">
    <label class="field">Überschrift <input v-model="form.title" class="input" maxlength="120" required /></label>
    <FormatField v-model="form.text" label="Text" :rows="14" :maxlength="20000" />
    <div class="picture">
      <img v-if="preview" :src="preview" alt="Titelbild" />
      <div class="actions"><button type="button" class="btn" @click="file?.click()">{{ preview ? 'Anderes Bild' : 'Titelbild wählen' }}</button><button v-if="preview" type="button" class="btn" @click="dropPicture">Bild entfernen</button><span class="muted">Es steht auf der News-Website über dem Artikel, am besten im Querformat.</span></div>
      <input ref="file" type="file" accept="image/png,image/jpeg,image/webp" hidden @change="choose" />
    </div>
    <label class="check"><input v-model="form.onSite" type="checkbox" /> Auch auf der News-Website zeigen</label>
    <label class="check"><input v-model="form.pinned" type="checkbox" :disabled="!form.onSite" /> Dort oben anheften</label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !form.title.trim() || !form.text.trim()">{{ form.published ? 'Änderung veröffentlichen' : 'Veröffentlichen' }}</button>
      <button type="button" class="btn" :disabled="busy || !form.title.trim() || !form.text.trim()" @click="save(false)">{{ form.published ? 'Zurückziehen und als Entwurf speichern' : 'Als Entwurf speichern' }}</button>
    </div>
    </RightBox>
    <div class="actions"><button type="button" class="btn" @click="admin.mayLeave() && (editedId = undefined)">{{ admin.can('COMMUNICATION_NEWS') ? 'Abbrechen' : 'Zurück' }}</button></div>
  </form>
  <template v-else>
    <div class="actions"><button v-if="admin.can('COMMUNICATION_NEWS')" class="btn btn-primary" @click="open()">Neuer Artikel</button><span class="muted">Spieler lesen Neuigkeiten unter „Hilfe“.</span></div>
    <article v-for="item in items" :key="item.id" class="box">
      <div class="page-head">
        <h2>{{ item.title }}</h2>
        <span class="tag" :class="{ 'tag-good': item.publishedAt }">{{ item.publishedAt ? `veröffentlicht ${formatStamp(item.publishedAt)}` : 'Entwurf' }}</span>
        <span v-if="!item.onSite" class="tag">nur im Spiel</span><span v-else-if="item.pinned" class="tag">angeheftet</span>
        <button class="btn btn-small" @click="open(item)">{{ admin.can('COMMUNICATION_NEWS') ? 'Bearbeiten' : 'Ansehen' }}</button>
        <ConfirmButton v-if="admin.can('COMMUNICATION_NEWS')" small title="Löschen" :text="`„${item.title}“ löschen?`" @confirm="remove(item.id)">Löschen</ConfirmButton>
      </div>
      <FormattedText :text="item.text.length > 300 ? `${item.text.slice(0, 300)} …` : item.text" />
    </article>
    <EmptyNote v-if="!items.length" icon="mail" title="Noch keine Neuigkeiten" />
  </template>
</template>

<style scoped>
.picture { display: grid; gap: 8px; justify-items: start; }
.picture img { max-width: min(420px, 100%); max-height: 240px; border-radius: var(--radius); }
.page-head h2 { margin-right: auto; }
</style>
