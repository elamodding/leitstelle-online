<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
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
const now = ref(Date.now())
const clock = setInterval(() => { now.value = Date.now() }, 5000)
onBeforeUnmount(() => clearInterval(clock))
const answer = ref('')
const name = ref('')
const own = computed(() => thread.value?.ticket.userId === game.me?.id)
/** Das Ticket hat noch niemand vom Team übernommen, die KI spricht mit. */
const talking = computed(() => thread.value?.ai === true && thread.value.messages.some((m) => m.kind === 'AI'))
/** Eben hat ein Spieler geschrieben. Kommt nach einer Minute nichts, schreibt sie auch nicht mehr. */
const waiting = computed(() => {
  const last = thread.value?.messages.at(-1)
  return thread.value?.ai === true && last?.kind === 'PLAYER' && now.value - Date.parse(last.createdAt) < 60_000
})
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
  await load()
  if (!change || thread.value?.ticket.id !== change.id) return
  // Aus diesem Ticket wurde der Spieler gerade entfernt.
  if (tickets.value && !tickets.value.some((t) => t.id === change.id)) thread.value = undefined
  else await open(change.id)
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

async function invite() {
  const id = thread.value?.ticket.id
  if (id === undefined || !name.value.trim() || busy.value) return
  busy.value = true
  const result = await game.attempt(() => api.inviteToTicket(id, name.value.trim()))
  busy.value = false
  if (!result) return
  thread.value = result
  name.value = ''
}

/** Entfernt einen Spieler oder nimmt den eigenen Account heraus. */
async function remove(player: number) {
  const id = thread.value?.ticket.id
  if (id === undefined || busy.value) return
  busy.value = true
  const done = await game.attempt(async () => {
    await api.removeFromTicket(id, player)
    return true
  })
  busy.value = false
  if (!done) return
  if (player === game.me?.id) {
    thread.value = undefined
    await load()
  } else await open(id)
}
</script>

<template>
  <div v-if="thread" class="pane">
    <div class="row">
      <button class="btn btn-small" @click="thread = undefined">Zurück</button>
      <h3>{{ thread.ticket.subject }}</h3>
      <span class="muted">{{ TICKET_STATE_LABEL[thread.ticket.state] }}</span>
    </div>
    <section class="players">
      <p class="muted"><template v-if="!own">Ticket von {{ thread.ticket.player }}. </template>{{ thread.players.length ? 'Lesen mit und können antworten:' : 'Andere Spieler können hier mitlesen und antworten.' }}</p>
      <ul v-if="thread.players.length">
        <li v-for="player in thread.players" :key="player.id">{{ player.name }}
          <button v-if="own" class="btn btn-small" :aria-label="`${player.name} entfernen`" :disabled="busy" @click="remove(player.id)">Entfernen</button>
          <button v-else-if="player.id === game.me?.id" class="btn btn-small" :disabled="busy" @click="remove(player.id)">Ticket verlassen</button></li>
      </ul>
      <form v-if="own" class="row" @submit.prevent="invite">
        <input v-model="name" class="input" maxlength="50" placeholder="Name des Spielers" aria-label="Name des Spielers" />
        <button class="btn" :disabled="busy || !name.trim()">Hinzufügen</button>
      </form>
      <p v-if="own" class="muted small">Wer dazukommt, sieht den ganzen bisherigen Verlauf.</p>
    </section>
    <ol>
      <li v-for="message in thread.messages" :key="message.id" :class="{ team: message.kind === 'STAFF' || message.kind === 'AI' }">
        <p class="muted"><strong>{{ message.kind === 'STAFF' ? 'Team' : message.kind === 'AI' ? 'KI-Hilfe' : message.authorId === game.me?.id ? 'Du' : message.author }}</strong> · {{ formatDateTime(message.createdAt) }}</p>
        <p class="text">{{ message.text }}</p>
        <p v-if="message.kind === 'AI'" class="muted small">Antwort einer KI, sie kann sich irren.</p>
      </li>
    </ol>
    <p v-if="waiting" class="muted" role="status">Die KI-Hilfe schreibt gerade eine Antwort …</p>
    <p v-else-if="talking" class="muted small">Bis jemand vom Team übernimmt, antwortet die KI-Hilfe. <template v-if="own">Ist dein Problem gelöst, schreib das einfach, dann schließt sie das Ticket. </template>Lieber nur mit dem Team sprechen? Schreib auch das.</p>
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
    <p v-if="game.has('ticketAi')" class="muted small">Bis jemand vom Team übernimmt, antwortet eine KI, die das Spiel kennt. Dein Text geht dafür ohne deinen Namen an ihren Anbieter. Schreib bitte keine Passwörter und nichts Persönliches hinein.</p>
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
      <span v-if="ticket.userId !== game.me?.id" class="muted">von {{ ticket.player }}</span>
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
.players { display: grid; gap: 6px; padding: 10px 12px; border: 1px solid var(--line); border-radius: var(--radius); }
.players ul { display: flex; flex-wrap: wrap; gap: 6px; margin: 0; padding: 0; list-style: none; }
.players li { display: flex; align-items: center; gap: 8px; padding: 3px 4px 3px 10px; }
.players .input { flex: 1 1 160px; min-width: 0; }
.small { font-size: 12px; }
.team { background: var(--surface-3); }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
