<script setup lang="ts">
import { formatNumber } from '@/lib/format'
import { api, attempt, info, when } from './forum'
import PageProblem from './PageProblem.vue'
import { pathTo } from './router'
import TopicList from './TopicList.vue'
import type { Home } from './types'
import { usePage } from './usePage'

const { data, problem, reload } = usePage(() => 0, () => api<Home>('GET', ''))
const readAll = () => attempt(() => api('POST', '/read').then(reload), 'Alles als gelesen markiert.')
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data">
    <header class="head">
      <div>
        <h1>Forum</h1>
        <p class="muted">Fragen, Ideen und Austausch rund um Leitstelle-Live. {{ formatNumber(data.topics) }} {{ data.topics === 1 ? 'Thema' : 'Themen' }}, {{ formatNumber(data.posts) }} {{ data.posts === 1 ? 'Beitrag' : 'Beiträge' }}.</p>
      </div>
      <button v-if="info?.me && data.boards.some((b) => b.unread)" class="btn" @click="readAll">Alles gelesen</button>
    </header>
    <ul class="boards sheet">
      <li v-for="b in data.boards" :key="b.id">
        <div class="about">
          <h2><a class="plain" :href="pathTo('bereich', b.id, b.name)">{{ b.name }}</a> <a v-if="b.unread" class="badge team" :href="pathTo('bereich', b.id, b.name)" :title="`${b.unread} Themen mit neuen Beiträgen`">{{ b.unread }} neu</a></h2>
          <p v-if="b.description" class="muted">{{ b.description }}</p>
        </div>
        <span class="count muted">{{ formatNumber(b.topics) }} {{ b.topics === 1 ? 'Thema' : 'Themen' }}<small>{{ formatNumber(b.posts) }} {{ b.posts === 1 ? 'Beitrag' : 'Beiträge' }}</small></span>
        <a v-if="b.latest" class="latest plain" :href="pathTo('thema', b.latest.id, b.latest.title, { beitrag: b.latest.lastPost || undefined })">
          <span>{{ b.latest.title }}</span><small class="muted">{{ b.latest.lastAuthor?.name ?? b.latest.author.name }}, {{ when(b.latest.lastAt) }}</small>
        </a>
        <span v-else class="latest muted">Noch kein Thema</span>
      </li>
    </ul>
    <p v-if="!data.boards.length" class="sheet empty">Das Team hat noch keine Bereiche angelegt.</p>
    <template v-if="data.latest.length">
      <h2 class="sub">Zuletzt geschrieben</h2>
      <TopicList :topics="data.latest" board />
    </template>
  </template>
</template>

<style scoped>
.head { display: flex; flex-wrap: wrap; align-items: end; justify-content: space-between; gap: 12px; margin-bottom: 16px; }
h1 { font-size: 32px; line-height: 1.1; }
.boards { margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: minmax(0, 1fr) 110px 260px; align-items: center; gap: 16px; padding: 14px 16px; border-top: 1px solid var(--line); }
li:first-child { border-top: 0; }
li:hover { background: var(--surface-2); }
h2 { font-size: 20px; }
.count { font-size: 14px; font-variant-numeric: tabular-nums; }
small { display: block; font-size: 13px; }
.latest { min-width: 0; font-size: 14px; }
.latest span, .latest small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sub { margin: 28px 0 10px; font-size: 22px; }
@media (max-width: 800px) {
  li { grid-template-columns: minmax(0, 1fr) auto; gap: 6px 14px; }
  .latest { grid-column: 1 / -1; }
  .count { text-align: right; }
}
</style>
