<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { CATEGORY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket, TicketCategory, TicketState } from '@/lib/types'
import { adminApi } from '../api'
import PageTurner from '../components/PageTurner.vue'
import TicketTable from '../components/TicketTable.vue'
import { useTyping } from '../lists'
import { useAdmin } from '../store'
import TicketDetail from './tickets/TicketDetail.vue'

const PAGE = 50
const REFRESH_MS = 20_000
const admin = useAdmin()
const tickets = ref<Ticket[]>()
const filter = reactive({ q: '', state: '' as TicketState | '', category: '' as TicketCategory | '', mine: false, oldest: false })
const counts = ref<Partial<Record<TicketState, number>>>({})
const count = (state: TicketState) => formatNumber(counts.value[state] ?? 0)
const page = ref(0)
let timer: ReturnType<typeof setInterval> | undefined
let latest = 0

async function load() {
  const wanted = ++latest
  const [result, found] = await Promise.all([admin.attempt(() => adminApi.tickets({ ...filter, q: filter.q.trim(), state: filter.state || undefined, category: filter.category || undefined, page: page.value })),
    adminApi.ticketCounts().catch(() => undefined)])
  if (wanted !== latest) return
  if (result) tickets.value = result
  counts.value = found ?? counts.value
}
function search() {
  page.value = 0
  void load()
}
const now = useTyping(() => filter.q, search)
function turn(next: number) {
  page.value = next
  void load()
}
watch(() => [filter.state, filter.category, filter.mine, filter.oldest], search)
watch(() => admin.id, (id) => id || void load())
onMounted(() => {
  void load()
  timer = setInterval(() => document.hidden || admin.id || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <TicketDetail v-if="admin.id" :id="parseInt(admin.id)" :key="admin.id.split('/')[0]" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="now">
      <h1>Tickets</h1>
      <label class="check"><input v-model="filter.mine" type="checkbox" /> Nur meine</label>
      <select v-model="filter.state" class="input" aria-label="Status">
        <option value="">Alle offenen ({{ formatNumber((counts.OPEN ?? 0) + (counts.IN_PROGRESS ?? 0)) }})</option>
        <option v-for="(label, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ label }} ({{ count(key) }})</option>
      </select>
      <select v-model="filter.category" class="input" aria-label="Art">
        <option value="">Alle Arten</option>
        <option v-for="(label, key) in CATEGORY_LABEL" :key="key" :value="key">{{ label }}</option>
      </select>
      <select v-model="filter.oldest" class="input" aria-label="Reihenfolge"><option :value="false">Zuletzt geändert zuerst</option><option :value="true">Wartet am längsten zuerst</option></select>
      <input v-model="filter.q" class="input" type="search" placeholder="Spieler, Betreff oder Nummer" aria-label="Tickets durchsuchen" />
    </form>
    <TicketTable v-if="tickets?.length" :tickets="tickets" />
    <p v-if="tickets && !tickets.length" class="empty">Keine Tickets gefunden.</p>
    <PageTurner v-if="tickets" :page="page" :size="PAGE" :shown="tickets.length" @turn="turn" />
  </section>
</template>
