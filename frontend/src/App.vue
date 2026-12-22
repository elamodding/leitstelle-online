<script setup lang="ts">
import { onMounted, watchEffect } from 'vue'
import AuthPage from './components/AuthPage.vue'
import Dashboard from './components/Dashboard.vue'
import MessagePage from './components/MessagePage.vue'
import ToastList from './components/ToastList.vue'
import { useGame } from './game'

const game = useGame()
onMounted(game.start)
watchEffect(() => {
  document.title = game.phase === 'game' ? 'Leitstelle-Live – Leitstand' : 'Leitstelle-Live'
})
</script>

<template>
  <Dashboard v-if="game.phase === 'game'" />
  <AuthPage v-else-if="game.phase === 'login'" />
  <MessagePage v-else-if="game.phase === 'maintenance'" title="Wartungsarbeiten" retry>
    Leitstelle-Live wird gerade gewartet. Dein Spielstand bleibt erhalten.
  </MessagePage>
  <MessagePage v-else-if="game.phase === 'offline'" title="Keine Verbindung" retry>
    Der Server ist gerade nicht erreichbar.
  </MessagePage>
  <MessagePage v-else title="Verbindung wird aufgebaut" />
  <ToastList />
</template>
