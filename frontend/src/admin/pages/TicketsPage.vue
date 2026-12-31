<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { formatNumber } from '@/lib/format'
import { CATEGORY_LABEL, PRIORITY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket, TicketCategory, TicketPriority, TicketState } from '@/lib/types'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import PageTitle from '../components/PageTitle.vue'
import PageTurner from '../components/PageTurner.vue'
import TicketTable from '../components/TicketTable.vue'
import { useTyping } from '../lists'
import { useAdmin } from '../store'
import type { TicketCounts, TicketFilter, TicketOptions, TicketValues } from '../types'
import TemplatesDialog from './tickets/TemplatesDialog.vue'
import TicketDetail from './tickets/TicketDetail.vue'

const PAGE = 50
const REFRESH_MS = 20_000
const admin = useAdmin()
const tickets = ref<Ticket[]>()
const filter = reactive({ q: '', state: '' as TicketState | '', category: '' as TicketCategory | '', priority: '' as TicketPriority | '', label: '', assignee: '' as number | '', needsAnswer: false, order: 'PRIORITY' as TicketFilter['order'] })
const counts = ref<TicketCounts>()
const options = ref<TicketOptions>()
const count = (state: TicketState) => counts.value?.states[state] ?? 0
const open = computed(() => count('OPEN') + count('IN_PROGRESS') + count('WAITING'))
const page = ref(0)
const selected = ref<number[]>([])
const templates = ref(false)
const busy = ref(false)
let timer: ReturnType<typeof setInterval> | undefined
let latest = 0

async function load() {
  const wanted = ++latest
  const [result, found] = await Promise.all([admin.attempt(() => adminApi.tickets({ ...filter, q: filter.q.trim(), state: filter.state || undefined, category: filter.category || undefined,
    priority: filter.priority || undefined, assignee: filter.assignee === '' ? undefined : filter.assignee, needsAnswer: filter.needsAnswer || undefined, page: page.value })),
  adminApi.ticketCounts().catch(() => undefined)])
  if (wanted !== latest) return
  if (result) {
    tickets.value = result
    selected.value = selected.value.filter((id) => result.some((t) => t.id === id))
  }
  counts.value = found ?? counts.value
}
const loadOptions = async () => { options.value = await admin.attempt(adminApi.ticketOptions) ?? options.value }
function search() {
  page.value = 0
  selected.value = []
  void load()
}
const now = useTyping(() => filter.q, search)
function turn(next: number) {
  page.value = next
  selected.value = []
  void load()
}
watch(() => [filter.state, filter.category, filter.priority, filter.label, filter.assignee, filter.needsAnswer, filter.order], search)
watch(() => admin.id, (id) => {
  if (id) return
  void load()
  void loadOptions()
})
onMounted(() => {
  void load()
  void loadOptions()
  timer = setInterval(() => document.hidden || admin.id || void load(), REFRESH_MS)
})
onBeforeUnmount(() => clearInterval(timer))

/** Schnellauswahl über der Liste. Ein zweiter Klick hebt sie wieder auf. */
const me = computed(() => admin.session?.id)
const quick = computed(() => [
  { label: 'Team ist dran', count: counts.value?.load.needsAnswer, on: filter.needsAnswer, set: (on: boolean) => { filter.needsAnswer = on } },
  { label: 'Ohne Zuständigen', count: counts.value?.load.free, on: filter.assignee === 0, set: (on: boolean) => { filter.assignee = on ? 0 : '' } },
  { label: 'Meine', count: counts.value?.load.mine, on: filter.assignee === me.value, set: (on: boolean) => { filter.assignee = on ? me.value ?? '' : '' } },
  { label: 'Dringend', count: counts.value?.load.urgent, on: filter.priority === 'URGENT', set: (on: boolean) => { filter.priority = on ? 'URGENT' : '' } },
])

const label = ref('')
const parent = ref('')
async function bulk(values: Omit<TicketValues, 'labels' | 'related'> & { addLabel?: string }) {
  busy.value = true
  const result = await admin.attempt(() => adminApi.updateTickets(selected.value, values))
  busy.value = false
  if (!result) return
  admin.notify(result.changed === 1 ? '1 Ticket geändert' : `${result.changed} Tickets geändert`)
  label.value = ''
  parent.value = ''
  selected.value = []
  await Promise.all([load(), loadOptions()])
}
/** Auswahlfelder der Sammelaktionen springen danach auf ihre Beschriftung zurück. */
function pick(event: Event, change: (value: string) => Parameters<typeof bulk>[0]) {
  const select = event.target as HTMLSelectElement
  const value = select.value
  select.value = ''
  if (value) void bulk(change(value))
}
</script>

