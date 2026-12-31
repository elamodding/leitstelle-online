<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatDateTime } from '@/lib/format'
import { isFresh, lagData, lagTest, startLagTest, TEST_S } from '@/lib/lagTest'
import { automatic, nameOf, quality } from '@/lib/quality'
import { CATEGORY_LABEL, playerState, techData } from '@/lib/tickets'
import type { Ticket, TicketCategory, TicketImage, TicketThread } from '@/lib/types'
import PictureInput from './PictureInput.vue'
import PictureRow from './PictureRow.vue'
import UiIcon from './UiIcon.vue'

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
const IMAGES = '/api/v1/tickets/images'
const answerImages = ref<TicketImage[]>([])
const answerInput = ref<InstanceType<typeof PictureInput>>()
const formInput = ref<InstanceType<typeof PictureInput>>()
const upload = (image: Blob) => game.attempt(() => api.uploadTicketImage(image))
const name = ref('')
const own = computed(() => thread.value?.ticket.userId === game.me?.id)
/** Das Ticket hat noch niemand vom Team übernommen, die KI spricht mit. */
const talking = computed(() => thread.value?.ai === true && thread.value.messages.some((m) => m.kind === 'AI'))
/** Eben hat ein Spieler geschrieben. Kommt nach einer Minute nichts, schreibt sie auch nicht mehr. */
const waiting = computed(() => {
  const last = thread.value?.messages.at(-1)
  return thread.value?.ai === true && last?.kind === 'PLAYER' && now.value - Date.parse(last.createdAt) < 60_000
})
const form = reactive({ category: 'QUESTION' as TicketCategory, subject: '', text: '', steps: '', expected: '', images: [] as TicketImage[], withTech: true })
const tech = computed(() => ({
  ...techData(game.config?.version, `${nameOf(quality.value)}, ${automatic.value ? 'automatisch' : 'selbst gewählt'}`),
  ...(lagTest.report && {
    ...lagData(lagTest.report),
    Umfang: `${game.vehicles.size} Fahrzeuge, ${game.buildings.size} Wachen, ${game.missions.size} Einsätze, ${game.comrades.size} Fahrzeuge im Verbund`,
  }),
}))
/** Eine Messung geht mit jeder Art von Ticket mit und auch mit einer Antwort. Zu einem Ruckeln am Abend passt die vom Mittag nicht mehr. */
if (!isFresh(lagTest)) lagTest.report = undefined
const answerTech = ref(true)
/** Nach der Messung geht es gleich mit dem Ticket oder der Antwort weiter. */
const resumed = lagTest.reply
if (resumed) {
  Object.assign(lagTest, { reply: undefined, writing: false })
  void open(resumed.ticket).then(() => {
    if (thread.value?.ticket.id !== resumed.ticket) return
    answer.value = resumed.text
    answerImages.value = resumed.images
  })
} else if (lagTest.writing || lagTest.draft) {
  writing.value = true
  Object.assign(form, lagTest.draft, { category: 'BUG' })
  form.subject ||= 'Das Spiel ruckelt'
  Object.assign(lagTest, { writing: false, draft: undefined })
}
function measureFirst() {
  if (thread.value) lagTest.reply = { ticket: thread.value.ticket.id, text: answer.value, images: answerImages.value }
  else lagTest.draft = { ...form }
  game.dialog = null
  void startLagTest()
}
/** Bei Fehlern fragt das Formular genauer nach, im Ticket steht alles untereinander. */
const description = computed(() => form.category !== 'BUG' ? form.text.trim() : [form.text.trim(), form.steps.trim() && `So kam es dazu:\n${form.steps.trim()}`,
  form.expected.trim() && `Das hätte ich erwartet:\n${form.expected.trim()}`].filter(Boolean).join('\n\n'))
const stars = ref(0)
const opinion = ref('')
watch(() => thread.value?.ticket.id, () => {
  stars.value = thread.value?.ticket.rating ?? 0
  opinion.value = thread.value?.ticket.ratingText ?? ''
  answer.value = ''
  answerImages.value = []
})
/** Bei Fehlern immer, sonst nur mit einer Messung. */
const asksTech = computed(() => form.category === 'BUG' || !!lagTest.report)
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
  if (!complete.value || busy.value || formInput.value?.loading) return
  busy.value = true
  const result = await game.attempt(() => api.createTicket(form.category, form.subject.trim(), description.value, form.images.map((i) => i.id),
    asksTech.value && form.withTech ? tech.value : undefined))
  busy.value = false
  if (!result) return
  thread.value = result
  writing.value = false
  Object.assign(form, { subject: '', text: '', steps: '', expected: '', images: [] })
  Object.assign(lagTest, { report: undefined, shown: false })
  await load()
}

