<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { adminApi } from '../../../api'
import { useAdmin } from '../../../store'
import type { DiscordArt, DiscordOptions } from '../../../types'
import DiscordEmojis from './DiscordEmojis.vue'

/** Emojis und Sticker, die der Bot selbst hochlädt, und was er am Serverprofil gemacht hat. */
const form = defineModel<DiscordOptions>({ required: true })
const admin = useAdmin()
const state = ref<DiscordArt>()
const busy = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

async function load() {
  clearTimeout(timer)
  state.value = await (state.value ? adminApi.discordArt().catch(() => undefined) : admin.attempt(adminApi.discordArt)) ?? state.value
  if (!closed) timer = setTimeout(load, state.value?.working ? 3_000 : 20_000)
}
async function upload() {
  busy.value = true
  const next = await admin.attempt(adminApi.discordArtUpload)
  busy.value = false
  if (!next) return
  state.value = next
  admin.notify('Der Bot lädt hoch')
  void load()
}
onMounted(load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})
</script>

<template>
  <section class="box">
    <h2>Emojis, Sticker und Profil</h2>
    <label class="check"><input v-model="form.look.emojis" type="checkbox" /> Der Bot lädt 500 Emojis zum Spiel hoch, 250 davon bewegt</label>
    <label class="check"><input v-model="form.look.stickers" type="checkbox" /> Der Bot lädt 59 Sticker hoch</label>
    <label class="check"><input v-model="form.look.icons" type="checkbox" /> In den Nachrichten des Bots stehen diese Emojis statt der normalen</label>
    <template v-if="state">
      <template v-for="(p, label) in { Emojis: state.emojis, Sticker: state.stickers }" :key="label">
        <div v-if="p.on">
          <p>{{ label }}: {{ formatNumber(p.done) }} von {{ formatNumber(p.all) }} auf dem Server</p>
          <progress :value="p.done" :max="p.all" :aria-label="`${label}: ${p.done} von ${p.all}`" />
          <p v-if="p.full" class="muted">Mehr Plätze sind auf dem Server nicht frei. Werden welche frei, kommt der Rest von selbst nach.</p>
          <p v-if="p.missing" class="muted">Auf Discord gelöscht und deshalb weggelassen: {{ formatNumber(p.missing) }}. „Jetzt hochladen“ holt alles zurück.</p>
        </div>
      </template>
      <ul v-if="state.notes.length" class="notes"><li v-for="note in state.notes" :key="note">{{ note }}</li></ul>
      <p class="muted">{{ state.working ? 'Der Bot arbeitet gerade.' : state.checkedAt ? `Zuletzt geprüft: ${formatDateTime(state.checkedAt)}` : 'Der Bot beginnt wenige Minuten nach dem Start.' }}</p>
      <button type="button" class="btn" :disabled="busy || state.working" @click="upload">Jetzt hochladen</button>
    </template>
    <p class="muted">Das Wichtigste kommt zuerst. Discord bremst das Hochladen vieler Emojis, bis alle da sind, kann es deshalb einige Stunden dauern. Eure eigenen Emojis und Sticker rührt der Bot nicht an.</p>
    <p class="muted">Bei Boost-Level 3 hat ein Server Platz für 250 feste und 250 bewegte Emojis und 60 Sticker. Fehlt ein Emoji auf dem Server, schreibt der Bot an seiner Stelle das normale. Namen von Kanälen und Rollen zeigen bei Discord immer nur normale Emojis.</p>
    <DiscordEmojis :done="state?.emojis.done" />
  </section>
</template>

<style scoped>
.box p { margin: 0; }
.notes { display: grid; gap: 4px; margin: 0; padding-left: 20px; }
progress { accent-color: var(--brand-red); height: 10px; width: 100%; }
</style>
