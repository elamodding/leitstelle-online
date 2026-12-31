<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import PictureInput from '@/components/PictureInput.vue'
import PictureRow from '@/components/PictureRow.vue'
import UiIcon from '@/components/UiIcon.vue'
import { formatRelative } from '@/lib/format'
import { CATEGORY_LABEL, fillTemplate, PRIORITY_LABEL, TICKET_STATE_LABEL } from '@/lib/tickets'
import type { TicketImage, TicketPriority, TicketState, TicketThread } from '@/lib/types'
import { adminApi } from '../../api'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { TicketOptions, TicketPresence, TicketValues } from '../../types'
import { useUnsaved } from '../../unsaved'
import PageTitle from '../../components/PageTitle.vue'
import RightBox from '../../components/RightBox.vue'

const props = defineProps<{ id: number }>()
const IMAGES = '/api/v1/admin/tickets/images'
/** So oft meldet sich die Seite und erfährt, wer noch hier ist und ob sich etwas geändert hat. */
const PRESENCE_MS = 8000
const TYPING_MS = 12_000
const admin = useAdmin()
const thread = ref<TicketThread>()
const options = ref<TicketOptions>({ staff: [], templates: [], labels: [], images: 0 })
const text = ref('')
const images = ref<TicketImage[]>([])
const input = ref<InstanceType<typeof PictureInput>>()
const note = ref(false)
const related = ref(false)
const player = ref('')
const label = ref('')
const parent = ref('')
const busy = ref(false)
const others = ref<TicketPresence['others']>([])
useUnsaved(() => !!text.value.trim() || images.value.length > 0)
/** Zählt eigene Änderungen, damit eine ältere Antwort sie nicht überdeckt. */
let changes = 0
let typedAt = 0
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  const before = changes
  const result = await admin.attempt(() => adminApi.ticket(props.id))
  if (result && before === changes && !busy.value) thread.value = result
}
async function present() {
  if (document.hidden || !thread.value) return
  const result = await adminApi.ticketPresence(props.id, Date.now() - typedAt < TYPING_MS).catch(() => undefined)
  if (!result) return
  others.value = result.others
  if (result.updatedAt !== thread.value?.ticket.updatedAt && !busy.value) await load()
}
onMounted(async () => {
  timer = setInterval(present, PRESENCE_MS)
  await load()
  if (thread.value) admin.visit('tickets', props.id, thread.value.ticket.subject, `Ticket Nr. ${props.id}`)
  void present()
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
const update = (values: TicketValues) => change(() => adminApi.updateTicket(props.id, values))
const ready = computed(() => !input.value?.loading && (!!text.value.trim() || images.value.length > 0))
async function send(then?: TicketState) {
  if (!ready.value || busy.value) return
  const message = { text: text.value.trim(), note: note.value, images: images.value.map((i) => i.id), then: note.value ? undefined : then, related: related.value && !note.value }
  if (!await change(() => adminApi.answerTicket(props.id, message))) return
  text.value = ''
  images.value = []
  related.value = false
  typedAt = 0
}
const upload = (image: Blob) => admin.attempt(() => adminApi.uploadTicketImage(image))
async function invite() {
  if (player.value.trim() && await change(() => adminApi.inviteToTicket(props.id, player.value.trim()))) player.value = ''
}
async function addLabel() {
  const name = label.value.trim()
  if (name && await update({ addLabel: name })) label.value = ''
}
async function collect() {
  if (/^[0-9]+$/.test(parent.value) && await update({ parentId: Number(parent.value) })) parent.value = ''
}
/** Vorlagen zur Art des Tickets stehen vorn. */
const templates = computed(() => {
  const category = thread.value?.ticket.category
  return [...options.value.templates].sort((a, b) => Number(b.category === category) - Number(a.category === category))
})
function insert(event: Event) {
  const select = event.target as HTMLSelectElement
  const template = options.value.templates.find((t) => t.id === Number(select.value))
  select.value = ''
  if (template && thread.value) text.value = [text.value.trim(), fillTemplate(template.text, thread.value.ticket)].filter(Boolean).join('\n\n')
}
const openRelated = computed(() => thread.value?.related?.filter((t) => t.state !== 'DONE') ?? [])
const AUTHOR = { PLAYER: 'Spieler', STAFF: 'Antwort', NOTE: 'Interne Notiz', AI: 'KI-Hilfe', SYSTEM: 'Automatisch' }
</script>

<template>
  <section class="page">
    <div class="page-head">
      
      <PageTitle :title="thread ? thread.ticket.subject : `Ticket Nr. ${id}`" />
      <template v-if="thread">
        <span class="tag" :class="{ 'tag-bad': thread.ticket.state === 'OPEN', 'tag-good': thread.ticket.state === 'DONE' }">{{ TICKET_STATE_LABEL[thread.ticket.state] }}</span>
        <button v-if="admin.can('TICKETS_ANSWER') && admin.session && thread.ticket.assigneeId !== admin.session.id && thread.ticket.state !== 'DONE'" type="button" class="btn" :disabled="busy" @click="update({ state: 'IN_PROGRESS', assigneeId: admin.session.id })">Übernehmen</button>
        <button v-if="admin.can('TICKETS_ANSWER') && thread.ticket.state !== 'DONE'" type="button" class="btn" :disabled="busy" @click="update({ state: 'DONE' })">Erledigt</button>
        <span class="muted">zuletzt geändert {{ formatRelative(thread.ticket.updatedAt, Date.now()) }}</span>
      </template>
    </div>
    <p v-if="others.length" class="notice" role="status">Gerade auch hier: <template v-for="(other, i) in others" :key="other.name">{{ i ? ', ' : '' }}<strong>{{ other.name }}</strong>{{ other.typing ? ' (schreibt gerade)' : '' }}</template></p>
    <div v-if="thread" class="columns">
      <div class="talk">
        <article v-for="message in thread.messages" :key="message.id" class="box" :class="message.kind.toLowerCase()">
          <p class="muted"><strong>{{ message.author }}</strong> · {{ AUTHOR[message.kind] }} · {{ formatStamp(message.createdAt) }}</p>
          <p v-if="message.text" class="text">{{ message.text }}</p>
          <PictureRow :images="message.images" :root="IMAGES" />
        </article>
        <article v-if="thread.ticket.rating" class="box">
          <p><span class="stars" role="img" :aria-label="`${thread.ticket.rating} von 5 Sternen`"><UiIcon v-for="n in 5" :key="n" name="star" :class="{ lit: n <= thread.ticket.rating }" /></span> Bewertung von {{ thread.ticket.player }}</p>
          <p v-if="thread.ticket.ratingText" class="text">{{ thread.ticket.ratingText }}</p>
        </article>
        <form v-if="admin.can('TICKETS_ANSWER')" class="box" @submit.prevent="send()">
          <label v-if="templates.length" class="field">Antwortvorlage einfügen
            <select class="input" @change="insert"><option value="">Bitte wählen</option><option v-for="template in templates" :key="template.id" :value="template.id">{{ template.title }}</option></select>
          </label>
          <label class="field">{{ note ? 'Interne Notiz' : 'Antwort an den Spieler' }} <textarea v-model="text" class="input" rows="6" maxlength="4000" @input="typedAt = Date.now()" @paste="input?.paste($event)" /></label>
          <PictureInput ref="input" v-model="images" :max="options.images" :root="IMAGES" :upload="upload" />
          <label class="check"><input v-model="note" type="checkbox" /> Interne Notiz, für den Spieler unsichtbar</label>
          <label v-if="openRelated.length && !note" class="check"><input v-model="related" type="checkbox" /> Auch an {{ openRelated.length === 1 ? 'das zugehörige Ticket' : `die ${openRelated.length} zugehörigen Tickets` }} schicken (ohne Bilder)</label>
          <div class="actions">
            <button class="btn btn-primary" :disabled="busy || !ready">{{ note ? 'Notiz speichern' : 'Antworten' }}</button>
            <template v-if="!note">
              <button type="button" class="btn" :disabled="busy || !ready" title="Danach wartet das Ticket auf den Spieler" @click="send('WAITING')">Antworten und warten</button>
              <button type="button" class="btn" :disabled="busy || !ready" @click="send('DONE')">Antworten und erledigen</button>
            </template>
          </div>
        </form>
      </div>
      <aside>
        <div class="box">
          <p class="muted">Nr. {{ id }} · {{ CATEGORY_LABEL[thread.ticket.category] }} · von {{ thread.ticket.player }} am {{ formatStamp(thread.ticket.createdAt) }}
            <button v-if="admin.can('PLAYERS_VIEW')" class="btn btn-small" @click="admin.go('spieler', thread.ticket.userId)">Profil</button></p>
          <RightBox right="TICKETS_ANSWER">
          <label class="field">Status
            <select class="input" :value="thread.ticket.state" :disabled="busy" @change="update({ state: ($event.target as HTMLSelectElement).value as TicketState })">
              <option v-for="(name, key) in TICKET_STATE_LABEL" :key="key" :value="key">{{ name }}</option>
            </select>
          </label>
          <p v-if="thread.closes" class="muted">Schließt sich ohne Antwort des Spielers am {{ formatStamp(thread.closes) }}.</p>
          <label class="field">Dringlichkeit
            <select class="input" :value="thread.ticket.priority" :disabled="busy" @change="update({ priority: ($event.target as HTMLSelectElement).value as TicketPriority })">
              <option v-for="(name, key) in PRIORITY_LABEL" :key="key" :value="key">{{ name }}</option>
            </select>
          </label>
          <label class="field">Zuständig
            <select class="input" :value="thread.ticket.assigneeId ?? 0" :disabled="busy" @change="update({ assigneeId: Number(($event.target as HTMLSelectElement).value) })">
              <option :value="0">Niemand</option>
              <option v-for="person in options.staff" :key="person.id" :value="person.id">{{ person.name }}</option>
            </select>
          </label>
          </RightBox>
        </div>
        <div class="box">
          <h2>Etiketten</h2>
          <p v-if="thread.ticket.labels?.length" class="chips"><span v-for="name in thread.ticket.labels" :key="name" class="tag">{{ name }} <button v-if="admin.can('TICKETS_ANSWER')" type="button" class="link" :aria-label="`${name} entfernen`" :disabled="busy" @click="update({ removeLabel: name })">×</button></span></p>
          <form v-if="admin.can('TICKETS_ANSWER')" class="actions" @submit.prevent="addLabel">
            <input v-model="label" class="input" list="labels" maxlength="30" placeholder="Etikett" aria-label="Etikett" />
            <button class="btn btn-small" :disabled="busy || !label.trim()">Dazu</button>
          </form>
          <datalist id="labels"><option v-for="name in options.labels" :key="name" :value="name" /></datalist>
        </div>
        <div class="box">
          <h2>Sammelticket</h2>
          <template v-if="thread.related?.length">
            <p>Hier hängen {{ thread.related.length === 1 ? 'ein weiteres Ticket' : `${thread.related.length} weitere Tickets` }}:</p>
            <ul>
              <li v-for="t in thread.related" :key="t.id"><a :href="`/admin/tickets/${t.id}`" @click.exact.prevent="admin.go('tickets', t.id)">Nr. {{ t.id }} {{ t.subject }}</a> <span class="muted">{{ t.player }} · {{ TICKET_STATE_LABEL[t.state] }}</span></li>
            </ul>
            <button v-if="openRelated.length && admin.can('TICKETS_ANSWER')" type="button" class="btn btn-small" :disabled="busy" @click="update({ state: 'DONE', related: true })">Alle zusammen erledigen</button>
          </template>
          <p v-else-if="thread.ticket.parentId">Gehört zu <a :href="`/admin/tickets/${thread.ticket.parentId}`" @click.exact.prevent="admin.go('tickets', thread.ticket.parentId)">Nr. {{ thread.ticket.parentId }}</a>.
            <button v-if="admin.can('TICKETS_ANSWER')" type="button" class="btn btn-small" :disabled="busy" @click="update({ parentId: 0 })">Lösen</button></p>
          <template v-else>
            <p class="muted">Melden mehrere dasselbe, häng die Tickets an eines davon. Dort antwortest du dann allen auf einmal.</p>
            <form v-if="admin.can('TICKETS_ANSWER')" class="actions" @submit.prevent="collect">
              <input v-model="parent" class="input" inputmode="numeric" placeholder="Nummer" aria-label="Nummer des Sammeltickets" />
              <button class="btn btn-small" :disabled="busy || !/^[0-9]+$/.test(parent)">Anhängen</button>
            </form>
          </template>
        </div>
        <div class="box">
          <h2>Weitere Spieler</h2>
          <p v-for="p in thread.players" :key="p.id">{{ p.name }} <button v-if="admin.can('TICKETS_ANSWER')" type="button" class="btn btn-small" :disabled="busy" @click="change(() => adminApi.removeFromTicket(id, p.id))">Entfernen</button></p>
          <form v-if="admin.can('TICKETS_ANSWER')" class="actions" @submit.prevent="invite">
            <input v-model="player" class="input" maxlength="50" placeholder="Name" aria-label="Weiteren Spieler hinzufügen" />
            <button class="btn btn-small" :disabled="busy || !player.trim()">Hinzufügen</button>
          </form>
          <p class="muted">Er liest den ganzen Verlauf ohne interne Notizen und kann antworten.</p>
        </div>
        <div v-if="thread.tech" class="box">
          <h2>Gerät des Spielers</h2>
          <dl class="facts"><template v-for="(value, key) in thread.tech" :key="key"><dt>{{ key }}</dt><dd>{{ value }}</dd></template></dl>
        </div>
        <details v-if="thread.events?.length" class="box">
          <summary>Verlauf ({{ thread.events.length }})</summary>
          <ol><li v-for="event in thread.events" :key="event.id">{{ event.text }} <span class="muted">{{ event.actor }}, {{ formatStamp(event.createdAt) }}</span></li></ol>
        </details>
      </aside>
    </div>
  </section>
</template>

<style scoped>
.columns { display: grid; gap: 16px; grid-template-columns: minmax(0, 1fr) 320px; align-items: start; }
.talk, aside { display: grid; gap: 12px; min-width: 0; }
aside form .input { flex: 1 1 120px; min-width: 0; }
aside ul, aside ol { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
.text { white-space: pre-wrap; overflow-wrap: anywhere; }
.staff { border-left: 3px solid var(--text-muted); }
.note { background: #3d3212; border-left: 3px solid var(--fms-3); }
.system { background: none; border-style: dashed; }
.notice { padding: 8px 12px; background: var(--surface-2); border-left: 3px solid var(--fms-3); border-radius: var(--radius); }
.stars { display: inline-flex; vertical-align: middle; color: var(--text-muted); }
.stars .lit { color: #ffd43b; fill: currentColor; }
summary { cursor: pointer; }
details ol { margin-top: 10px; }
@media (max-width: 1000px) { .columns { grid-template-columns: minmax(0, 1fr); } }
</style>
