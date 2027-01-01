<script setup lang="ts">
import { computed, ref } from 'vue'
import { adminApi } from '../../../api'
import ConfirmButton from '../../../components/ConfirmButton.vue'
import { formatStamp } from '../../../dates'
import type { DiscordState, DiscordStatus } from '../../../types'

/** Verbindung zum Bot, Aufbau des Servers und offene Tickets. */
const props = defineProps<{
  state: DiscordState; active: boolean; busy: boolean; changed: boolean
  act: (action: () => Promise<DiscordState>, message?: string) => Promise<boolean>
}>()
const STATUS: Record<DiscordStatus, string> = { OFF: 'aus', CONNECTING: 'verbindet', ONLINE: 'verbunden', ERROR: 'Fehler' }
const token = ref('')
const secret = ref('')
const bot = computed(() => props.state.bot)
/** Fest ab dem Öffnen der Abfrage, auch wenn inzwischen jemand einen anderen Server wählt. */
const target = ref<string>()
const resetText = computed(() => {
  const name = bot.value.servers.find((s) => s.id === target.value)?.name ?? ''
  const open = props.state.tickets.length
  return `Auf dem Discord-Server „${name}“ werden alle Kanäle samt Nachrichten und alle Rollen gelöscht, auch die von anderen angelegten.`
    + `${open ? ` ${open === 1 ? 'Ein offenes Ticket geht' : `${open} offene Tickets gehen`} dabei ohne Verlauf verloren.` : ''}`
    + ' Tickets aus dem Spiel bekommen danach neue Kanäle. Einladungslinks gelten nicht mehr, die Mitglieder bleiben. Das lässt sich nicht rückgängig machen.'
})

