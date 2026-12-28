<script setup lang="ts">
import { nextTick, onMounted, ref, useTemplateRef, watch } from 'vue'
import PageProblem from '@/site/PageProblem.vue'
import SiteShell from '@/site/SiteShell.vue'
import EntryView from './EntryView.vue'
import HomePage from './HomePage.vue'
import ListView from './ListView.vue'
import { route } from './router'
import SearchView from './SearchView.vue'
import { info, loadInfo, title } from './wiki'

const words = ref('')
const offline = ref(false)
watch(route, (r) => {
  words.value = r.name === 'search' ? r.q : ''
  if (r.name === 'home') title()
}, { immediate: true })
async function start() {
  offline.value = false
  try { await loadInfo() } catch { offline.value = true }
}
onMounted(start)

// Auf dem Handy passen nicht alle Bereiche nebeneinander, der offene soll zu sehen sein.
const sections = useTemplateRef('sections')
watch([route, info], () => nextTick(() => {
  const now = sections.value?.querySelector<HTMLElement>('.now')
  if (now) sections.value!.scrollLeft = now.offsetLeft - (sections.value!.clientWidth - now.offsetWidth) / 2
}))
</script>

<template>
  <SiteShell v-model:words="words" name="Wiki" search="Wiki durchsuchen" :game="info?.game">
    <template v-if="info?.forum" #actions><a class="btn btn-quiet" :href="info.forum">Forum</a></template>
    <PageProblem v-if="offline" :problem="{ status: 0, text: 'Der Server ist gerade nicht erreichbar.' }" @retry="start" />
    <PageProblem v-else-if="info && !info.open" :problem="{ status: 403, text: 'Das Wiki ist zurzeit geschlossen.' }" />
    <template v-else-if="info">
      <nav v-if="route.name !== 'home'" ref="sections" class="sections" aria-label="Bereiche">
        <a v-for="s in info.sections" :key="s.key" :href="`/${s.key}`" :class="{ now: 'section' in route && route.section === s.key }">{{ s.title }}</a>
      </nav>
      <HomePage v-if="route.name === 'home'" :info="info" />
      <SearchView v-else-if="route.name === 'search'" :q="route.q" />
      <ListView v-else-if="route.name === 'list'" :key="route.section" :section="route.section" :filter="route.filter" />
      <EntryView v-else-if="route.name === 'page'" :section="route.section" :name="route.key" />
      <PageProblem v-else :problem="{ status: 404, text: 'Diese Seite gibt es nicht.' }" />
    </template>
  </SiteShell>
</template>

<style scoped>
.sections { position: relative; display: flex; gap: 2px 18px; margin-bottom: 20px; overflow-x: auto; border-bottom: 1px solid var(--line); }
.sections a { padding: 6px 0 8px; border-bottom: 3px solid transparent; color: var(--text-muted); font: 700 17px/1.2 var(--font-head); text-decoration: none; white-space: nowrap; }
.sections a:hover { color: #fff; }
.sections .now { border-color: var(--brand-red); color: #fff; }
</style>
