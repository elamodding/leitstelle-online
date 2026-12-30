<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import SiteShell from '@/site/SiteShell.vue'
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
</script>

<template>
  <SiteShell v-model:words="words" name="Forum" search="Forum durchsuchen" :game="info?.game">
    <template v-if="info" #actions>
      <template v-if="info.me"><b class="me">{{ info.me.name }}</b><button class="btn btn-small" @click="attempt(signOut, 'Abgemeldet.')">Abmelden</button></template>
      <button v-else class="btn btn-primary" @click="signIn">Anmelden</button>
    </template>
    <PageProblem v-if="offline" :problem="{ status: 0, text: 'Der Server ist gerade nicht erreichbar.' }" @retry="start" />
    <template v-else-if="info">
      <p v-if="!info.open" class="sheet closed">Das Forum ist für Spieler geschlossen, zurzeit sieht es nur das Team.</p>
      <div v-if="info.me?.locked && info.game" class="sheet closed locked">
        <span>Zum Moderieren fehlt noch dein Code: Öffne das Admin-Panel, bestätige ihn dort und melde dich hier neu an.</span>
        <a class="btn btn-small" :href="`${info.game}/admin`" target="_blank" rel="noopener">Admin-Panel öffnen</a>
        <button class="btn btn-small" @click="signIn">Neu anmelden</button>
      </div>
      <HomePage v-if="route.name === 'home'" />
      <BoardView v-else-if="route.name === 'board'" :id="route.id" :key="`b${route.id}`" :page="route.page" :write="route.write" :tag="route.tag" />
      <TopicView v-else-if="route.name === 'topic'" :id="route.id" :key="`t${route.id}`" :page="route.page" :post="route.post" />
      <SearchView v-else-if="route.name === 'search'" :q="route.q" />
      <div v-else-if="route.name === 'signIn'" class="sheet sign">
        <template v-if="failed"><h1>Anmeldung nicht möglich</h1><p class="muted">{{ failed }}</p><button class="btn btn-primary" @click="signIn">Noch einmal versuchen</button></template>
        <p v-else class="muted">Du wirst angemeldet …</p>
      </div>
      <PageProblem v-else :problem="{ status: 404, text: 'Diese Seite gibt es nicht.' }" />
    </template>
  </SiteShell>
  <p v-if="notice.text" class="notice" :class="{ bad: notice.bad }" role="status">{{ notice.text }}</p>
</template>

<style scoped>
.me { max-width: 180px; overflow: hidden; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.closed { margin-bottom: 14px; padding: 10px 14px; border-color: var(--brand-red); }
.locked { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.locked span { flex: 1 1 260px; }
.sign { display: grid; justify-items: center; gap: 12px; padding: 48px 20px; text-align: center; }
.notice { position: fixed; bottom: 20px; left: 50%; z-index: 10; max-width: min(560px, calc(100vw - 32px)); padding: 10px 16px; transform: translateX(-50%); background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: var(--shadow); color: #fff; }
.bad { border-color: var(--brand-red); }
</style>
