<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { adminApi } from '../../../api'
import { formatStamp } from '../../../dates'
import { useAdmin } from '../../../store'
import type { DiscordInstagram, DiscordOptions } from '../../../types'
import DiscordClipFields from './DiscordClipFields.vue'

/** Verbindung zum eigenen Instagram-Account und Meldungen über neue Beiträge. */
const form = defineModel<DiscordOptions>({ required: true })
const props = defineProps<{ ready: boolean; saved: DiscordOptions['instagram'] }>()
const admin = useAdmin()
const status = ref<DiscordInstagram>()
const token = ref('')
const busy = ref(false)
const expired = computed(() => !!status.value?.expiresAt && Date.parse(status.value.expiresAt) < Date.now())
const pending = computed(() => JSON.stringify(form.value.instagram) !== JSON.stringify(props.saved))

async function act(action: () => Promise<DiscordInstagram>, message?: string) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (!next) return false
  status.value = next
  if (message) admin.notify(message)
  return true
}
const load = () => act(adminApi.discordInstagram)
onMounted(load)
watch(() => [props.ready, JSON.stringify(props.saved)], load)
async function connect() {
  if (await act(() => adminApi.discordInstagramToken(token.value.trim()), 'Instagram verbunden')) token.value = ''
}
function disconnect() {
  if (window.confirm('Instagram trennen? Der Bot meldet dann keine Beiträge mehr, und der Schlüssel wird gelöscht.')) act(adminApi.discordInstagramOff, 'Instagram getrennt')
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Account verbinden</h2>
      <p v-if="status?.account" class="muted">
        Verbunden mit <a :href="`https://www.instagram.com/${status.account}/`" target="_blank" rel="noopener noreferrer">@{{ status.account }}</a>.
        <template v-if="!status.expiresAt">Meta nennt für den Schlüssel kein Ablaufdatum.</template>
        <template v-else-if="!expired">Der Schlüssel gilt bis {{ formatStamp(status.expiresAt) }}{{ status.renews ? ', der Server verlängert ihn vorher von selbst.' : '. Hol dir vorher bei Meta einen neuen.' }}</template>
      </p>
      <p v-if="expired" class="error" role="alert">Der Schlüssel ist am {{ formatStamp(status!.expiresAt!) }} abgelaufen. Hol dir bei Meta einen neuen und trag ihn unten ein.</p>
      <p v-if="status && !status.account" class="muted">Instagram gibt Beiträge nur mit einem Zugangsschlüssel des eigenen Accounts heraus. Den holst du dir einmal bei Meta.</p>
      <details :open="!!status && (!status.account || expired)" class="guide">
        <summary>So bekommst du den Schlüssel</summary>
        <ol>
          <li>Stelle deinen Instagram-Account in der App auf ein professionelles Konto um, „Creator“ oder „Business“. Das kostet nichts.</li>
          <li>Öffne <a href="https://developers.facebook.com/apps/" target="_blank" rel="noopener noreferrer">developers.facebook.com/apps</a>, melde dich an und lege eine App an. Setze dabei den Haken nur beim Anwendungsfall „Messaging und Content auf Instagram verwalten“. Hast du schon eine App, füge ihn dort unter „Anwendungsfälle“ mit „Anwendungsfälle hinzufügen“ dazu. „Facebook Login“ allein genügt nicht.</li>
          <li>Klicke bei diesem Anwendungsfall auf „Anpassen“ und öffne links „API setup with Unified login“. Ältere Apps haben dort stattdessen „API setup with Instagram login“, beides geht.</li>
          <li>Für beide Wege braucht der Account eine Rolle: Trag ihn unter „App-Rollen“ als Instagram-Tester ein und nimm die Einladung in Instagram an.</li>
          <li>Bei „Unified login“: Klicke auf „Neue Konfiguration erstellen“ und dann auf „Mit Vorlage erstellen“. Der Schlüssel läuft damit nie ab. Öffne darunter „Zugriffstokens generieren“, füge dein Instagram-Konto hinzu und erzeuge den Schlüssel. Die Konfigurations-ID ist nicht der Schlüssel.</li>
          <li>Bei „Instagram login“: Füge unter „Generate access tokens“ deinen Account hinzu, bestätige die Anfrage in Instagram und klicke auf „Generate token“. Die Berechtigung „instagram_business_basic“ genügt.</li>
          <li>Kopiere den Schlüssel und füge ihn hier ein. Eine Prüfung durch Meta ist für den eigenen Account nicht nötig, die App darf unveröffentlicht bleiben.</li>
        </ol>
        <p class="muted">Meta benennt seine Seiten ab und zu um, die Reihenfolge bleibt meist gleich.</p>
      </details>
      <label class="field">{{ status?.account ? 'Neuer Schlüssel' : 'Zugangsschlüssel' }}
        <input v-model="token" class="input" type="password" maxlength="1000" autocomplete="off" spellcheck="false" @keydown.enter.prevent="token && !busy && connect()" />
      </label>
      <p class="muted">Gib ihn nur hier ein und an niemanden weiter. Nach dem Speichern zeigt ihn das Spiel nicht mehr an.</p>
      <div class="actions">
        <button type="button" class="btn btn-primary" :disabled="busy || !token.trim()" @click="connect">Prüfen und verbinden</button>
        <button v-if="status?.account" type="button" class="btn" :disabled="busy" @click="disconnect">Trennen</button>
      </div>
    </section>

    <section class="box">
      <h2>Neue Beiträge melden</h2>
      <label class="check"><input v-model="form.instagram.on" type="checkbox" /> Neue Beiträge und Reels auf Discord melden</label>
      <DiscordClipFields v-model="form.instagram" own="instagram" :channels="status?.channels" :roles="form.roleNames" hint="{titel} ist der Text des Beitrags, {account} der Name. Bild und Knopf zum Beitrag kommen von selbst dazu." />
      <p class="muted">Den eigenen Kanal legt der Bot von selbst an, die Rolle für die Benachrichtigung „Bot und Aufbau“ mit „Nur ergänzen“. Gemeldet werden nur Beiträge, die nach dem Einschalten entstehen. Storys gehören nicht dazu.</p>
    </section>

    <section class="box">
      <h2>Stand</h2>
      <p v-if="status && !status.account" class="muted">Noch ist kein Account verbunden.</p>
      <p v-else-if="!saved.on" class="muted">Die Meldungen sind aus.</p>
      <p v-else-if="!ready" class="muted">Der Bot ist nicht verbunden.</p>
      <template v-else-if="status">
        <p v-if="status.error" class="error" role="alert">{{ status.error }}</p>
        <p v-if="status.hint" class="error">{{ status.hint }}</p>
        <p class="muted">{{ status.checkedAt ? `Zuletzt nachgesehen: ${formatStamp(status.checkedAt)}` : 'Noch nicht nachgesehen.' }}</p>
        <ul v-if="status.posts.length" class="posts">
          <li v-for="p in status.posts" :key="p.id">
            <div>
              <a :href="p.link" target="_blank" rel="noopener noreferrer">{{ p.title || 'Ohne Text' }}</a>
              <span class="muted">{{ formatStamp(p.createdAt) }}<template v-if="p.posted">, gemeldet</template></span>
            </div>
            <button type="button" class="btn" :aria-label="`Beitrag vom ${formatStamp(p.createdAt)} jetzt melden`" :disabled="busy || pending" @click="act(() => adminApi.discordInstagramPost(p.id), 'Beitrag gemeldet')">Jetzt melden</button>
          </li>
        </ul>
        <p v-if="status.posts.length" class="muted">„Jetzt melden“ schickt auch einen älteren Beitrag, mit Kanal, Text und Benachrichtigung wie gespeichert.</p>
      </template>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !ready || !saved.on || !status?.account || pending" @click="act(adminApi.discordInstagramCheck)">Jetzt nachsehen</button></div>
    </section>
  </div>
</template>

<style scoped>
.error { color: #ff8a8e; }
.guide summary { cursor: pointer; font-weight: 600; }
.guide ol { display: grid; gap: 0.5rem; padding-left: 1.25rem; }
.posts { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.6rem; }
.posts li { display: flex; align-items: center; gap: 0.75rem; }
.posts li div { flex: 1; display: grid; min-width: 0; }
.posts li a { color: inherit; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.posts li .btn { flex: none; }
</style>
