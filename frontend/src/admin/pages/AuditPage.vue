<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { formatDate, formatClock } from '@/lib/format'
import { adminApi } from '../api'
import ChangeList from '../components/ChangeList.vue'
import { useAdmin } from '../store'
import type { AuditEntry } from '../types'

const PAGE = 50
const admin = useAdmin()
const entries = ref<AuditEntry[]>()
const more = ref(false)
const filter = reactive({ q: '', type: '' })
/** Zuletzt abgeschickter Filter, damit „Ältere laden“ nicht halb getippte Suchen mischt. */
let active = { q: '', type: '' }

async function load(append = false) {
  if (!append) active = { ...filter }
  const page = await admin.attempt(() =>
    adminApi.audit({ ...active, before: append ? entries.value?.at(-1)?.id : undefined }))
  if (!page) return
  entries.value = append ? [...(entries.value ?? []), ...page] : page
  more.value = page.length === PAGE
}
onMounted(load)
</script>

<template>
  <section class="page">
    <form class="page-head" @submit.prevent="load()">
      <h1>Audit-Log</h1>
      <input v-model="filter.q" class="input" type="search" placeholder="Name, Aktion oder Begründung" aria-label="Audit-Log durchsuchen" />
      <button class="btn">Suchen</button>
    </form>
    <div class="scroll">
      <table class="table">
        <thead><tr><th>Zeit</th><th>Wer</th><th>Aktion</th><th>Betrifft</th><th>Änderung</th><th>IP</th></tr></thead>
        <tbody>
          <tr v-for="entry in entries" :key="entry.id">
            <td class="time">{{ formatDate(entry.createdAt) }} {{ formatClock(entry.createdAt) }}</td>
            <td>{{ entry.adminName }}</td>
            <td>{{ entry.action }}</td>
            <td>{{ entry.targetName ?? entry.targetId ?? '–' }}</td>
            <td>
              <ChangeList :entry="entry" />
            </td>
            <td class="muted">{{ entry.ip }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="entries && !entries.length" class="empty">Keine Einträge gefunden.</p>
    <p v-if="more" class="empty"><button class="btn" @click="load(true)">Ältere laden</button></p>
  </section>
</template>

<style scoped>
.table td { vertical-align: top; }
.time { white-space: nowrap; }
</style>
