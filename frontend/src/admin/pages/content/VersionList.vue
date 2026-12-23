<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { formatDate, formatClock } from '@/lib/format'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'
import type { ContentData, ContentKind, ContentVersion } from '../../types'

const props = defineProps<{ kind: ContentKind; entry: string; revision: number; dirty: boolean }>()
const emit = defineEmits<{ load: [data: ContentData] }>()
const admin = useAdmin()
const game = useGame()
const versions = ref<ContentVersion[]>()

async function fetchVersions() {
  versions.value = await admin.attempt(() => adminApi.contentVersions(props.kind, props.entry))
}
onMounted(fetchVersions)
watch(() => props.revision, fetchVersions)

function use(version: ContentVersion) {
  emit('load', version.data)
  game.toast('Version ins Formular geladen. Speichere, um sie zu übernehmen.', 'success')
}
</script>

<template>
  <div class="box">
    <h2>Frühere Versionen</h2>
    <table v-if="versions?.length" class="table">
      <thead><tr><th>Abgelöst am</th><th>Von</th><th>Zustand damals</th><th>Aktion</th></tr></thead>
      <tbody>
        <tr v-for="version in versions" :key="version.id">
          <td>{{ formatDate(version.createdAt) }} {{ formatClock(version.createdAt) }}</td>
          <td>{{ version.adminName }}</td>
          <td>{{ version.active ? 'Aktiv' : 'Inaktiv' }}</td>
          <td>
            <ConfirmButton v-if="dirty" small title="Laden" text="Die ungespeicherten Änderungen werden ersetzt." @confirm="use(version)">Ins Formular laden</ConfirmButton>
            <button v-else type="button" class="btn btn-small" @click="use(version)">Ins Formular laden</button>
          </td>
        </tr>
      </tbody>
    </table>
    <p v-else class="empty">Noch keine früheren Versionen.</p>
  </div>
</template>
