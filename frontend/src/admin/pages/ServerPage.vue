<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ApiError } from '@/lib/api'
import { adminApi } from '../api'
import { useAdmin } from '../store'
import type { ServerState } from '../types'
import AiSetup from './server/AiSetup.vue'
import DiscordSetup from './server/DiscordSetup.vue'
import LoginSetup from './server/LoginSetup.vue'
import SearchSetup from './server/SearchSetup.vue'
import MailSetup from './server/MailSetup.vue'
import ServerAddress from './server/ServerAddress.vue'
import ServerLoad from './server/ServerLoad.vue'
import ServerLogs from './server/ServerLogs.vue'
import ServerPower from './server/ServerPower.vue'
import ServerUpdate from './server/ServerUpdate.vue'
import ServerView from './server/ServerView.vue'
import TaskReport from './system/TaskReport.vue'

/** Alles, was sonst nur die Konsole des Servers kann. */
const TABS = [
  { key: 'dienste', label: 'Dienste' }, { key: 'auslastung', label: 'Auslastung' }, { key: 'ki', label: 'KI' }, { key: 'discord', label: 'Discord' }, { key: 'mail', label: 'E-Mail' }, { key: 'anmeldung', label: 'Anmeldung' }, { key: 'update', label: 'Updates' },
  { key: 'adresse', label: 'Domain und HTTPS' }, { key: 'google', label: 'Google' }, { key: 'leistung', label: 'Speicher und Straßendaten' },
  { key: 'protokolle', label: 'Protokolle' },
]
const PAUSE_MS = 5_000
const admin = useAdmin()
const state = ref<ServerState>()
const offline = ref(false)
/** Version beim Öffnen der Seite. Danach passt die geladene Oberfläche nicht mehr zum Server. */
const opened = ref<string>()
const tab = computed(() => TABS.find((t) => t.key === admin.id)?.key ?? 'dienste')
const available = computed(() => state.value?.tasks.available ?? false)
const busy = computed(() => offline.value || !available.value || (state.value?.tasks.busy ?? true))
let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

/** Ein Neustart des Spiels ist hier nichts Ungewöhnliches, deshalb keine Fehlermeldung bei jedem Versuch. */
async function load() {
  clearTimeout(timer)
  try {
    if (!document.hidden) {
      const answer = await adminApi.server()
      // Bleibt eine Auskunft aus, gilt die letzte weiter. Sonst verschwänden halb ausgefüllte Formulare.
      state.value = { ...answer, server: answer.server ?? state.value?.server }
    }
    offline.value = false
    opened.value ??= state.value?.version
  } catch (e) {
    if (e instanceof ApiError && [401, 403, 428].includes(e.status)) await admin.attempt(() => Promise.reject(e))
    else offline.value = true
  }
  clearTimeout(timer)
  if (!closed) timer = setTimeout(load, PAUSE_MS)
}
onMounted(load)
onBeforeUnmount(() => {
  closed = true
  clearTimeout(timer)
})

async function order(action: () => Promise<unknown>) {
  if (await admin.run('Auftrag erteilt', action)) await load()
}
const reload = () => location.reload()
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Server und KI</h1></div>
    <p v-if="offline" class="box" role="status">Der Server antwortet gerade nicht. Bei einem Neustart oder Update ist das normal, die Seite versucht es weiter.</p>
    <p v-if="opened && state && state.version !== opened" class="box" role="status">Version {{ state.version }} läuft. <button class="btn btn-small" @click="reload">Seite neu laden</button></p>
    <template v-if="state">
      <p v-if="!available" class="box">Auf diesem Server fehlt der Dienst für Aufträge. Führe dort einmal den Installer mit --repair aus, danach geht alles von hier.</p>
      <div v-else-if="state.tasks.status?.task" class="box">
        <TaskReport :tasks="state.tasks" />
        <p v-if="state.tasks.busy && tab !== 'protokolle'"><button type="button" class="link" @click="admin.go('server', 'protokolle')">Ausgabe ansehen</button></p>
      </div>
      <div class="tabbar">
        <button v-for="t in TABS" :key="t.key" type="button" :aria-pressed="tab === t.key" @click="admin.go('server', t.key)">{{ t.label }}</button>
      </div>
      <AiSetup v-if="tab === 'ki'" />
      <DiscordSetup v-else-if="tab === 'discord'" />
      <MailSetup v-else-if="tab === 'mail'" />
      <SearchSetup v-else-if="tab === 'google'" />
      <LoginSetup v-else-if="tab === 'anmeldung'" />
      <ServerLoad v-else-if="tab === 'auslastung'" :facts="state.server" />
      <ServerUpdate v-else-if="tab === 'update'" :version="state.version" :busy="busy" :available="available" :planned-at="state.plannedAt" @start="order(adminApi.updateServer)" @changed="load" />
      <ServerLogs v-else-if="tab === 'protokolle'" :running="state.tasks.busy" />
      <p v-else-if="!state.server" class="muted">Der Server gibt gerade keine Auskunft.</p>
      <ServerView v-else-if="tab === 'dienste'" :state="state" :facts="state.server" :busy="busy" @restart="order(adminApi.restartServer)" />
      <ServerAddress v-else-if="tab === 'adresse'" :facts="state.server" :busy="busy" @save="(v) => order(() => adminApi.setupServer(v))" />
      <ServerPower
        v-else :facts="state.server" :busy="busy" @memory="(app, routing) => order(() => adminApi.setMemory(app, routing))"
        @region="(url) => order(() => adminApi.rebuildRouting(url))"
      />
    </template>
  </section>
</template>