<template>
  <TicketDetail v-if="admin.id" :id="parseInt(admin.id)" :key="admin.id.split('/')[0]" />
  <section v-else class="page">
    <div class="page-head">
      <PageTitle />
      <button type="button" class="btn" @click="templates = true">Antwortvorlagen</button>
    </div>
    <div class="chips" role="group" aria-label="Schnellauswahl">
      <button v-for="item in quick" :key="item.label" type="button" class="btn btn-small" :aria-pressed="item.on" @click="item.set(!item.on)">{{ item.label }}<b v-if="item.count" class="count soft">{{ formatNumber(item.count) }}</b></button>
      <select v-model="filter.order" class="input order" aria-label="Reihenfolge"><option value="PRIORITY">Dringende zuerst</option><option value="NEWEST">Zuletzt geändert zuerst</option><option value="OLDEST">Wartet am längsten zuerst</option></select>
    </div>
    <form class="filters" @submit.prevent="now">
      <input v-model="filter.q" class="input" type="search" placeholder="Nummer, Betreff, Spieler oder Text" aria-label="Tickets durchsuchen" />
      <select v-model="filter.state" class="input" aria-label="Status">
          <option value="">Alle offenen ({{ formatNumber(open) }})</option>
          <option v-for="(name, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ name }} ({{ formatNumber(count(key)) }})</option>
        </select>
      <select v-model="filter.category" class="input" aria-label="Art"><option value="">Alle Arten</option><option v-for="(name, key) in CATEGORY_LABEL" :key="key" :value="key">{{ name }}</option></select>
      <select v-model="filter.priority" class="input" aria-label="Dringlichkeit"><option value="">Jede Dringlichkeit</option><option v-for="(name, key) in PRIORITY_LABEL" :key="key" :value="key">{{ name }}</option></select>
      <select v-model="filter.assignee" class="input" aria-label="Zuständig"><option value="">Alle Zuständigen</option><option :value="0">Niemand</option><option v-for="person in options?.staff" :key="person.id" :value="person.id">{{ person.name }}</option></select>
      <select v-model="filter.label" class="input" aria-label="Etikett"><option value="">Alle Etiketten</option><option v-for="name in options?.labels" :key="name">{{ name }}</option></select>
    </form>
    <div v-if="selected.length && admin.can('TICKETS_ANSWER')" class="box" role="region" aria-label="Ausgewählte Tickets ändern">
      <div class="actions">
        <strong>{{ selected.length === 1 ? '1 Ticket' : `${selected.length} Tickets` }} ausgewählt</strong>
        <select class="input" aria-label="Status setzen" :disabled="busy" @change="pick($event, (v) => ({ state: v as TicketState }))"><option value="">Status setzen</option><option v-for="(name, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ name }}</option></select>
        <select class="input" aria-label="Zuweisen" :disabled="busy" @change="pick($event, (v) => ({ assigneeId: Number(v) }))"><option value="">Zuweisen</option><option value="0">Niemand</option><option v-for="person in options?.staff" :key="person.id" :value="person.id">{{ person.name }}</option></select>
        <select class="input" aria-label="Dringlichkeit setzen" :disabled="busy" @change="pick($event, (v) => ({ priority: v as TicketPriority }))"><option value="">Dringlichkeit setzen</option><option v-for="(name, key) in PRIORITY_LABEL" :key="key" :value="key">{{ name }}</option></select>
        <button type="button" class="btn btn-small" @click="selected = []">Auswahl aufheben</button>
      </div>
      <div class="actions">
        <form class="actions" @submit.prevent="bulk({ addLabel: label })">
          <input v-model="label" class="input" list="ticket-labels" maxlength="30" placeholder="Etikett" aria-label="Etikett" />
          <button class="btn btn-small" :disabled="busy || !label.trim()">Etikett dazu</button>
        </form>
        <form class="actions" @submit.prevent="bulk({ parentId: Number(parent) })">
          <input v-model="parent" class="input" inputmode="numeric" pattern="[0-9]+" placeholder="Nummer des Sammeltickets" aria-label="Nummer des Sammeltickets" />
          <button class="btn btn-small" :disabled="busy || !/^[0-9]+$/.test(parent)">An Sammelticket hängen</button>
        </form>
      </div>
      <datalist id="ticket-labels"><option v-for="name in options?.labels" :key="name" :value="name" /></datalist>
    </div>
    <TicketTable v-if="tickets?.length && admin.can('TICKETS_ANSWER')" v-model:selected="selected" :tickets="tickets" />
    <TicketTable v-else-if="tickets?.length" :tickets="tickets" />
    <EmptyNote v-if="tickets && !tickets.length" icon="help" title="Keine Tickets gefunden" />
    <PageTurner v-if="tickets" :page="page" :size="PAGE" :shown="tickets.length" @turn="turn" />
    <TemplatesDialog v-if="templates && options" :templates="options.templates" @change="options.templates = $event" @close="templates = false" />
  </section>
</template>

<style scoped>
.order { width: auto; margin-left: auto; }
.box .actions .input { width: auto; }
</style>
