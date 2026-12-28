<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { confirmLeave } from '@/lib/leave'
import { api, ApiError, viewedPlayer } from '@/lib/api'
import type { OwnVideo, OwnVideos } from '@/lib/types'
import { allowYoutube, hideVideo, showVideo, videoPlace, youtubeAllowed, youtubeOf, type VideoSource } from '@/lib/videoWindow'
import BaseDialog from './BaseDialog.vue'

/** Auswahl für das Video-Fenster: Video des Teams, eigene Dateien und YouTube. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const own = ref<OwnVideos>()
const busy = ref(false)
const error = ref('')
const files = computed(() => own.value?.videos.filter((v) => !v.youtubeId) ?? [])
const links = computed(() => own.value?.videos.filter((v) => v.youtubeId) ?? [])
const mayUpload = computed(() => game.has('playerVideos') && !viewedPlayer)
const mayLink = computed(() => game.has('youtubeVideos') && !viewedPlayer)

async function run<T>(action: () => Promise<T>): Promise<T | undefined> {
  busy.value = true
  error.value = ''
  try {
    return await action()
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Das hat nicht geklappt.'
  } finally {
    busy.value = false
  }
}
onMounted(async () => {
  if (mayUpload.value || mayLink.value) own.value = await run(api.ownVideos)
})

const sourceOf = (v: OwnVideo): VideoSource => (v.youtubeId ? { kind: 'YOUTUBE', id: v.youtubeId, name: v.name, portrait: v.portrait } : { kind: 'FILE', id: v.id, name: v.name })
const runs = (from: VideoSource) => {
  const now = videoPlace.value.source
  return videoPlace.value.open && now.kind === from.kind && (now.kind === 'TEAM' || now.id === (from as typeof now).id)
}
function show(from: VideoSource) {
  showVideo(from)
  emit('close')
}
function toggle(from: VideoSource) {
  if (runs(from)) hideVideo()
  else show(from)
}

const file = ref<File>()
const name = ref('')
const rights = ref(false)
/** Anteil, der schon oben ist, solange hochgeladen wird. */
const progress = ref<number>()
const round = ref(0)
const megabytes = (bytes: number) => Math.max(0.1, bytes / 1_000_000).toLocaleString('de-DE', { maximumFractionDigits: 1 })
const tooBig = computed(() => (file.value?.size ?? 0) > game.limits.videoMegabytes * 1_000_000)
function pick(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
  if (file.value) name.value = file.value.name.replace(/\.\w+$/, '').slice(0, 60)
}
let closed = false
onBeforeUnmount(() => (closed = true))
async function send(video: File, part: number) {
  const { id } = await api.beginOwnVideo(name.value.trim(), video.size)
  for (let at = 0; at < video.size; at += part) {
    if (closed) throw new Error('abgebrochen')
    progress.value = at / video.size
    await api.appendOwnVideo(id, at, new File([video.slice(at, at + part)], 'teil', { type: 'application/octet-stream' }))
  }
  return api.finishOwnVideo(id)
}
async function upload() {
  const video = file.value
  const part = own.value?.partBytes
  if (!video || !part || tooBig.value) return
  progress.value = 0
  const result = await run(() => send(video, part))
  progress.value = undefined
  if (!result) return
  own.value = result
  file.value = undefined
  name.value = ''
  rights.value = false
  round.value++
}
const uploading = computed(() => progress.value !== undefined)
const mayClose = () => !uploading.value || confirmLeave('Das Video wird noch hochgeladen. Trotzdem schließen? Dann musst du von vorne anfangen.')

const link = ref('')
const linkName = ref('')
const found = computed(() => youtubeOf(link.value))
async function save() {
  const video = found.value
  if (!video) return
  const title = linkName.value.trim() || 'YouTube-Video'
  const result = await run(() => api.addYoutube(title, video.id, video.portrait))
  if (!result) return
  own.value = result
  link.value = ''
  linkName.value = ''
  show({ kind: 'YOUTUBE', id: video.id, name: title, portrait: video.portrait })
}

const removing = ref<string>()
async function remove(v: OwnVideo) {
  const result = await run(() => api.deleteOwnVideo(v.id))
  removing.value = undefined
  if (!result) return
  if (runs(sourceOf(v))) hideVideo()
  own.value = result
}
</script>

