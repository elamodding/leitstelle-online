<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { DiscordOptions, DiscordState, DiscordStatus } from '../../types'

const STATUS: Record<DiscordStatus, string> = { OFF: 'aus', CONNECTING: 'verbindet', ONLINE: 'verbunden', ERROR: 'Fehler' }
const TEXTS = [
  { key: 'welcome', label: 'Willkommen', max: 2000 }, { key: 'rules', label: 'Regeln', max: 2000 },
  { key: 'roleText', label: 'Über den Rollen zur Wahl', max: 2000 },
  { key: 'ticketIntro', label: 'Über den Knöpfen für Tickets', max: 2000 },
  { key: 'ticketReply', label: 'Begrüßung im neuen Ticket', max: 1500 },
] as const
const MAX_TOPICS = 10
const FAST_MS = 1_500
const SLOW_MS = 10_000

const admin = useAdmin()
const state = ref<DiscordState>()
const form = ref<DiscordOptions>()
const roles = ref('')
const token = ref('')
const busy = ref(false)
const bot = computed(() => state.value?.bot)
const active = computed(() => bot.value !== undefined && bot.value.status !== 'OFF')
/** Fest ab dem Öffnen der Abfrage, auch wenn inzwischen jemand einen anderen Server wählt. */
const target = ref<string>()
const resetText = computed(() => {
  const name = bot.value?.servers.find((s) => s.id === target.value)?.name ?? ''
  const open = state.value?.tickets.length ?? 0
  return `Auf dem Discord-Server „${name}“ werden alle Kanäle samt Nachrichten und alle Rollen gelöscht, auch die von anderen angelegten.`
    + `${open ? ` ${open === 1 ? 'Ein offenes Ticket geht' : `${open} offene Tickets gehen`} dabei ohne Verlauf verloren.` : ''}`
    + ' Einladungslinks gelten danach nicht mehr, die Mitglieder bleiben. Das lässt sich nicht rückgängig machen.'
})
const changed = computed(() => JSON.stringify(entered()) !== JSON.stringify(state.value?.options))
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

function entered(): DiscordOptions | undefined {
  return form.value && { ...form.value, roles: roles.value.split('\n').map((r) => r.trim()).filter(Boolean) }
}
function fill(options: DiscordOptions) {
  form.value = JSON.parse(JSON.stringify(options)) as DiscordOptions
  roles.value = options.roles.join('\n')
}
/** Der Bot meldet sich nicht von selbst, deshalb fragt die Seite nach. Eingaben bleiben dabei stehen. */
function plan() {
  clearTimeout(timer)
  if (!closed) timer = setTimeout(refresh, bot.value?.running || bot.value?.status === 'CONNECTING' ? FAST_MS : SLOW_MS)
}
async function refresh() {
  if (!document.hidden && !busy.value) {
    try {
      const now = await adminApi.discord()
      if (!busy.value) state.value = now
    } catch {
      // Beim nächsten Mal wieder.
    }
  }
  plan()
}
onMounted(async () => {
  const now = await admin.attempt(adminApi.discord)
  if (now) {
    state.value = now
    fill(now.options)
  }
  plan()
})
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})

async function act(action: () => Promise<DiscordState>, message?: string): Promise<boolean> {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (next) {
    state.value = next
    if (message) admin.notify(message)
  }
  plan()
  return next !== undefined
}
async function connect() {
  if (await act(() => adminApi.discordToken(token.value.trim()), 'Der Token stimmt, der Bot verbindet sich')) token.value = ''
}
async function save() {
  const options = entered()
  if (options && await act(() => adminApi.saveDiscord(options), 'Gespeichert')) fill(options)
}
function choose(event: Event) {
  const server = (event.target as HTMLSelectElement).value
  void act(() => adminApi.discordServer(server), 'Server gewählt')
}
</script>

