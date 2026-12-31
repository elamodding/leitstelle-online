<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import FileButton from '../../components/FileButton.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { VideoState } from '../../types'

const admin = useAdmin()
const state = ref<VideoState>()
const file = ref<File>()
const name = ref('')
/** Anteil, der schon oben ist, solange hochgeladen wird. */
const progress = ref<number>()
const megabytes = (bytes: number) => (bytes / 1_000_000).toLocaleString('de-DE', { maximumFractionDigits: 1 })
const tooBig = computed(() => file.value !== undefined && state.value !== undefined && file.value.size > state.value.maxBytes)

onMounted(async () => (state.value = await admin.attempt(adminApi.video)))

function pick(picked: File) {
  file.value = picked
  if (!name.value) name.value = picked.name.replace(/\.\w+$/, '').slice(0, 60)
}
async function send(video: File, partBytes: number) {
  const { id } = await adminApi.beginVideo(name.value.trim(), video.size)
  for (let at = 0; at < video.size; at += partBytes) {
    progress.value = at / video.size
    await adminApi.appendVideo(id, at, new File([video.slice(at, at + partBytes)], 'teil', { type: 'application/octet-stream' }))
  }
  return adminApi.finishVideo(id)
}
async function upload() {
  const video = file.value
  const size = state.value?.partBytes
  if (!video || !size || tooBig.value) return
  progress.value = 0
  const result = await admin.attempt(() => send(video, size))
  progress.value = undefined
  if (!result) return
  state.value = result
  name.value = ''
  file.value = undefined
  admin.notify('Das Video steht allen Spielern zur Verfügung')
}
async function remove() {
  state.value = await admin.attempt(adminApi.deleteVideo) ?? state.value
}
</script>

<template>
  <p class="muted">Spieler legen das Video als kleines Fenster über das Spiel, mit „Einstellungen“ → „Video“. Dort verschieben sie es und ändern die Größe. Es läuft in Endlosschleife. Abschalten kannst du das unter „System“ → „Funktionen“.</p>
  <section v-if="state?.video" class="box">
    <h2>{{ state.video.name }}</h2>
    <video :key="state.video.id" :src="`/api/v1/videos/${state.video.id}`" controls loop muted playsinline />
    <p class="muted">{{ megabytes(state.video.bytes) }} MB. So sehen es die Spieler, an den Rändern abgeschnitten auf 4:5.</p>
    <div v-if="admin.can('CONTENT_VIDEOS')" class="actions"><ConfirmButton title="Video löschen" text="Das Fenster verschwindet bei allen Spielern." @confirm="remove">Löschen</ConfirmButton></div>
  </section>
  <form v-if="state && admin.can('CONTENT_VIDEOS')" class="box" @submit.prevent="upload">
    <h2>{{ state.video ? 'Durch ein anderes ersetzen' : 'Video hochladen' }}</h2>
    <p class="muted">MP4 (H.264) oder WebM, höchstens {{ megabytes(state.maxBytes) }} MB, am besten im Hochformat 4:5, zum Beispiel 480 × 600 Pixel. Jeder Spieler, der es einblendet, lädt es einmal herunter. Nimm nur Videos, an denen du die Rechte hast.</p>
    <div class="fields">
      <div class="field">Datei <FileButton accept="video/mp4,video/webm" label="Video auswählen" :file="file" @pick="pick" /></div>
      <label class="field">Name <input v-model="name" class="input" maxlength="60" required /></label>
    </div>
    <p v-if="tooBig" class="error" role="alert">Das Video hat {{ megabytes(file!.size) }} MB und ist zu groß.</p>
    <progress v-if="progress !== undefined" :value="progress" aria-label="Fortschritt beim Hochladen" />
    <div class="actions"><button class="btn btn-primary" :disabled="progress !== undefined || !file || tooBig">{{ progress === undefined ? 'Hochladen' : `${Math.round(100 * progress)} %` }}</button></div>
  </form>
</template>

<style scoped>
video { width: 240px; max-width: 100%; aspect-ratio: 4 / 5; object-fit: cover; background: #000; border-radius: var(--radius); }
progress { width: 100%; accent-color: var(--accent); }
</style>
