<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { uploadedIcon } from '@/lib/icons'
import { adminApi } from '../../api'
import FileButton from '../../components/FileButton.vue'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { Icon } from '../../types'

const MAX_BYTES = 1_000_000
const admin = useAdmin()
const icons = ref<Icon[]>()
const name = ref('')
const file = ref<File>()
const busy = ref(false)

onMounted(async () => (icons.value = await admin.attempt(adminApi.icons)))

function pick(picked: File) {
  file.value = picked
  if (!name.value) name.value = picked.name.replace(/\.\w+$/, '').slice(0, 60)
}
async function upload() {
  const image = file.value
  if (!image) return
  if (image.size > MAX_BYTES) {
    admin.notify('Das Bild ist größer als 1 MB.', 'error')
    return
  }
  busy.value = true
  const result = await admin.attempt(() => adminApi.uploadIcon(name.value.trim(), image))
  busy.value = false
  if (!result) return
  icons.value = result
  name.value = ''
  file.value = undefined
  admin.notify('Symbol hochgeladen')
}
async function remove(icon: Icon) {
  icons.value = await admin.attempt(() => adminApi.deleteIcon(icon.id)) ?? icons.value
}
</script>

<template>
  <form v-if="admin.can('CONTENT_TEXTS')" class="box" @submit.prevent="upload">
    <h2>Symbol hochladen</h2>
    <p class="muted">PNG oder JPEG, höchstens 1 MB. Das Spiel verkleinert das Bild auf 96 × 96 Pixel. Lade nur Bilder hoch, an denen du die Rechte hast.</p>
    <div class="fields">
      <div class="field">Datei <FileButton accept="image/png,image/jpeg" label="Bild auswählen" :file="file" @pick="pick" /></div>
      <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
    </div>
    <div class="actions"><button class="btn btn-primary" :disabled="busy || !file">Hochladen</button></div>
  </form>
  <ul v-if="icons?.length">
    <li v-for="icon in icons" :key="icon.id" class="box">
      <img :src="uploadedIcon(icon.ref)" alt="" width="48" height="48" />
      <strong>{{ icon.name }}</strong>
      <span class="muted">{{ icon.used ? `${icon.used}-mal verwendet` : 'nicht verwendet' }}</span>
      <ConfirmButton v-if="admin.can('CONTENT_TEXTS')" small title="Löschen" :text="`„${icon.name}“ löschen?`" :disabled="icon.used > 0" @confirm="remove(icon)">Löschen</ConfirmButton>
    </li>
  </ul>
  <EmptyNote v-else-if="icons" icon="palette" title="Noch keine eigenen Symbole" />
  <p class="muted">Zugewiesen werden Symbole unter „Inhalte“ bei Fahrzeug- und Gebäudetypen.</p>
</template>

<style scoped>
ul { display: grid; gap: 10px; margin: 0; padding: 0; list-style: none; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); }
li { justify-items: center; text-align: center; }
img { object-fit: contain; }
</style>
