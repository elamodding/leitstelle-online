<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { CATEGORY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { TicketState, TicketThread } from '@/lib/types'
import { adminApi } from '../../api'
import { formatRelative } from '@/lib/format'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { TicketOptions } from '../../types'
import { useUnsaved } from '../../unsaved'

const props = defineProps<{ id: number }>()
const REFRESH_MS = 20_000
const admin = useAdmin()
const thread = ref<TicketThread>()
const options = ref<TicketOptions>({ staff: [], answers: [] })
const text = ref('')
const note = ref(false)
const player = ref('')
const busy = ref(false)
useUnsaved(() => !!text.value.trim())
/** Zählt eigene Änderungen, damit eine ältere Antwort sie nicht überdeckt. */
let changes = 0
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  const before = changes
  const result = await admin.attempt(() => adminApi.ticket(props.id))
  if (result && before === changes && !busy.value) thread.value = result
}
onMounted(async () => {
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
  await load()
  if (thread.value) admin.visit('tickets', props.id, thread.value.ticket.subject, `Ticket Nr. ${props.id}`)
  options.value = await admin.attempt(adminApi.ticketOptions) ?? options.value
})
onBeforeUnmount(() => clearInterval(timer))

async function change(action: () => Promise<TicketThread>): Promise<boolean> {
  changes++
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (result) thread.value = result
  return !!result
}
const update = (values: { state?: TicketState; assigneeId?: number }) => change(() => adminApi.updateTicket(props.id, values))
async function send() {
  if (!text.value.trim()) return
  if (await change(() => adminApi.answerTicket(props.id, text.value.trim(), note.value))) text.value = ''
}
async function invite() {
  if (player.value.trim() && await change(() => adminApi.inviteToTicket(props.id, player.value.trim()))) player.value = ''
}
function insert(event: Event) {
  const select = event.target as HTMLSelectElement
  text.value = [text.value.trim(), select.value].filter(Boolean).join('\n\n')
  select.value = ''
}
const AUTHOR = { PLAYER: 'Spieler', STAFF: 'Antwort', NOTE: 'Interne Notiz', AI: 'KI-Hilfe' }
</script>

<template>
  <section class="page">
    <div class="page-head">
      <button type="button" class="btn" @click="admin.go('tickets')">Zurück zur Liste</button>
      <h1>{{ thread ? thread.ticket.subject : `Ticket Nr. ${id}` }}</h1>
      <template v-if="thread">
        <span class="tag" :class="{ 'tag-bad': thread.ticket.state === 'OPEN', 'tag-good': thread.ticket.state === 'DONE' }">{{ TICKET_STATE_LABEL[thread.ticket.state] }}</span>
        <button v-if="admin.session && thread.ticket.assigneeId !== admin.session.id && thread.ticket.state !== 'DONE'" type="button" class="btn" :disabled="busy" @click="update({ state: 'IN_PROGRESS', assigneeId: admin.session.id })">Übernehmen</button>
        <button v-if="thread.ticket.state !== 'DONE'" type="button" class="btn" :disabled="busy" @click="update({ state: 'DONE' })">Erledigt</button>
        <span class="muted">zuletzt geändert {{ formatRelative(thread.ticket.updatedAt, Date.now()) }}</span>
      </template>
    </div>
    <template v-if="thread">
      <div class="box">
        <p class="muted">Nr. {{ id }} · {{ CATEGORY_LABEL[thread.ticket.category] }} · von {{ thread.ticket.player }} am {{ formatStamp(thread.ticket.createdAt) }}
          <button v-if="admin.can('PLAYERS_VIEW')" class="btn btn-small" @click="admin.go('spieler', thread.ticket.userId)">Profil</button></p>
        <div class="fields">
          <label class="field">Status
            <select class="input" :value="thread.ticket.state" :disabled="busy" @change="update({ state: ($event.target as HTMLSelectElement).value as TicketState })">
              <option v-for="(label, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ label }}</option>
            </select>
          </label>
          <label class="field">Zuständig
            <select class="input" :value="thread.ticket.assigneeId ?? ''" :disabled="busy" @change="update({ assigneeId: Number(($event.target as HTMLSelectElement).value) })">
              <option value="">Niemand</option>
              <option v-for="person in options.staff" :key="person.id" :value="person.id">{{ person.name }}</option>
            </select>
          </label>
        </div>
        <form class="actions" @submit.prevent="invite">
          <label class="field">Weiteren Spieler hinzufügen <input v-model="player" class="input" maxlength="50" placeholder="Name" /></label>
          <button class="btn" :disabled="busy || !player.trim()">Hinzufügen</button>
        </form>
        <p class="muted">Er liest den ganzen Verlauf ohne interne Notizen und kann antworten.</p>
        <p v-for="p in thread.players" :key="p.id">{{ p.name }} <button type="button" class="btn btn-small" :disabled="busy" @click="change(() => adminApi.removeFromTicket(id, p.id))">Entfernen</button></p>
      </div>
      <article v-for="message in thread.messages" :key="message.id" class="box" :class="message.kind.toLowerCase()">
        <p class="muted"><strong>{{ message.author }}</strong> · {{ AUTHOR[message.kind] }} · {{ formatStamp(message.createdAt) }}</p>
        <p class="text">{{ message.text }}</p>
      </article>
      <form class="box" @submit.prevent="send">
        <label v-if="options.answers.length" class="field">Antwortvorlage einfügen
          <select class="input" @change="insert"><option value="">Bitte wählen</option><option v-for="answer in options.answers" :key="answer" :value="answer">{{ answer.length > 90 ? `${answer.slice(0, 90)} …` : answer }}</option></select>
        </label>
        <label class="field">{{ note ? 'Interne Notiz' : 'Antwort an den Spieler' }} <textarea v-model="text" class="input" rows="5" maxlength="4000" required /></label>
        <div class="actions">
          <button class="btn btn-primary" :disabled="busy || !text.trim()">{{ note ? 'Notiz speichern' : 'Antworten' }}</button>
          <label class="check"><input v-model="note" type="checkbox" /> Interne Notiz, für den Spieler unsichtbar</label>
        </div>
      </form>
    </template>
  </section>
</template>

<style scoped>
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
.staff { border-left: 3px solid var(--text-muted); }
.note { background: #3d3212; border-left: 3px solid var(--fms-3); }
</style>
