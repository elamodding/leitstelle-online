<script setup lang="ts">
import { defineAsyncComponent, onMounted, watchEffect } from 'vue'
import AuthPage from './components/AuthPage.vue'
import Dashboard from './components/Dashboard.vue'
import DiscordGate from './components/DiscordGate.vue'
import MessagePage from './components/MessagePage.vue'
import ToastList from './components/ToastList.vue'
import { discordResult } from './discordLink'
import { externalResult } from './externalLogin'
import { useGame } from './game'

/** Der Admin-Bereich wird erst bei Bedarf geladen, Spieler brauchen seinen Code nicht. */
const AdminApp = defineAsyncComponent(() => import('./admin/AdminApp.vue'))
const isAdmin = location.pathname === '/admin' || location.pathname.startsWith('/admin/')

const game = useGame()
onMounted(() => {
  if (isAdmin) return
  const result = discordResult(location.search) ?? externalResult(location.search)
  if (result) {
    game.toast(result.text, result.kind)
    history.replaceState(history.state, '', location.pathname)
  }
  void game.start()
})
watchEffect(() => {
  if (isAdmin) document.title = 'Leitstelle-Live – Verwaltung'
  else document.title = game.phase === 'game' ? 'Leitstelle-Live – Leitstand' : 'Leitstelle-Live'
})
</script>

<template>
  <AdminApp v-if="isAdmin" />
  <Dashboard v-else-if="game.phase === 'game'" />
  <AuthPage v-else-if="game.phase === 'login'" @done="game.start" />
  <DiscordGate v-else-if="game.phase === 'discord'" />
  <MessagePage v-else-if="game.phase === 'maintenance'" title="Wartungsarbeiten" retry>
    Leitstelle-Live wird gerade gewartet. Dein Spielstand bleibt erhalten.
  </MessagePage>
  <MessagePage v-else-if="game.phase === 'offline'" title="Keine Verbindung" retry>
    Der Server ist gerade nicht erreichbar.
  </MessagePage>
  <MessagePage v-else title="Verbindung wird aufgebaut" />
  <ToastList />
</template>
