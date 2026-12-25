<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { adminApi } from '../../../api'
import { formatStamp } from '../../../dates'
import { PINGS, splitRole, tiktokName } from '../../../discord'
import { useAdmin } from '../../../store'
import type { DiscordOptions, DiscordTikTok } from '../../../types'

/** Meldungen über neue Videos des offiziellen TikTok-Accounts. */
const form = defineModel<DiscordOptions>({ required: true })
const props = defineProps<{ ready: boolean; saved: DiscordOptions['tiktok'] }>()
const admin = useAdmin()
const status = ref<DiscordTikTok>()
const link = ref('')
const busy = ref(false)
const pending = computed(() => JSON.stringify(form.value.tiktok) !== JSON.stringify(props.saved))
/** Ein gelöschter Kanal bleibt sichtbar, sonst stünde das Feld leer da. */
const gone = computed(() => form.value.tiktok.channel !== '' && !status.value?.channels.some((c) => c.id === form.value.tiktok.channel))

async function act(action: () => Promise<DiscordTikTok>, message?: string) {
  busy.value = true
  const next = await admin.attempt(action)
  busy.value = false
  if (!next) return false
  status.value = next
  if (message) admin.notify(message)
  return true
}
const load = () => act(adminApi.discordTikTok)
onMounted(load)
watch(() => [props.ready, JSON.stringify(props.saved)], load)
async function send() {
  if (await act(() => adminApi.discordTikTokPost(link.value), 'Video gemeldet')) link.value = ''
}
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Neue Videos melden</h2>
      <label class="check"><input v-model="form.tiktok.on" type="checkbox" /> Neue TikToks auf Discord melden</label>
      <label class="field">TikTok-Account
        <input :value="form.tiktok.account" class="input" maxlength="120" placeholder="@name oder Link zum Profil" autocomplete="off" spellcheck="false" :required="form.tiktok.on" @change="form.tiktok.account = tiktokName(($event.target as HTMLInputElement).value)" />
      </label>
      <p class="muted">Der Account muss öffentlich sein. Ein Zugang zu TikTok ist nicht nötig.</p>
      <label class="field">Kanal
        <select v-model="form.tiktok.channel" class="input">
          <option value="">Eigener Kanal „tiktok“</option>
          <option v-for="c in status?.channels" :key="c.id" :value="c.id">{{ c.name }}</option>
          <option v-if="gone" :value="form.tiktok.channel">Nicht gefundener Kanal</option>
        </select>
      </label>
      <label class="field">Benachrichtigen
        <select v-model="form.tiktok.ping" class="input">
          <option value="">Niemanden</option>
          <option v-for="key in PINGS" :key="key" :value="key">Rolle {{ splitRole(form.roleNames[key] ?? key).name }}</option>
          <option value="here">@here, alle, die online sind</option>
          <option value="everyone">@everyone, alle</option>
        </select>
      </label>
      <p v-if="['here', 'everyone'].includes(form.tiktok.ping) && status && !status.everyone && ready" class="error">Dem Bot fehlt in Discord das Recht „Alle erwähnen“. Bis dahin benachrichtigt er niemanden.</p>
      <label class="field">Text <textarea v-model="form.tiktok.text" class="input" rows="6" maxlength="1500" required /></label>
      <p class="muted">{titel} ist die Beschreibung des Videos, {account} der Name. Vorschaubild und Knopf zum Video kommen von selbst dazu.</p>
      <label class="field">Nachsehen alle … Minuten <input v-model.number="form.tiktok.minutes" class="input" type="number" min="5" max="1440" required /></label>
      <p class="muted">Den eigenen Kanal und die Rolle für die Benachrichtigung legt „Bot und Aufbau“ mit „Nur ergänzen“ an. Gemeldet werden nur Videos, die nach dem Einschalten entstehen.</p>
    </section>

    <section class="box">
      <h2>Stand</h2>
      <p v-if="!saved.on" class="muted">Die Meldungen sind aus.</p>
      <p v-else-if="!ready" class="muted">Der Bot ist nicht verbunden.</p>
      <template v-else-if="status">
        <p v-if="status.error" class="error" role="alert">{{ status.error }}</p>
        <p class="muted">{{ status.checkedAt ? `Zuletzt gelesen: ${formatStamp(status.checkedAt)}` : 'Noch nicht nachgesehen.' }}</p>
        <ul v-if="status.videos.length" class="videos">
          <li v-for="v in status.videos" :key="v.id">
            <a :href="v.link" target="_blank" rel="noopener noreferrer">{{ v.title || 'Ohne Beschreibung' }}</a>
            <span class="muted">{{ formatStamp(v.createdAt) }}<template v-if="v.posted">, gemeldet</template></span>
          </li>
        </ul>
      </template>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !ready || !saved.on || pending" @click="act(adminApi.discordTikTokCheck, 'Nachgesehen')">Jetzt nachsehen</button></div>
      <h3>Video von Hand melden</h3>
      <label class="field">Link zum Video <input v-model="link" class="input" maxlength="300" placeholder="https://www.tiktok.com/@name/video/…" @keydown.enter.prevent="link && ready && !busy && !pending && send()" /></label>
      <p class="muted">Für ältere Videos oder wenn TikTok dem Bot gerade keine Liste gibt. Kanal, Text und Benachrichtigung wie gespeichert.</p>
      <div class="actions"><button type="button" class="btn" :disabled="busy || !ready || !link || pending" @click="send">Jetzt melden</button></div>
    </section>
  </div>
</template>

<style scoped>
.error { color: #ff8a8e; }
.videos { list-style: none; margin: 0; padding: 0; display: grid; gap: 0.5rem; }
.videos li { display: grid; min-width: 0; }
.videos a { color: inherit; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