async function send() {
  const id = thread.value?.ticket.id
  if (id === undefined || !(answer.value.trim() || answerImages.value.length) || busy.value || answerInput.value?.loading) return
  busy.value = true
  const result = await game.attempt(() => api.answerTicket(id, answer.value.trim(), answerImages.value.map((i) => i.id),
    own.value && lagTest.report && answerTech.value ? tech.value : undefined))
  busy.value = false
  if (!result) return
  thread.value = result
  answer.value = ''
  answerImages.value = []
  if (own.value && answerTech.value) Object.assign(lagTest, { report: undefined, shown: false })
  await load()
}

/** Schließen, wieder öffnen und bewerten. */
async function change(action: (id: number) => Promise<TicketThread>) {
  const id = thread.value?.ticket.id
  if (id === undefined || busy.value) return
  busy.value = true
  const result = await game.attempt(() => action(id))
  busy.value = false
  if (!result) return
  thread.value = result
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
      <span class="state" :class="thread.ticket.state.toLowerCase()">{{ playerState(thread.ticket.state) }}</span>
      <button v-if="own && thread.ticket.state !== 'DONE'" class="btn btn-small" :disabled="busy" @click="change(api.closeTicket)">Ist erledigt</button>
      <button v-else-if="own" class="btn btn-small" :disabled="busy" @click="change(api.reopenTicket)">Wieder öffnen</button>
    </div>
    <p v-if="thread.ticket.state === 'WAITING'" class="notice">Das Team hat eine Frage an dich und wartet auf deine Antwort.<template v-if="thread.closes"> Ohne Antwort schließt sich das Ticket am {{ formatDateTime(thread.closes) }} von selbst.</template></p>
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
      <li v-for="message in thread.messages" :key="message.id" :class="{ team: message.kind === 'STAFF' || message.kind === 'AI', system: message.kind === 'SYSTEM' }">
        <p class="muted"><strong>{{ message.kind === 'STAFF' ? 'Team' : message.kind === 'SYSTEM' ? 'Hinweis' : message.kind === 'AI' ? 'KI-Hilfe' : message.authorId === game.me?.id ? 'Du' : message.author }}</strong> · {{ formatDateTime(message.createdAt) }}</p>
        <p v-if="message.text" class="text">{{ message.text }}</p>
        <PictureRow :images="message.images" :root="IMAGES" />
        <p v-if="message.kind === 'AI'" class="muted small">Antwort einer KI, sie kann sich irren.</p>
      </li>
    </ol>
    <p v-if="waiting" class="muted" role="status">Die KI-Hilfe schreibt gerade eine Antwort …</p>
    <p v-else-if="talking" class="muted small">Bis jemand vom Team übernimmt, antwortet die KI-Hilfe. <template v-if="own">Ist dein Problem gelöst, schreib das einfach, dann schließt sie das Ticket. </template>Lieber nur mit dem Team sprechen? Schreib auch das.</p>
    <details v-if="thread.tech" class="players">
      <summary>Mitgeschickte Angaben zum Gerät</summary>
      <dl><template v-for="(value, key) in thread.tech" :key="key"><dt>{{ key }}</dt><dd>{{ value }}</dd></template></dl>
    </details>
    <form v-if="own && thread.ticket.state === 'DONE' && game.has('ticketRating')" class="players" @submit.prevent="change((id) => api.rateTicket(id, stars, opinion.trim()))">
      <p>{{ thread.ticket.rating ? 'Danke für deine Bewertung! Ändern kannst du sie hier.' : 'Wie zufrieden bist du mit der Hilfe?' }}</p>
      <fieldset class="stars">
        <legend class="unseen">Bewertung</legend>
        <label v-for="n in 5" :key="n" :class="{ lit: n <= stars }"><input v-model="stars" class="unseen" type="radio" name="stars" :value="n" :aria-label="n === 1 ? '1 Stern' : `${n} Sterne`" /><UiIcon name="star" /></label>
      </fieldset>
      <template v-if="stars">
        <label>Möchtest du etwas dazu sagen? <textarea v-model="opinion" class="input" rows="2" maxlength="500" /></label>
        <button class="btn" :disabled="busy || (stars === thread.ticket.rating && opinion.trim() === (thread.ticket.ratingText ?? ''))">Bewertung abschicken</button>
      </template>
    </form>
    <form @submit.prevent="send">
      <label>Antwort <textarea v-model="answer" class="input" rows="3" maxlength="4000" @paste="answerInput?.paste($event)" /></label>
      <PictureInput ref="answerInput" v-model="answerImages" :max="game.limits.ticketImages" :root="IMAGES" :upload="upload" />
      <p v-if="thread.ticket.state === 'DONE'" class="muted">Das Ticket ist erledigt. Mit einer Antwort öffnest du es wieder.</p>
      <template v-if="own">
        <label v-if="lagTest.report" class="check"><input v-model="answerTech" type="checkbox" /> Messung und Angaben zu meinem Gerät mitschicken</label>
        <details v-if="lagTest.report && answerTech"><summary>Was wird mitgeschickt?</summary>
          <dl><template v-for="(value, key) in tech" :key="key"><dt>{{ key }}</dt><dd>{{ value }}</dd></template></dl>
        </details>
        <p v-if="!lagTest.report" class="muted small">Ruckelt das Spiel? <button type="button" class="btn btn-small" :disabled="!!answerInput?.loading" @click="measureFirst">{{ TEST_S }} Sekunden messen und mitschicken</button></p>
      </template>
      <button class="btn btn-primary" :disabled="busy || !!answerInput?.loading || !(answer.trim() || answerImages.length)">Antworten</button>
    </form>
  </div>

  <form v-else-if="writing" class="pane" @submit.prevent="create">
    <label>Worum geht es?
      <select v-model="form.category" class="input"><option v-for="(label, key) in CATEGORY_LABEL" :key="key" :value="key">{{ label }}</option></select>
    </label>
    <label>Betreff <input v-model="form.subject" class="input" maxlength="100" required /></label>
    <label>{{ form.category === 'BUG' ? 'Was ist passiert?' : 'Beschreibung' }} <textarea v-model="form.text" class="input" :rows="form.category === 'BUG' ? 4 : 6" :maxlength="form.category === 'BUG' ? 2000 : 4000" required @paste="formInput?.paste($event)" /></label>
    <template v-if="form.category === 'BUG'">
      <label>Was hast du vorher gemacht? <textarea v-model="form.steps" class="input" rows="3" maxlength="1200" placeholder="Zum Beispiel: Einsatz geöffnet, auf „Alarmieren“ gedrückt, …" /></label>
      <label>Was hättest du erwartet? <textarea v-model="form.expected" class="input" rows="2" maxlength="600" /></label>
    </template>
    <PictureInput ref="formInput" v-model="form.images" :max="game.limits.ticketImages" :root="IMAGES" :upload="upload" />
    <p v-if="form.category === 'BUG' && !lagTest.report" class="muted small">Ruckelt das Spiel? <button type="button" class="btn btn-small" :disabled="!!formInput?.loading" @click="measureFirst">Erst {{ TEST_S }} Sekunden messen</button></p>
    <div v-if="asksTech" class="players">
      <label class="check"><input v-model="form.withTech" type="checkbox" /> Angaben zu meinem Gerät mitschicken, damit das Team den Fehler schneller findet</label>
      <details v-if="form.withTech"><summary>Was wird mitgeschickt?</summary>
        <dl><template v-for="(value, key) in tech" :key="key"><dt>{{ key }}</dt><dd>{{ value }}</dd></template></dl>
      </details>
    </div>
    <p v-if="game.has('ticketAi')" class="muted small">Bis jemand vom Team übernimmt, antwortet eine KI, die das Spiel kennt. Dein Text geht dafür ohne deinen Namen an ihren Anbieter. Schreib bitte keine Passwörter und nichts Persönliches hinein.</p>
    <div class="row">
      <button class="btn btn-primary" :disabled="busy || !!formInput?.loading || !complete">Absenden</button>
      <button type="button" class="btn" @click="writing = false">Abbrechen</button>
    </div>
  </form>

  <div v-else class="pane">
    <button v-if="game.has('tickets')" class="btn btn-primary new" @click="writing = true">Neues Ticket schreiben</button>
    <p v-else class="muted">Neue Tickets sind derzeit nicht möglich. Offene Gespräche kannst du weiterführen.</p>
    <button v-for="ticket in tickets" :key="ticket.id" class="card" :class="{ unread: ticket.unread }" @click="open(ticket.id)">
      <strong>{{ ticket.subject }}</strong>
      <span v-if="ticket.userId !== game.me?.id" class="muted">von {{ ticket.player }}</span>
      <span class="muted">Nr. {{ ticket.id }} · {{ playerState(ticket.state) }} · {{ formatDateTime(ticket.updatedAt) }}<template v-if="ticket.unread"> · neue Antwort</template></span>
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
.system { background: none; border: 1px dashed var(--border); }
.state { padding: 1px 8px; border: 1px solid var(--border); border-radius: var(--radius); font-size: 12px; }
.state.waiting { border-color: var(--fms-3); }
.state.done { border-color: #2b8a3e; }
.notice { padding: 9px 12px; background: var(--surface-2); border-left: 3px solid var(--fms-3); border-radius: var(--radius); }
.check { display: flex; align-items: center; gap: 7px; }
summary { cursor: pointer; }
dl { display: grid; grid-template-columns: max-content minmax(0, 1fr); gap: 3px 12px; margin: 8px 0 0; font-size: 12px; }
dt { color: var(--text-muted); }
dd { margin: 0; overflow-wrap: anywhere; }
.stars { display: flex; gap: 2px; margin: 0; padding: 0; border: 0; }
.stars label { position: relative; display: block; padding: 4px; color: var(--text-muted); cursor: pointer; }
.stars label:focus-within { outline: 2px solid #fff; border-radius: var(--radius); }
.unseen { position: absolute; width: 1px; height: 1px; overflow: hidden; opacity: 0; }
.stars :deep(svg) { width: 26px; height: 26px; }
.stars .lit { color: #ffd43b; }
.stars .lit :deep(svg) { fill: currentColor; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