<template>
  <BaseDialog title="Video" :may-close="mayClose" @close="emit('close')">
    <div class="body">
      <p class="muted">Das Video liegt als kleines Fenster über dem Spiel und läuft in Endlosschleife. Du verschiebst es mit der Maus oder dem Finger und änderst die Größe an der Ecke unten rechts. Andere Spieler sehen es nicht. Das Team sieht, wie deine Videos heißen und wie groß sie sind, dazu deine YouTube-Links.</p>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <section v-if="game.world.video">
        <h3>Vom Team</h3>
        <ul><li><span class="name">Video des Teams</span><button class="btn btn-small" :class="{ 'btn-primary': !runs({ kind: 'TEAM' }) }" @click="toggle({ kind: 'TEAM' })">{{ runs({ kind: 'TEAM' }) ? 'Ausblenden' : 'Zeigen' }}</button></li></ul>
      </section>

      <section v-for="part in [{ key: 'file', shown: mayUpload, title: 'Eigene Videos', list: files, max: game.limits.videoFiles }, { key: 'link', shown: mayLink, title: 'YouTube', list: links, max: game.limits.videoLinks }]" v-show="part.shown" :key="part.key">
        <h3>{{ part.title }} <small v-if="own" class="muted">{{ part.list.length }} von {{ part.max }}</small></h3>
        <ul v-if="part.list.length">
          <li v-for="v in part.list" :key="v.id">
            <span class="name">{{ v.name }} <small v-if="!v.youtubeId" class="muted">{{ megabytes(v.bytes) }} MB</small></span>
            <template v-if="removing === v.id">
              <button class="btn btn-small btn-primary" :disabled="busy" @click="remove(v)">Wirklich löschen</button>
              <button class="btn btn-small" @click="removing = undefined">Abbrechen</button>
            </template>
            <template v-else>
              <button class="btn btn-small" :class="{ 'btn-primary': !runs(sourceOf(v)) }" @click="toggle(sourceOf(v))">{{ runs(sourceOf(v)) ? 'Ausblenden' : 'Zeigen' }}</button>
              <button class="btn btn-small btn-quiet" @click="removing = v.id">Löschen</button>
            </template>
          </li>
        </ul>
        <form v-if="part.key === 'file' && own && files.length < part.max" @submit.prevent="upload">
          <label class="field">Datei, MP4 (H.264) oder WebM, höchstens {{ game.limits.videoMegabytes }} MB <input :key="round" class="input" type="file" accept="video/mp4,video/webm" required :disabled="uploading" @change="pick" /></label>
          <template v-if="file">
            <p v-if="tooBig" class="error" role="alert">Das Video hat {{ megabytes(file.size) }} MB und ist zu groß.</p>
            <template v-else>
              <label class="field">Name <input v-model="name" class="input" maxlength="60" required :disabled="uploading" /></label>
              <label class="check"><input v-model="rights" type="checkbox" required :disabled="uploading" /> Ich darf dieses Video verwenden.</label>
              <progress v-if="uploading" :value="progress" aria-label="Fortschritt beim Hochladen" />
              <button class="btn btn-primary" :disabled="busy || !rights || !name.trim()">{{ uploading ? `${Math.round(100 * progress!)} %` : 'Hochladen' }}</button>
            </template>
          </template>
        </form>
        <p v-else-if="part.key === 'file' && own" class="muted">Lösche zuerst ein Video, um ein anderes hochzuladen.</p>
        <form v-if="part.key === 'link'" @submit.prevent="save">
          <label class="field">Link zum Video <input v-model="link" class="input" maxlength="300" placeholder="https://www.youtube.com/watch?v=…" /></label>
          <p v-if="link.trim() && !found" class="error" role="alert">Das ist kein Link zu einem YouTube-Video. Kopiere ihn bei YouTube mit „Teilen“ → „Link kopieren“.</p>
          <template v-if="found">
            <label class="field">Name, frei wählbar <input v-model="linkName" class="input" maxlength="60" placeholder="YouTube-Video" /></label>
            <button class="btn btn-primary" :disabled="busy">Speichern und zeigen</button>
          </template>
          <p class="muted">Abgespielt wird es von YouTube selbst, mit Werbung und Steuerung von dort. Manche Videos sind auf anderen Seiten gesperrt.</p>
          <p v-if="youtubeAllowed" class="muted">Du hast erlaubt, dass dieses Gerät Videos von YouTube lädt. <button type="button" class="btn btn-small" @click="allowYoutube(false)">Erlaubnis zurücknehmen</button></p>
        </form>
      </section>
    </div>
  </BaseDialog>
</template>

<style scoped>
.body { display: grid; gap: 16px; padding: 14px; }
.body p { margin: 0; }
section { display: grid; gap: 8px; }
h3 { font-size: 17px; }
ul { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 8px 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.name { flex: 1; min-width: 140px; overflow-wrap: anywhere; font-weight: 600; }
form { display: grid; gap: 8px; }
form .btn { justify-self: start; }
.check { display: flex; align-items: center; gap: 8px; }
.error { color: #ff8787; }
progress { width: 100%; accent-color: var(--accent); }
</style>