<template>
  <div v-if="state && bot && form" class="boxes">
    <section class="box">
      <h2>Discord-Bot</h2>
      <p>
        <span class="tag" :class="{ 'tag-good': bot.status === 'ONLINE' }">{{ STATUS[bot.status] }}</span>
        {{ bot.name ?? 'Der Bot legt auf deinem Discord-Server Rollen und Kanäle an und verwaltet dort Tickets.' }}
      </p>
      <p v-if="bot.error" class="error" role="alert">{{ bot.error }}</p>
      <template v-if="bot.status === 'ONLINE'">
        <p v-if="!bot.servers.length">Der Bot ist noch auf keinem Server. Lade ihn mit dem Link ein.</p>
        <label v-else class="field">Server
          <select class="input" :value="bot.server ?? ''" :disabled="busy" @change="choose">
            <option v-if="!bot.server" value="" disabled>Bitte wählen</option>
            <option v-for="s in bot.servers" :key="s.id" :value="s.id">{{ s.name }}</option>
          </select>
        </label>
        <p v-if="!bot.content" class="box">Der Bot darf keine Texte lesen, deshalb fehlen sie im gespeicherten Verlauf eines Tickets. Schalte im Entwicklerportal unter „Bot“ den „Message Content Intent“ ein und verbinde neu.</p>
      </template>
      <div v-if="active" class="actions">
        <a v-if="bot.invite" class="btn" :href="bot.invite" target="_blank" rel="noopener noreferrer">Bot auf einen Server einladen</a>
        <button type="button" class="btn" :disabled="busy" @click="act(adminApi.discordReconnect)">Neu verbinden</button>
        <ConfirmButton title="Bot abschalten" text="Der gespeicherte Token wird gelöscht. Auf Discord bleiben alle Kanäle und Rollen, Tickets funktionieren dort nicht mehr." :disabled="busy" @confirm="act(adminApi.discordOff, 'Bot abgeschaltet')">Bot abschalten</ConfirmButton>
      </div>
    </section>

    <form class="box" @submit.prevent="connect">
      <h2>{{ active ? 'Token ändern' : 'Bot verbinden' }}</h2>
      <ol v-if="!active">
        <li>Lege in Discord einen leeren Server an.</li>
        <li>Öffne das <a href="https://discord.com/developers/applications" target="_blank" rel="noopener noreferrer">Entwicklerportal von Discord</a> und lege mit „New Application“ eine Anwendung an.</li>
        <li>Schalte dort unter „Bot“ den „Message Content Intent“ ein und erzeuge mit „Reset Token“ einen Token.</li>
        <li>Füge den Token hier ein. Danach erscheint der Link zum Einladen.</li>
      </ol>
      <label class="field">Bot-Token <input v-model="token" class="input" type="password" autocomplete="off" maxlength="200" required /></label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Prüfen und verbinden</button></div>
      <p class="muted">Der Token wird auf dem Server gespeichert und nie wieder angezeigt. Gib ihn niemandem, wer ihn hat, steuert den Bot.</p>
    </form>

    <section v-if="bot.server" class="box">
      <h2>Server einrichten</h2>
      <p><strong>Leeren und neu aufbauen</strong> löscht zuerst alle Kanäle und Rollen und gestaltet den Server dann von Grund auf neu.</p>
      <p><strong>Nur ergänzen</strong> löscht nichts, legt Fehlendes an und bringt die Nachrichten des Bots auf den neuen Stand.</p>
      <div class="actions">
        <ConfirmButton title="Leeren und neu aufbauen" :text="resetText" word="LÖSCHEN" :disabled="busy || bot.running || changed" @open="target = bot.server" @confirm="act(() => adminApi.discordSetup(true, target))">{{ bot.running ? 'Läuft' : 'Leeren und neu aufbauen' }}</ConfirmButton>
        <button type="button" class="btn" :disabled="busy || bot.running || changed" @click="act(() => adminApi.discordSetup(false))">Nur ergänzen</button>
      </div>
      <p v-if="changed" class="muted">Speichere zuerst deine Änderungen.</p>
      <ul v-if="bot.progress.length" class="progress" aria-live="polite"><li v-for="(line, i) in bot.progress" :key="i">{{ line }}</li></ul>
      <p v-if="bot.ready" class="muted">Gib deinem Team in Discord die Rolle „Leitung“ oder „Moderation“. Nur diese Rollen sehen Tickets.</p>
    </section>

    <section v-if="active" class="box">
      <h2>Offene Tickets</h2>
      <p v-if="!state.tickets.length" class="muted">Zurzeit ist kein Ticket offen.</p>
      <div v-else class="table-wrap">
        <table class="table">
          <thead><tr><th>Betreff</th><th>Thema</th><th>Von</th><th>Seit</th><th>Zuständig</th></tr></thead>
          <tbody>
            <tr v-for="t in state.tickets" :key="t.id">
              <td><a :href="`https://discord.com/channels/${t.guildId}/${t.channelId}`" target="_blank" rel="noopener noreferrer">{{ t.subject }}</a></td>
              <td>{{ t.topic }}</td><td>{{ t.user }}</td><td>{{ formatStamp(t.createdAt) }}</td><td>{{ t.claimedBy ?? 'noch niemand' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <form class="box wide" @submit.prevent="save">
      <h2>Einstellungen</h2>
      <label class="check"><input v-model="form.news" type="checkbox" /> Neuigkeiten des Spiels in „ankündigungen“ übernehmen</label>
      <label class="check"><input v-model="form.releases" type="checkbox" /> Neue Versionen in „updates“ melden</label>
      <label class="check"><input v-model="form.tickets" type="checkbox" /> Tickets annehmen</label>
      <label class="field">Offene Tickets je Mitglied <input v-model.number="form.maxOpen" class="input" type="number" min="1" max="10" required /></label>

      <label class="field">Farbe der Nachrichten <input v-model="form.color" class="input color" type="color" /></label>

      <h3>Themen für Tickets</h3>
      <div v-for="(topic, i) in form.topics" :key="i" class="topic">
        <label class="field">Thema <input v-model="topic.label" class="input" maxlength="40" required /></label>
        <label class="field">Frage dazu <input v-model="topic.hint" class="input" maxlength="100" /></label>
        <button type="button" class="btn btn-small" :disabled="form.topics.length === 1" :aria-label="`Thema ${topic.label} entfernen`" @click="form.topics.splice(i, 1)">Entfernen</button>
      </div>
      <div class="actions"><button type="button" class="btn btn-small" :disabled="form.topics.length >= MAX_TOPICS" @click="form.topics.push({ label: '', hint: '' })">Thema hinzufügen</button></div>

      <label class="field">Rollen, die sich jeder selbst geben kann, eine je Zeile, dahinter auf Wunsch eine Farbe wie #E53935 <textarea v-model="roles" class="input" rows="6" /></label>
      <label class="field">Kanäle <textarea v-model="form.layout" class="input code" rows="16" maxlength="20000" spellcheck="false" /></label>
      <p class="muted">„# Name“ beginnt einen Bereich. Mit „(lesen)“ dahinter schreibt dort nur das Team, mit „(team)“ sieht ihn auch nur das Team. „name: Thema“ ist ein Textkanal, „+ Name“ ein Sprachkanal. Emojis in Namen sind erlaubt. Die Kanäle für Regeln, Ankündigungen und Tickets legt der Bot immer selbst an.</p>
      <label v-for="t in TEXTS" :key="t.key" class="field">{{ t.label }} <textarea v-model="form[t.key]" class="input" rows="5" :maxlength="t.max" required /></label>
      <p class="muted">Der Bot schreibt alle Texte als farbige Karten. „# Titel“ in der ersten Zeile wird zur Überschrift, „### Abschnitt“ gliedert, **Text** ist fett.</p>
      <p class="muted">Texte, Rollen, Themen und Kanäle kommen erst mit „Leeren und neu aufbauen“ oder „Nur ergänzen“ in Discord an.</p>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || !changed">Speichern</button>
        <button type="button" class="btn" :disabled="busy" @click="fill(state.defaults)">Vorgaben eintragen</button>
      </div>
    </form>
  </div>
</template>

<style scoped>
.wide { grid-column: 1 / -1; }
.topic { display: grid; grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr)); gap: 0.5rem; align-items: end; margin-bottom: 0.75rem; }
.progress { max-height: 14rem; overflow: auto; }
.color { width: 4rem; padding: 2px; }
.code { font-family: ui-monospace, monospace; }
</style>