async function connect() {
  if (await props.act(() => adminApi.discordToken(token.value.trim()), 'Der Token stimmt, der Bot verbindet sich')) token.value = ''
}
async function saveSecret() {
  if (await props.act(() => adminApi.discordSecret(secret.value.trim()), 'Client-Secret gespeichert')) secret.value = ''
}
function choose(event: Event) {
  const server = (event.target as HTMLSelectElement).value
  void props.act(() => adminApi.discordServer(server), 'Server gewählt')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Discord-Bot</h2>
      <p>
        <span class="tag" :class="{ 'tag-good': bot.status === 'ONLINE' }">{{ STATUS[bot.status] }}</span>
        {{ bot.name ?? 'Der Bot gestaltet deinen Discord-Server, verwaltet Tickets, begrüßt neue Mitglieder und moderiert.' }}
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
        <p v-if="!bot.content" class="box">Der Bot darf keine Texte lesen. Deshalb greift die automatische Moderation nicht, und in Tickets geht das Antworten nur über den Knopf. Schalte im Entwicklerportal unter „Bot“ den „Message Content Intent“ ein und verbinde neu.</p>
        <p v-if="!bot.members" class="box">Der Bot erfährt nicht, wer beitritt. Deshalb gibt es keine Begrüßung. Schalte im Entwicklerportal unter „Bot“ den „Server Members Intent“ ein und verbinde neu.</p>
        <p v-if="bot.missing.length" class="box">Dem Bot fehlen Rechte: {{ bot.missing.join(', ') }}. Lade ihn über den Knopf unten noch einmal ein, dabei bleibt alles erhalten.</p>
      </template>
      <div v-if="active" class="actions">
        <a v-if="bot.invite" class="btn" :href="bot.invite" target="_blank" rel="noopener noreferrer">Bot auf einen Server einladen</a>
        <button type="button" class="btn" :disabled="busy" @click="act(adminApi.discordReconnect)">Neu verbinden</button>
        <ConfirmButton title="Bot abschalten" text="Der gespeicherte Token wird gelöscht. Auf Discord bleiben alle Kanäle und Rollen, Tickets und Moderation funktionieren dort nicht mehr." :disabled="busy" @confirm="act(adminApi.discordOff, 'Bot abgeschaltet')">Bot abschalten</ConfirmButton>
      </div>
    </section>

    <section v-if="bot.server" class="box">
      <h2>Server aufbauen</h2>
      <p><strong>Leeren und neu aufbauen</strong> löscht zuerst alle Kanäle und Rollen und gestaltet den Server dann von Grund auf neu.</p>
      <p><strong>Gestaltung und Rechte anwenden</strong> löscht nichts. Der Bot benennt und ordnet seine Kanäle und Rollen, setzt alle Rechte wie eingestellt und passt den Server an. Rechte, die jemand an diesen Kanälen von Hand geändert hat, gelten danach nicht mehr.</p>
      <p><strong>Nur ergänzen</strong> legt Fehlendes an und bringt die Nachrichten des Bots auf den neuen Stand.</p>
      <div class="actions">
        <ConfirmButton title="Leeren und neu aufbauen" :text="resetText" word="LÖSCHEN" :disabled="busy || bot.running || changed" @open="target = bot.server" @confirm="act(() => adminApi.discordSetup('RESET', target))">{{ bot.running ? 'Läuft' : 'Leeren und neu aufbauen' }}</ConfirmButton>
        <button type="button" class="btn" :disabled="busy || bot.running || changed" @click="act(() => adminApi.discordSetup('STYLE'))">Gestaltung und Rechte anwenden</button>
        <button type="button" class="btn" :disabled="busy || bot.running || changed" @click="act(() => adminApi.discordSetup('EXTEND'))">Nur ergänzen</button>
      </div>
      <p v-if="changed" class="muted">Speichere zuerst deine Änderungen.</p>
      <ul v-if="bot.progress.length" class="progress" aria-live="polite"><li v-for="(line, i) in bot.progress" :key="i">{{ line }}</li></ul>
      <p v-if="bot.ready" class="muted">Dein Team bekommt seine Rollen von selbst, sobald jeder sein Spielkonto mit Discord verknüpft hat. Tickets sehen Leitung, Moderation und alle Ränge mit Ticketrecht.</p>
    </section>

    <form class="box" @submit.prevent="connect">
      <h2>{{ active ? 'Token ändern' : 'Bot verbinden' }}</h2>
      <ol v-if="!active">
        <li>Lege in Discord einen leeren Server an.</li>
        <li>Öffne das <a href="https://discord.com/developers/applications" target="_blank" rel="noopener noreferrer">Entwicklerportal von Discord</a> und lege mit „New Application“ eine Anwendung an.</li>
        <li>Schalte dort unter „Bot“ den „Server Members Intent“ und den „Message Content Intent“ ein und erzeuge mit „Reset Token“ einen Token.</li>
        <li>Füge den Token hier ein. Danach erscheint der Link zum Einladen.</li>
      </ol>
      <label class="field">Bot-Token <input v-model="token" class="input" type="password" autocomplete="off" maxlength="200" required /></label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Prüfen und verbinden</button></div>
      <p class="muted">Der Token wird auf dem Server gespeichert und nie wieder angezeigt. Gib ihn niemandem, wer ihn hat, steuert den Bot.</p>
    </form>

    <form v-if="active" class="box" @submit.prevent="saveSecret">
      <h2>Verknüpfen mit einem Klick</h2>
      <p>
        <span class="tag" :class="{ 'tag-good': state.login.secret && state.login.redirect }">{{ state.login.secret && state.login.redirect ? 'an' : 'aus' }}</span>
        Spieler drücken im Spiel auf „Mit Discord verknüpfen“ und bestätigen bei Discord. Der Weg mit dem Code bleibt daneben bestehen.
      </p>
      <p v-if="!state.login.redirect" class="error">Das Spiel kennt seine Adresse noch nicht. Lade die Seite neu oder trage sie unter „Aussehen“ bei „Adresse des Spiels“ ein.</p>
      <ol v-else>
        <li>Öffne im <a href="https://discord.com/developers/applications" target="_blank" rel="noopener noreferrer">Entwicklerportal von Discord</a> die Anwendung des Bots und dort „OAuth2“.</li>
        <li>Trage unter „Redirects“ genau diese Adresse ein und speichere: <code>{{ state.login.redirect }}</code></li>
        <li>Erzeuge dort mit „Reset Secret“ ein Client-Secret und füge es hier ein.</li>
      </ol>
      <label class="field">Client-Secret <input v-model="secret" class="input" type="password" autocomplete="off" maxlength="200" required :placeholder="state.login.secret ? 'ist gespeichert' : ''" /></label>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy">Speichern</button>
        <ConfirmButton v-if="state.login.secret" title="Verknüpfen mit einem Klick abschalten" text="Das gespeicherte Client-Secret wird gelöscht. Bestehende Verknüpfungen bleiben, neue gehen nur noch mit dem Code." :disabled="busy" @confirm="act(() => adminApi.discordSecret(''), 'Abgeschaltet')">Abschalten</ConfirmButton>
      </div>
      <p class="muted">Das Secret wird auf dem Server gespeichert und nie wieder angezeigt.</p>
    </form>

    <section v-if="active" class="box">
      <h2>Offene Tickets von Discord</h2>
      <p v-if="!state.tickets.length" class="muted">Zurzeit ist kein Ticket offen. Tickets aus dem Spiel stehen unter „Tickets“.</p>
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
  </div>
</template>

<style scoped>
a.btn { text-decoration: none; color: inherit; }
.progress { max-height: 14rem; overflow: auto; }
ol { padding-left: 20px; }
ol code { overflow-wrap: anywhere; user-select: all; }
ol a { color: inherit; }
</style>
