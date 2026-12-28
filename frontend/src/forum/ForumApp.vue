<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import logo from '@branding/logo.png'
import UiIcon from '@/components/UiIcon.vue'
import BoardView from './BoardView.vue'
import { attempt, finishSignIn, info, loadInfo, notice, now, reason, signIn, signOut } from './forum'
import HomePage from './HomePage.vue'
import PageProblem from './PageProblem.vue'
import { go, route } from './router'
import SearchView from './SearchView.vue'
import TopicView from './TopicView.vue'

const words = ref('')
const failed = ref('')
const offline = ref(false)
watch(route, (r) => {
  words.value = r.name === 'search' ? r.q : ''
  if (r.name === 'home') document.title = 'Leitstelle-Live Forum'
}, { immediate: true })

async function start() {
  offline.value = false
  try { await loadInfo() } catch { offline.value = true; return }
  const r = route.value
  if (r.name !== 'signIn') return
  try {
    await finishSignIn(r.code, r.state)
    go(r.next, true)
  } catch (error) { failed.value = reason(error) }
}
onMounted(start)
setInterval(() => { now.value = Date.now() }, 30_000)
const search = () => { if (words.value.trim()) go(`/suche?q=${encodeURIComponent(words.value.trim())}`) }
</script>

<template>
  <header class="bar">
    <div class="wrap">
      <a class="brand" href="/" aria-label="Leitstelle-Live Forum, Übersicht"><img :src="logo" alt="Leitstelle-Live" /><span>Forum</span></a>
      <form role="search" @submit.prevent="search"><input v-model="words" class="input" type="search" maxlength="100" placeholder="Forum durchsuchen" aria-label="Forum durchsuchen" /><button class="btn" aria-label="Suchen"><UiIcon name="search" :size="16" /></button></form>
      <div v-if="info" class="actions">
        <a v-if="info.game" class="btn btn-quiet game" :href="info.game">Zum Spiel</a>
        <template v-if="info.me"><b class="me">{{ info.me.name }}</b><button class="btn btn-small" @click="attempt(signOut, 'Abgemeldet.')">Abmelden</button></template>
        <button v-else class="btn btn-primary" @click="signIn">Anmelden</button>
      </div>
    </div>
  </header>
  <main class="wrap">
    <PageProblem v-if="offline" :problem="{ status: 0, text: 'Der Server ist gerade nicht erreichbar.' }" @retry="start" />
    <template v-else-if="info">
      <p v-if="!info.open" class="sheet closed">Das Forum ist für Spieler geschlossen, zurzeit sieht es nur das Team.</p>
      <div v-if="info.me?.locked && info.game" class="sheet closed locked">
        <span>Zum Moderieren fehlt noch dein Code: Öffne das Admin-Panel, bestätige ihn dort und melde dich hier neu an.</span>
        <a class="btn btn-small" :href="`${info.game}/admin`" target="_blank" rel="noopener">Admin-Panel öffnen</a>
        <button class="btn btn-small" @click="signIn">Neu anmelden</button>
      </div>
      <HomePage v-if="route.name === 'home'" />
      <BoardView v-else-if="route.name === 'board'" :id="route.id" :key="`b${route.id}`" :page="route.page" :write="route.write" />
      <TopicView v-else-if="route.name === 'topic'" :id="route.id" :key="`t${route.id}`" :page="route.page" :post="route.post" />
      <SearchView v-else-if="route.name === 'search'" :q="route.q" />
      <div v-else-if="route.name === 'signIn'" class="sheet sign">
        <template v-if="failed"><h1>Anmeldung nicht möglich</h1><p class="muted">{{ failed }}</p><button class="btn btn-primary" @click="signIn">Noch einmal versuchen</button></template>
        <p v-else class="muted">Du wirst angemeldet …</p>
      </div>
      <PageProblem v-else :problem="{ status: 404, text: 'Diese Seite gibt es nicht.' }" />
    </template>
  </main>
  <footer v-if="info" class="wrap foot muted">
    <span>Leitstelle-Live, die kostenlose Einsatz-Simulation im Browser</span>
    <template v-if="info.game"><a :href="`${info.game}/`">Spielen</a><a :href="`${info.game}/neuigkeiten`">Neuigkeiten</a></template>
  </footer>
  <p v-if="notice.text" class="notice" :class="{ bad: notice.bad }" role="status">{{ notice.text }}</p>
</template>

<style scoped>
.bar { position: sticky; top: 0; z-index: 5; background: #000; border-bottom: 1px solid var(--line); }
.bar .wrap { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; padding-block: 8px; }
.brand { display: flex; align-items: center; gap: 10px; color: #fff; text-decoration: none; }
.brand img { height: 40px; mix-blend-mode: lighten; }
.brand span { font: 700 22px/1 var(--font-head); }
form { display: flex; flex: 1; gap: 4px; min-width: 180px; max-width: 420px; margin-left: auto; }
.btn :deep(svg) { vertical-align: -3px; }
.me { max-width: 180px; overflow: hidden; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
main { min-height: 70vh; padding-block: 22px 40px; }
.closed { margin-bottom: 14px; padding: 10px 14px; border-color: var(--brand-red); }
.locked { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.locked span { flex: 1 1 260px; }
.sign { display: grid; justify-items: center; gap: 12px; padding: 48px 20px; text-align: center; }
.foot { display: flex; flex-wrap: wrap; gap: 6px 18px; padding-block: 18px; border-top: 1px solid var(--line); font-size: 13px; }
.foot span { margin-right: auto; }
.foot a { color: inherit; }
.notice { position: fixed; bottom: 20px; left: 50%; z-index: 10; max-width: min(560px, calc(100vw - 32px)); padding: 10px 16px; transform: translateX(-50%); background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: var(--shadow); color: #fff; }
.bad { border-color: var(--brand-red); }
@media (max-width: 700px) {
  .brand img { height: 32px; }
  .game { display: none; }
  form { order: 3; flex-basis: 100%; max-width: none; }
  .bar .actions { margin-left: auto; }
}
</style>
