<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import SaveBar from '../../components/SaveBar.vue'
import { useAdmin } from '../../store'
import type { DiscordOptions, DiscordState } from '../../types'
import DiscordAway from './discord/DiscordAway.vue'
import DiscordCodes from './discord/DiscordCodes.vue'
import DiscordConnect from './discord/DiscordConnect.vue'
import DiscordGiveaways from './discord/DiscordGiveaways.vue'
import DiscordGuard from './discord/DiscordGuard.vue'
import DiscordLife from './discord/DiscordLife.vue'
import DiscordLook from './discord/DiscordLook.vue'
import DiscordMembers from './discord/DiscordMembers.vue'
import DiscordPortal from './discord/DiscordPortal.vue'
import DiscordQuestions from './discord/DiscordQuestions.vue'
import DiscordRestore from './discord/DiscordRestore.vue'
import DiscordRights from './discord/DiscordRights.vue'
import DiscordStructure from './discord/DiscordStructure.vue'
import DiscordInstagram from './discord/DiscordInstagram.vue'
import DiscordTikTok from './discord/DiscordTikTok.vue'

/** Verwaltung des Discord-Bots. Alle Einstellungen teilen sich ein Formular, die Unterseiten zeigen je einen Teil davon. */
const PAGES = [
  { key: 'bot', label: 'Bot und Aufbau' }, { key: 'portal', label: 'Überblick' }, { key: 'zurueck', label: 'Wiederherstellen' }, { key: 'struktur', label: 'Kanäle und Texte' },
  { key: 'rechte', label: 'Rollen und Rechte' }, { key: 'aussehen', label: 'Aussehen' }, { key: 'mitglieder', label: 'Verknüpfen und Begrüßen' },
  { key: 'leben', label: 'Leben und Spiele' }, { key: 'wochencode', label: 'Wochencode' }, { key: 'erinnerung', label: 'Erinnerung nach Pause' }, { key: 'fragen', label: 'Fragen-Kanal' }, { key: 'gewinne', label: 'Gewinnspiele' }, { key: 'tiktok', label: 'TikTok' }, { key: 'instagram', label: 'Instagram' }, { key: 'moderation', label: 'Moderation' },
] as const
const FAST_MS = 1_500
const SLOW_MS = 10_000

const admin = useAdmin()
const state = ref<DiscordState>()
const form = ref<DiscordOptions>()
const page = ref<(typeof PAGES)[number]['key']>('bot')
const busy = ref(false)
const bot = computed(() => state.value?.bot)
const active = computed(() => bot.value !== undefined && bot.value.status !== 'OFF')
const pages = computed(() => PAGES.filter((p) => !['portal', 'gewinne'].includes(p.key) || bot.value?.server))
const editing = computed(() => page.value !== 'bot' && page.value !== 'portal' && page.value !== 'zurueck' && page.value !== 'gewinne')
const changed = computed(() => JSON.stringify(form.value) !== JSON.stringify(state.value?.options))
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

const copy = (options: DiscordOptions) => JSON.parse(JSON.stringify(options)) as DiscordOptions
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
    form.value = copy(now.options)
    if (now.bot.ready) page.value = 'portal'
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
async function save() {
  const options = form.value
  const sent = JSON.stringify(options)
  if (options && await act(() => adminApi.saveDiscord(options), 'Gespeichert') && state.value) {
    // Was in der Zwischenzeit getippt wurde, bleibt stehen und gilt als noch nicht gespeichert.
    if (JSON.stringify(form.value) === sent) form.value = copy(state.value.options)
  }
}
</script>

<template>
  <div v-if="state && bot && form">
    <div class="tabbar pages">
      <button v-for="p in pages" :key="p.key" type="button" :aria-pressed="page === p.key" @click="page = p.key">{{ p.label }}</button>
    </div>
    <p v-if="changed && !editing" class="box" role="status">Du hast Änderungen noch nicht gespeichert. <button type="button" class="btn btn-small" :disabled="busy" @click="save">Speichern</button></p>
    <DiscordConnect v-if="page === 'bot'" :state="state" :active="active" :busy="busy" :changed="changed" :act="act" />
    <DiscordPortal v-else-if="page === 'portal'" :bot="bot" :names="state.options.roleNames" />
    <DiscordRestore v-else-if="page === 'zurueck'" />
    <DiscordGiveaways v-else-if="page === 'gewinne'" />
    <form v-else class="settings" @submit.prevent="save">
      <DiscordStructure v-if="page === 'struktur'" v-model="form" />
      <DiscordRights v-else-if="page === 'rechte'" v-model="form" :rights="state.rights" :grants="state.grants" />
      <DiscordLook v-else-if="page === 'aussehen'" v-model="form" />
      <DiscordMembers v-else-if="page === 'mitglieder'" v-model="form" :members="!active || bot.members" />
      <DiscordLife v-else-if="page === 'leben'" v-model="form" />
      <DiscordAway v-else-if="page === 'erinnerung'" v-model="form" :ready="bot.status === 'ONLINE' && !!bot.server" :saved="state.options.life.away" />
      <DiscordCodes v-else-if="page === 'wochencode'" v-model="form" :ready="bot.status === 'ONLINE' && !!bot.server" :saved="state.options.life.weeklyCode" />
      <DiscordQuestions v-else-if="page === 'fragen'" v-model="form" />
      <DiscordInstagram v-else-if="page === 'instagram'" v-model="form" :ready="bot.status === 'ONLINE' && !!bot.server" :saved="state.options.instagram" />
      <DiscordTikTok v-else-if="page === 'tiktok'" v-model="form" :ready="bot.status === 'ONLINE' && !!bot.server" :saved="state.options.tiktok" />
      <DiscordGuard v-else v-model="form" :content="!active || bot.content" />
      <SaveBar :changed="changed" :busy="busy" @discard="form = copy(state.options)">
        <button type="button" class="btn" :disabled="busy" @click="form = copy(state.defaults)">Alle Vorgaben eintragen</button>
      </SaveBar>
    </form>
  </div>
</template>

<style scoped>
.settings { display: grid; gap: 14px; }
.settings :deep(p) { margin: 0; }
.pages { margin-bottom: 14px; }
</style>
