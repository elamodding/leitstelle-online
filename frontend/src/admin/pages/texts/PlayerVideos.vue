<script setup lang="ts">
import { onMounted, ref } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { formatNumber } from '@/lib/format'
import type { OwnVideos } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { VideoUsage } from '../../types'

/** Eigene Videos und YouTube-Links der Spieler. Ansehen kann das Team sie nicht, nur Namen und Größe. */
const admin = useAdmin()
const usage = ref<VideoUsage>()
const player = ref<{ userId: number; name: string }>()
const list = ref<OwnVideos>()
const megabytes = (bytes: number) => `${(bytes / 1_000_000).toLocaleString('de-DE', { maximumFractionDigits: 1 })} MB`

const load = async () => (usage.value = await admin.attempt(adminApi.videoUsage) ?? usage.value)
onMounted(load)
async function open(row: { userId: number; name: string }) {
  list.value = await admin.attempt(() => adminApi.videosOf(row.userId))
  if (list.value) player.value = row
}
async function removeOne(id: string) {
  const { userId } = player.value!
  list.value = await admin.attempt(() => adminApi.deleteVideoOf(userId, id)) ?? list.value
  await load()
}
async function removeAll(userId: number) {
  usage.value = await admin.attempt(() => adminApi.deleteVideosOf(userId)) ?? usage.value
}
</script>

<template>
  <section v-if="usage" class="box">
    <h2>Videos der Spieler</h2>
    <p class="muted">Jeder Spieler sieht nur seine eigenen. Belegt sind {{ megabytes(usage.bytes) }} von {{ megabytes(usage.maxBytes) }}, sie liegen in der Datenbank und in jedem Backup. Grenzen und Schalter findest du unter „System“ → „Spieleinstellungen“.</p>
    <div v-if="usage.players.length" class="scroll">
      <table class="table">
        <thead><tr><th>Spieler</th><th class="num">Dateien</th><th class="num">Speicher</th><th class="num">YouTube-Links</th><th /></tr></thead>
        <tbody>
          <tr v-for="row in usage.players" :key="row.userId">
            <td>{{ row.name }}</td><td class="num">{{ formatNumber(row.files) }}</td><td class="num">{{ megabytes(row.bytes) }}</td><td class="num">{{ formatNumber(row.links) }}</td>
            <td class="actions">
              <button class="btn btn-small" @click="open(row)">Ansehen</button>
              <ConfirmButton v-if="admin.can('CONTENT_VIDEOS')" small title="Alle Videos löschen" :text="`Alle hochgeladenen Videos und YouTube-Links von ${row.name} löschen?`" @confirm="removeAll(row.userId)">Alle löschen</ConfirmButton>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">Noch hat niemand ein eigenes Video.</p>
  </section>
  <BaseDialog v-if="player && list" :title="`Videos von ${player.name}`" @close="player = undefined">
    <div class="scroll list">
      <table v-if="list.videos.length" class="table">
        <thead><tr><th>Name</th><th>Art</th><th>Seit</th><th /></tr></thead>
        <tbody>
          <tr v-for="v in list.videos" :key="v.id">
            <td>{{ v.name }}</td>
            <td><a v-if="v.youtubeId" :href="`https://www.youtube.com/watch?v=${v.youtubeId}`" target="_blank" rel="noopener noreferrer">YouTube</a><template v-else>Datei, {{ megabytes(v.bytes) }}</template></td>
            <td>{{ formatStamp(v.createdAt) }}</td>
            <td class="actions"><ConfirmButton v-if="admin.can('CONTENT_VIDEOS')" small title="Löschen" :text="`„${v.name}“ löschen?`" @confirm="removeOne(v.id)">Löschen</ConfirmButton></td>
          </tr>
        </tbody>
      </table>
      <p v-else class="empty">Keine Videos mehr.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.list { padding: 14px; }
</style>
