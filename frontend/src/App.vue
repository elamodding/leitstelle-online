<script setup lang="ts">
import { defineAsyncComponent, onMounted, ref, watch, watchEffect } from 'vue'
import AuthPage from './components/AuthPage.vue'
import Dashboard from './components/Dashboard.vue'
import DiscordGate from './components/DiscordGate.vue'
import HolidayFall from './components/HolidayFall.vue'
import MessagePage from './components/MessagePage.vue'
import ToastList from './components/ToastList.vue'
import UnsubscribePage from './components/UnsubscribePage.vue'
import { rememberInvite } from './creator'
import { discordResult } from './discordLink'
import { answerForum, forumWish, rememberForum } from './forumLogin'
import { externalResult } from './externalLogin'
import { useGame } from './game'
import { motionShown } from './lib/motion'
import { showsFalling } from './lib/quality'
import { snow as falling } from './lib/season'
import { rememberApply } from './lib/application'
import { rememberCode } from './weeklyCode'

/** Der Admin-Bereich wird erst bei Bedarf geladen, Spieler brauchen seinen Code nicht. */
const AdminApp = defineAsyncComponent(() => import('./admin/AdminApp.vue'))
const isAdmin = location.pathname === '/admin' || location.pathname.startsWith('/admin/')
/** Aus dem Link „Newsletter abbestellen“ in einer E-Mail. */
const leaving = ref(isAdmin ? null : new URLSearchParams(location.search).get('newsletter'))

const game = useGame()
function toGame() {
  leaving.value = null
  history.replaceState(history.state, '', location.pathname)
  void game.start()
}
onMounted(() => {
  if (isAdmin || leaving.value !== null) return
  rememberCode(location.search)
  rememberApply(location.search)
  if (rememberInvite(location.search)) {
    const rest = new URLSearchParams(location.search)
    rest.delete('creator')
    history.replaceState(history.state, '', location.pathname + (rest.size ? `?${rest}` : ''))
  }
  const result = discordResult(location.search) ?? externalResult(location.search)
  if (result) {
    game.toast(result.text, result.kind)
    history.replaceState(history.state, '', location.pathname)
  }
  if (rememberForum(location.search)) history.replaceState(history.state, '', location.pathname)
  toForum.value = !!forumWish()
  void game.start()
})
/** Kommt gerade vom Forum, um sich anzumelden. Danach geht es dorthin zurück. */
const toForum = ref(false)
watch(() => game.phase, async (phase) => {
  const wish = toForum.value && (phase === 'game' || phase === 'discord') ? forumWish() : null
  if (!wish) {
    // Zu alt oder schon beantwortet: Dann geht es ganz normal ins Spiel.
    if (phase === 'game' || phase === 'discord') toForum.value = false
    return
  }
  try {
    location.replace(await answerForum(wish, !!game.me && game.me.role !== 'PLAYER'))
  } catch (error) {
    toForum.value = false
    game.toast(error instanceof Error ? error.message : 'Die Anmeldung im Forum hat nicht geklappt.', 'error')
  }
})
watchEffect(() => {
  if (isAdmin) document.title = 'Leitstelle-Live – Verwaltung'
  else document.title = game.phase === 'game' ? 'Leitstelle-Live – Leitstand' : 'Leitstelle-Live'
})
</script>

<template>
  <AdminApp v-if="isAdmin" />
  <UnsubscribePage v-else-if="leaving !== null" :token="leaving" @done="toGame" />
  <MessagePage v-else-if="toForum && (game.phase === 'game' || game.phase === 'discord')" title="Weiter zum Forum">Du wirst dort mit deinem Spielkonto angemeldet.</MessagePage>
  <Dashboard v-else-if="game.phase === 'game'" />
  <AuthPage v-else-if="game.phase === 'login'" @done="game.start" />
  <DiscordGate v-else-if="game.phase === 'discord'" />
  <MessagePage v-else-if="game.phase === 'maintenance'" title="Wartungsarbeiten" retry>
    Leitstelle-Live wird gerade gewartet. Dein Spielstand bleibt erhalten.
  </MessagePage>
  <MessagePage v-else-if="game.phase === 'offline' && game.updating" title="Das Update läuft gerade" retry>
    Es geht gleich von selbst weiter, dein Spielstand bleibt erhalten.
  </MessagePage>
  <MessagePage v-else-if="game.phase === 'offline' && game.crowded" title="Gerade ist viel los" retry>
    Sehr viele Spieler laden das Spiel gleichzeitig. Es geht gleich von selbst weiter, dein Spielstand bleibt erhalten.
  </MessagePage>
  <MessagePage v-else-if="game.phase === 'offline'" title="Keine Verbindung" retry>
    Der Server ist gerade nicht erreichbar. Das Spiel versucht es von selbst weiter.
  </MessagePage>
  <MessagePage v-else title="Verbindung wird aufgebaut" />
  <HolidayFall v-if="!isAdmin && game.holiday?.falling && falling.on.value && motionShown && showsFalling" :holiday="game.holiday.key" />
  <ToastList />
</template>
