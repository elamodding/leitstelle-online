<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { CATEGORY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket, TicketState } from '@/lib/types'
import { adminApi } from '../api'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import TicketDetail from './tickets/TicketDetail.vue'

const PAGE = 50
const REFRESH_MS = 20_000
const admin = useAdmin()
const tickets = ref<Ticket[]>()
const filter = reactive({ q: '', state: '' as TicketState | '', mine: false })
const page = ref(0)
let timer: ReturnType<typeof setInterval> | undefined
let latest = 0

async function load() {
  const wanted = ++latest
  const result = await admin.attempt(() => adminApi.tickets({ ...filter, state: filter.state || undefined, page: page.value }))
  if (result && wanted === latest) tickets.value = result
}
function search() {
  page.value = 0
  void load()
}
watch(() => [filter.state, filter.mine], search)
watch(page, load)
watch(() => admin.id, (id) => id || void load())
onMounted(() => {
  void load()
  timer = setInterval(() => document.hidden || admin.id || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <TicketDetail v-if="admin.id" :id="Number(admin.id)" :key="admin.id" />
  <section v-else class="page">
    <form class="page-head" @submit.prevent="search">
      <h1>Tickets</h1>
      <label class="check"><input v-model="filter.mine" type="checkbox" /> Nur meine</label>
      <select v-model="filter.state" class="input" aria-label="Status">
        <option value="">Alle offenen</option>
        <option v-for="(label, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ label }}</option>
      </select>
      <input v-model="filter.q" class="input" type="search" placeholder="Spieler, Betreff oder Nummer" aria-label="Tickets durchsuchen" />
      <button class="btn">Suchen</button>
    </form>
    <div class="scroll">
      <table class="table">
        <thead><tr><th class="num">Nr.</th><th>Betreff</th><th>Art</th><th>Spieler</th><th>Status</th><th>Zuständig</th><th>Zuletzt geändert</th></tr></thead>
        <tbody>
          <tr v-for="ticket in tickets" :key="ticket.id">
            <td class="num">{{ formatNumber(ticket.id) }}</td>
            <td><a :href="`/admin/tickets/${ticket.id}`" @click.exact.prevent="admin.go('tickets', ticket.id)">{{ ticket.subject }}</a></td>
            <td>{{ CATEGORY_LABEL[ticket.category] }}</td><td>{{ ticket.player }}</td>
            <td><span class="tag" :class="{ 'tag-bad': ticket.state === 'OPEN', 'tag-good': ticket.state === 'DONE' }">{{ TICKET_STATE_LABEL[ticket.state] }}</span></td>
            <td>{{ ticket.assignee ?? '–' }}</td><td>{{ formatStamp(ticket.updatedAt) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="tickets && !tickets.length" class="empty">Keine Tickets gefunden.</p>
    <div class="actions">
      <button class="btn" :disabled="page === 0" @click="page--">Zurück</button>
      <button class="btn" :disabled="(tickets?.length ?? 0) < PAGE" @click="page++">Weiter</button>
    </div>
  </section>
</template>
