<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import { useAdmin } from '../store'
import type { Deployment } from '../types'

const REFRESH_MS = 5000
const STATE = { PLANNED: 'geplant', STARTED: 'gestartet', CANCELLED: 'abgesagt', FAILED: 'fehlgeschlagen' }
const AUDIENCE = { PLAYER: 'Spieler', PLAYERS: 'ausgewählte Spieler', ALLIANCE: 'Verbund', REGION: 'Region', ALL: 'alle Spieler', GLOBAL: 'alle Spieler gemeinsam' }

const admin = useAdmin()
const list = ref<Deployment[]>()
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  list.value = await admin.attempt(adminApi.deployments) ?? list.value
}
onMounted(() => {
  void load()
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))

async function cancel(id: number) {
  await admin.run('Einsatz abgesagt', () => adminApi.cancelDeployment(id))
  await load()
}
</script>

<template>
  <div class="list">
    <article v-for="item in list" :key="item.id">
      <header>
        <strong>{{ item.title }}</strong>
        <span class="tag" :class="{ 'tag-bad': item.state === 'FAILED', 'tag-good': item.state === 'STARTED' }">{{ STATE[item.state] }}</span>
      </header>
      <p class="muted">{{ formatDateTime(item.runAt) }}, {{ item.createdBy ?? 'gelöschtes Konto' }}, an {{ AUDIENCE[item.request.audience] }}{{ item.target ? ` ${item.target}` : item.request.audienceIds ? ` (${item.request.audienceIds.length})` : '' }}</p>
      <p v-if="item.items">{{ item.done }} von {{ item.items }} erzeugt<template v-if="item.failed">, {{ item.failed }} ohne Ergebnis</template></p>
      <p v-if="item.error" class="amount-out">{{ item.error }}</p>
      <ConfirmButton v-if="item.state === 'PLANNED' && admin.can('LIVE_CREATE')" small title="Absagen" text="Diesen geplanten Einsatz absagen?" @confirm="cancel(item.id)">Absagen</ConfirmButton>
    </article>
    <p v-if="list && !list.length" class="empty">Noch keine Einsätze erstellt.</p>
  </div>
</template>

<style scoped>
article { display: grid; gap: 3px; justify-items: start; padding: 10px 14px; border-bottom: 1px solid var(--line); }
header { display: flex; justify-content: space-between; gap: 8px; width: 100%; }
</style>
