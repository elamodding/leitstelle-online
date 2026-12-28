<script setup lang="ts">
import { onMounted, ref } from 'vue'
import PageProblem from '@/site/PageProblem.vue'
import SiteShell from '@/site/SiteShell.vue'
import ListView from './ListView.vue'
import { info, loadInfo } from './news'
import { route } from './router'
import StoryView from './StoryView.vue'

const offline = ref(false)
async function start() {
  offline.value = false
  try { await loadInfo() } catch { offline.value = true }
}
onMounted(start)
const current = (key: string) => 'kind' in route.value && route.value.kind === key
</script>

<template>
  <SiteShell name="News" :game="info?.game">
    <template v-if="info" #actions>
      <a v-if="info.forum" class="btn btn-quiet" :href="info.forum">Forum</a>
      <a v-if="info.wiki" class="btn btn-quiet" :href="info.wiki">Wiki</a>
    </template>
    <template #foot><a href="/feed.xml" target="_blank" title="Neue Meldungen in einem Feedreader abonnieren">RSS-Feed</a></template>
    <PageProblem v-if="offline" :problem="{ status: 0, text: 'Der Server ist gerade nicht erreichbar.' }" @retry="start" />
    <PageProblem v-else-if="info && !info.open" :problem="{ status: 403, text: 'Die News-Seite ist zurzeit geschlossen.' }" />
    <template v-else-if="info">
      <nav class="kinds" aria-label="Bereiche">
        <a href="/" :class="{ now: current('') }">Alles</a>
        <a v-for="k in info.kinds" :key="k.key" :href="`/${k.key}`" :class="{ now: current(k.key) }">{{ k.title }}</a>
      </nav>
      <ListView v-if="route.name === 'list'" :info="info" :kind="route.kind" :page="route.page" />
      <StoryView v-else-if="route.name === 'page'" :info="info" :kind="route.kind" :name="route.key" />
      <PageProblem v-else :problem="{ status: 404, text: 'Diese Seite gibt es nicht.' }" />
    </template>
  </SiteShell>
</template>

<style scoped>
.kinds { display: flex; gap: 2px 20px; margin-bottom: 22px; overflow-x: auto; border-bottom: 1px solid var(--line); }
.kinds a { padding: 6px 0 8px; border-bottom: 3px solid transparent; color: var(--text-muted); font: 700 18px/1.2 var(--font-head); text-decoration: none; white-space: nowrap; }
.kinds a:hover { color: #fff; }
.kinds .now { border-color: var(--brand-red); color: #fff; }
</style>
