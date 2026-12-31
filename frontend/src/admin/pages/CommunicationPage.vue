<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import { formatStamp } from '../dates'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { Communication } from '../types'
import AnnouncementList from './communication/AnnouncementList.vue'
import ForumPanel from './communication/ForumPanel.vue'
import WikiPanel from './communication/WikiPanel.vue'
import MessageForm from './communication/MessageForm.vue'
import NewsletterPanel from './communication/NewsletterPanel.vue'
import NewsList from './communication/NewsList.vue'
import NewsSitePanel from './communication/NewsSitePanel.vue'
import PopupList from './communication/PopupList.vue'

const admin = useAdmin()
const data = ref<Communication>()
const { tabs, tab, open } = useTab('kommunikation')

async function load() {
  data.value = await admin.attempt(adminApi.communication) ?? data.value
}
onMounted(load)
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" @open="open($event as typeof tab)" />
    <ForumPanel v-if="tab === 'forum'" />
    <WikiPanel v-else-if="tab === 'wiki'" />
    <template v-else-if="data">
      <NewsSitePanel v-if="tab === 'neuigkeiten'" />
      <AnnouncementList v-if="tab === 'ankuendigungen'" :items="data.announcements" @changed="load" />
      <PopupList v-else-if="tab === 'popups'" :items="data.popups" @changed="load" />
      <NewsList v-else-if="tab === 'neuigkeiten'" :items="data.news" @changed="load" />
      <NewsletterPanel v-else-if="tab === 'newsletter'" />
      <template v-else>
        <MessageForm v-if="admin.can('COMMUNICATION_MESSAGES')" @sent="load" />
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
        <EmptyNote v-else icon="mail" title="Noch nichts gesendet">Hier steht danach jede Nachricht mit der Zahl der Empfänger.</EmptyNote>
      </template>
    </template>
  </section>
</template>
