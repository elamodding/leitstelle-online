<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import type { Communication } from '../types'
import AnnouncementList from './communication/AnnouncementList.vue'
import MessageForm from './communication/MessageForm.vue'
import NewsletterPanel from './communication/NewsletterPanel.vue'
import NewsList from './communication/NewsList.vue'

const TABS = [{ key: 'announcements', label: 'Ankündigungen' }, { key: 'news', label: 'Neuigkeiten' }, { key: 'messages', label: 'Nachrichten' }, { key: 'newsletter', label: 'Newsletter' }] as const
const admin = useAdmin()
const data = ref<Communication>()
const tab = ref<(typeof TABS)[number]['key']>('announcements')

async function load() {
  data.value = await admin.attempt(adminApi.communication) ?? data.value
}
onMounted(load)
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Kommunikation</h1></div>
    <nav class="tabbar" aria-label="Bereiche">
      <button v-for="item in TABS" :key="item.key" type="button" :aria-pressed="tab === item.key" @click="admin.mayLeave() && (tab = item.key)">{{ item.label }}</button>
    </nav>
    <template v-if="data">
      <AnnouncementList v-if="tab === 'announcements'" :items="data.announcements" @changed="load" />
      <NewsList v-else-if="tab === 'news'" :items="data.news" @changed="load" />
      <NewsletterPanel v-else-if="tab === 'newsletter'" />
      <template v-else>
        <MessageForm @sent="load" />
        <h2>Zuletzt gesendet</h2>
        <div v-if="data.messages.length" class="scroll">
          <table class="table">
            <thead><tr><th>Zeit</th><th>Von</th><th>Betreff</th><th class="num">Zugestellt</th></tr></thead>
            <tbody>
              <tr v-for="run in data.messages" :key="run.id">
                <td>{{ formatStamp(run.createdAt) }}</td><td>{{ run.createdBy ?? '–' }}</td><td>{{ run.request.title }}</td>
                <td class="num">{{ formatNumber(run.done) }} / {{ formatNumber(run.total) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty">Noch keine Nachrichten.</p>
      </template>
    </template>
  </section>
</template>
