<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { CATEGORY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { Ticket, TicketCategory, TicketThread } from '@/lib/types'

/** Tickets des Spielers: Liste, neues Ticket und Gespräch mit dem Team. */
const game = useGame()
const tickets = ref<Ticket[]>()
const thread = ref<TicketThread>()
const writing = ref(false)
const busy = ref(false)
const answer = ref('')
const form = reactive({ category: 'QUESTION' as TicketCategory, subject: '', text: '' })
const complete = computed(() => form.subject.trim() !== '' && form.text.trim() !== '')

async function load() {
  tickets.value = await game.attempt(api.tickets) ?? tickets.value
}
onMounted(load)

async function open(id: number) {
  thread.value = await game.attempt(() => api.ticket(id)) ?? thread.value
  await load()
}
watch(() => game.ticketChange, async (change) => {
  if (change && thread.value?.ticket.id === change.id) await open(change.id)
  else await load()
})

async function create() {
  if (!complete.value || busy.value) return
  busy.value = true
  const result = await game.attempt(() => api.createTicket(form.category, form.subject.trim(), form.text.trim()))
  busy.value = false
  if (!result) return
  thread.value = result
  writing.value = false
  form.subject = ''
  form.text = ''
  await load()
}

async function send() {
  const id = thread.value?.ticket.id
  if (id === undefined || !answer.value.trim() || busy.value) return
  busy.value = true
  const result = await game.attempt(() => api.answerTicket(id, answer.value.trim()))
  busy.value = false
  if (!result) return
  thread.value = result
  answer.value = ''
  await load()
}
</script>

<template>
  <div v-if="thread" class="pane">
    <div class="row">
      <button class="btn btn-small" @click="thread = undefined">Zurück</button>
      <h3>{{ thread.ticket.subject }}</h3>
      <span class="muted">{{ TICKET_STATE_LABEL[thread.ticket.state] }}</span>
    </div>
    <ol>
      <li v-for="message in thread.messages" :key="message.id" :class="{ team: message.kind === 'STAFF' }">
        <p class="muted"><strong>{{ message.kind === 'STAFF' ? 'Team' : 'Du' }}</strong> · {{ formatDateTime(message.createdAt) }}</p>
        <p class="text">{{ message.text }}</p>
      </li>
    </ol>
    <form @submit.prevent="send">
      <label>Antwort <textarea v-model="answer" class="input" rows="3" maxlength="4000" /></label>
      <p v-if="thread.ticket.state === 'DONE'" class="muted">Das Ticket ist erledigt. Mit einer Antwort öffnest du es wieder.</p>
      <button class="btn btn-primary" :disabled="busy || !answer.trim()">Antworten</button>
    </form>
  </div>

  <form v-else-if="writing" class="pane" @submit.prevent="create">
    <label>Worum geht es?
      <select v-model="form.category" class="input"><option v-for="(label, key) in CATEGORY_LABEL" :key="key" :value="key">{{ label }}</option></select>
    </label>
    <label>Betreff <input v-model="form.subject" class="input" maxlength="100" required /></label>
    <label>Beschreibung <textarea v-model="form.text" class="input" rows="6" maxlength="4000" required /></label>
    <div class="row">
      <button class="btn btn-primary" :disabled="busy || !complete">Absenden</button>
      <button type="button" class="btn" @click="writing = false">Abbrechen</button>
    </div>
  </form>

  <div v-else class="pane">
    <button v-if="game.has('tickets')" class="btn btn-primary new" @click="writing = true">Neues Ticket schreiben</button>
    <p v-else class="muted">Neue Tickets sind derzeit nicht möglich. Offene Gespräche kannst du weiterführen.</p>
    <button v-for="ticket in tickets" :key="ticket.id" class="card" :class="{ unread: ticket.unread }" @click="open(ticket.id)">
      <strong>{{ ticket.subject }}</strong>
      <span class="muted">{{ TICKET_STATE_LABEL[ticket.state] }} · {{ formatDateTime(ticket.updatedAt) }}<template v-if="ticket.unread"> · neue Antwort</template></span>
    </button>
    <p v-if="tickets && !tickets.length" class="muted">Du hast noch kein Ticket geschrieben.</p>
  </div>
</template>

<style scoped>
.pane { display: grid; gap: 10px; padding: 14px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.row h3 { margin-right: auto; font-size: 16px; overflow-wrap: anywhere; }
.new { justify-self: start; }
label { display: grid; gap: 5px; }
textarea { font: inherit; resize: vertical; }
form { display: grid; gap: 10px; }
form > .btn { justify-self: start; }
.card { display: grid; gap: 3px; width: 100%; padding: 9px 12px; text-align: left; background: var(--surface-2); border: 1px solid var(--line); border-left: 3px solid transparent; border-radius: var(--radius); }
.card:hover { background: var(--surface-3); }
.unread { border-left-color: var(--brand-red); }
ol { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
li { padding: 8px 12px; background: var(--surface-2); border-radius: var(--radius); }
.team { background: var(--surface-3); }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
