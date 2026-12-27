<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import ConfirmButton from '../../../components/ConfirmButton.vue'
import { formatStamp } from '../../../dates'
import { PINGS, splitRole } from '../../../discord'
import { useAdmin } from '../../../store'
import type { DiscordPortal, DiscordState } from '../../../types'

/** Überblick: Zahlen, Nachricht schreiben, verknüpfte Konten und Eingriffe der Moderation. */
defineProps<{ bot: DiscordState['bot']; names: Record<string, string> }>()
const KINDS = { AUTO: 'Automatisch', WARN: 'Verwarnung', MUTE: 'Pause', PURGE: 'Aufgeräumt' }
const admin = useAdmin()
const portal = ref<DiscordPortal>()
const message = ref({ channel: '', title: '', text: '', ping: '' })
const busy = ref(false)

async function act(action: () => Promise<DiscordPortal>, text?: string) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (!next) return
  portal.value = next
  if (text) admin.notify(text)
}
onMounted(() => act(adminApi.discordPortal))
async function send() {
  busy.value = true
  const { ping, ...rest } = message.value
  const sent = await admin.run('Nachricht gesendet', () => adminApi.discordPost({ ...rest, ping: ping || undefined }))
  busy.value = false
  if (sent) message.value = { ...message.value, title: '', text: '' }
}
</script>

<template>
  <div v-if="portal" class="boxes">
    <section class="box">
      <h2>Auf einen Blick</h2>
      <dl class="facts">
        <dt>Mitglieder</dt><dd>{{ formatNumber(portal.members) }}</dd>
        <dt>Verknüpfte Konten</dt><dd>{{ formatNumber(portal.linked) }}</dd>
        <dt>Verzögerung</dt><dd>{{ portal.ping < 0 ? 'keine Verbindung' : `${formatNumber(portal.ping)} ms` }}</dd>
        <dt>Einladung im Spiel</dt><dd><a v-if="portal.invite" :href="portal.invite" target="_blank" rel="noopener noreferrer">{{ portal.invite }}</a><template v-else>noch keine, starte „Nur ergänzen“</template></dd>
      </dl>
      <p v-if="!bot.content || !bot.members || bot.missing.length" class="muted">Dem Bot fehlen Freigaben oder Rechte, Näheres steht unter „Bot und Aufbau“.</p>
      <div class="actions"><button type="button" class="btn" :disabled="busy" @click="act(adminApi.discordPortal)">Aktualisieren</button></div>
    </section>

    <form class="box" @submit.prevent="send">
      <h2>Nachricht schreiben</h2>
      <label class="field">Kanal
        <select v-model="message.channel" class="input" required>
          <option value="" disabled>Bitte wählen</option>
          <option v-for="c in portal.channels" :key="c.id" :value="c.id">{{ c.name }}</option>
        </select>
      </label>
      <label class="field">Titel <input v-model="message.title" class="input" maxlength="250" required /></label>
      <label class="field">Text <textarea v-model="message.text" class="input" rows="5" maxlength="4000" required /></label>
      <label class="field">Benachrichtigen
        <select v-model="message.ping" class="input">
          <option value="">Niemanden</option>
          <option v-for="key in PINGS" :key="key" :value="key">Rolle {{ splitRole(names[key] ?? key).name }}</option>
        </select>
      </label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Als Bot senden</button></div>
    </form>

    <section class="box wide">
      <h2>Bereiche der Verbünde</h2>
      <p v-if="!portal.alliances.length" class="muted">Noch gibt es keinen Verbund.</p>
      <div v-else class="table-wrap tall">
        <table class="table">
          <thead><tr><th>Verbund</th><th>Verknüpfte Mitglieder</th><th>Davon mit Rolle</th><th>Eigener Bereich</th></tr></thead>
          <tbody>
            <tr v-for="a in portal.alliances" :key="a.id">
              <td><button type="button" class="link" @click="admin.go('verbuende', a.id)">{{ a.name }} [{{ a.tag }}]</button></td><td>{{ a.linked }}</td><td>{{ a.present }}</td>
              <td>{{ a.since ? `seit ${formatStamp(a.since)}` : `noch keiner: ${a.reason ?? 'unbekannt'}` }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="box wide">
      <h2>Moderation</h2>
      <p v-if="!portal.incidents.length" class="muted">Bisher war kein Eingriff nötig.</p>
      <div v-else class="table-wrap tall">
        <table class="table">
          <thead><tr><th>Wann</th><th>Mitglied</th><th>Art</th><th>Was</th><th>Von</th><th>Aktion</th></tr></thead>
          <tbody>
            <tr v-for="i in portal.incidents" :key="i.id">
              <td>{{ formatStamp(i.createdAt) }}</td><td>{{ i.user }}</td><td>{{ KINDS[i.kind] }}</td><td>{{ i.detail }}</td><td>{{ i.by }}</td>
              <td><ConfirmButton title="Eintrag löschen" :text="`Der Eintrag zu ${i.user} zählt danach nicht mehr mit. Eine laufende Pause endet dadurch nicht.`" :disabled="busy" @confirm="act(() => adminApi.discordForget(i.id), 'Eintrag gelöscht')">Löschen</ConfirmButton></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="box wide">
      <h2>Verknüpfte Konten</h2>
      <p v-if="!portal.links.length" class="muted">Noch hat niemand sein Konto verknüpft.</p>
      <div v-else class="table-wrap tall">
        <table class="table">
          <thead><tr><th>Spieler</th><th>Discord</th><th>Rang</th><th>Seit</th><th>Aktion</th></tr></thead>
          <tbody>
            <tr v-for="l in portal.links" :key="l.userId">
              <td><button type="button" class="link" @click="admin.go('spieler', l.userId)">{{ l.player }}</button></td><td>{{ l.discordName }}</td>
              <td>{{ admin.rankName(l.rankId) }}</td><td>{{ formatStamp(l.linkedAt) }}</td>
              <td><ConfirmButton title="Verknüpfung lösen" :text="`${l.player} verliert auf Discord die Rolle des Rangs und den Zugang zu Tickets aus dem Spiel.`" :disabled="busy" @confirm="act(() => adminApi.discordUnlink(l.userId), 'Verknüpfung gelöst')">Lösen</ConfirmButton></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </div>
</template>

<style scoped>
.wide { grid-column: 1 / -1; }
.tall { max-height: 26rem; overflow: auto; }
</style>
