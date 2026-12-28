<script setup lang="ts">
import { computed, onScopeDispose, ref, watchEffect } from 'vue'
import PageLinks from '@/site/PageLinks.vue'
import PageProblem from '@/site/PageProblem.vue'
import { left, newsGet, title, useLoad, when } from './news'
import { listPath } from './router'
import type { Entry, Info, Listing } from './types'

const props = defineProps<{ info: Info; kind: string; page: number }>()
const { data, problem, reload } = useLoad(() => [props.kind, props.page], () => newsGet<Listing>(`/liste?art=${props.kind}&seite=${props.page}`))
const part = computed(() => props.info.kinds.find((k) => k.key === props.kind))
watchEffect(() => title(part.value?.title))
const label = (e: Entry) => props.info.kinds.find((k) => e.path.startsWith(`/${k.key}/`))?.one ?? ''
/** Laufende und kommende Events stehen oben im Kasten, in der Liste aller Meldungen dann nicht noch einmal. */
const current = computed(() => (props.page === 1 && (!props.kind || props.kind === 'events') ? props.info.now : []))
const rows = computed(() => data.value?.entries.filter((e) => !current.value.some((c) => c.path === e.path)) ?? [])

const now = ref(Date.now())
const clock = setInterval(() => { now.value = Date.now() }, 30_000)
onScopeDispose(() => clearInterval(clock))
</script>

<template>
  <h1>{{ part?.title ?? 'Leitstelle-Live News' }}</h1>
  <p class="muted intro">{{ part?.about ?? 'Was im Spiel neu ist, welche Events laufen und was das Team zu sagen hat.' }}</p>
  <div v-if="current.length" class="events">
    <a v-for="e in current" :key="e.path" class="sheet event" :class="{ running: e.phase === 'RUNNING' }" :href="e.path">
      <span class="state">{{ e.phase === 'RUNNING' ? 'Event läuft' : 'Event kommt' }}</span><span class="muted">{{ left(e, now) }}</span>
      <b>{{ e.title }}</b>
      <span class="teaser">{{ e.teaser }}</span>
      <small class="muted">{{ when(e) }}</small>
    </a>
  </div>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data">
    <ul v-if="rows.length" class="list">
      <li v-for="e in rows" :key="e.path">
        <a :href="e.path" :class="{ pictured: e.image }">
          <span class="meta"><time v-if="e.at" :datetime="e.at">{{ when(e) }}</time><span v-if="!kind" class="badge">{{ label(e) }}</span><span v-if="e.pinned" class="badge team">Angeheftet</span></span>
          <h2>{{ e.title }}</h2>
          <p>{{ e.teaser }}</p>
          <img v-if="e.image" :src="e.image" alt="" loading="lazy" />
        </a>
      </li>
    </ul>
    <p v-if="!rows.length && !current.length" class="sheet none muted">Hier steht noch nichts.</p>
    <PageLinks :page="data.page" :pages="data.pages" :to="(p) => listPath(kind, p)" />
  </template>
</template>

<style scoped>
h1 { font-size: 34px; }
.intro { margin: 6px 0 20px; }
.events { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: 12px; margin-bottom: 22px; }
.event { display: grid; grid-template-columns: auto 1fr; gap: 4px 10px; align-content: start; padding: 14px 16px; color: inherit; text-decoration: none; }
.event:hover { border-color: var(--brand-red); }
.event > :nth-child(n + 3) { grid-column: 1 / -1; }
.event b { font: 700 24px/1.15 var(--font-head); }
.state { font-weight: 600; }
.running { border-left: 4px solid var(--brand-red); }
.list { margin: 0 0 22px; padding: 0; border-top: 1px solid var(--line); list-style: none; }
.list li { border-bottom: 1px solid var(--line); }
.list a { display: block; padding: 16px 0; color: inherit; text-decoration: none; }
.list a:hover h2 { text-decoration: underline; text-decoration-thickness: 2px; text-underline-offset: 3px; }
.meta { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 10px; color: var(--text-muted); font-size: 14px; }
.list h2 { margin: 3px 0 4px; font-size: 24px; line-height: 1.15; overflow-wrap: anywhere; }
.list p { max-width: 720px; }
.pictured { display: grid !important; grid-template: auto auto 1fr / 1fr 240px; gap: 0 20px; }
.pictured > * { grid-column: 1; }
.pictured img { grid-area: 1 / 2 / span 3 / span 1; width: 100%; aspect-ratio: 16 / 9; border-radius: var(--radius); object-fit: cover; }
.none { margin-bottom: 20px; padding: 24px; text-align: center; }
@media (max-width: 600px) {
  .pictured { grid-template: none / 1fr !important; }
  .pictured img { grid-area: auto; margin-top: 10px; }
}
</style>
