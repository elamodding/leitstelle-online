<script setup lang="ts">
import { formatDateTime, formatNumber } from '@/lib/format'
import { when } from './forum'
import { pathTo } from './router'
import TagChip from './TagChip.vue'
import type { Topic } from './types'

/** `board`: Bereich dazuschreiben, wo Themen aus mehreren zusammenstehen. */
defineProps<{ topics: Topic[]; board?: boolean }>()
</script>

<template>
  <ul class="topics sheet">
    <li v-for="t in topics" :key="t.id" :class="{ unread: t.unread }">
      <i class="dot" :title="t.unread ? 'Neue Beiträge' : undefined" />
      <div class="main">
        <a class="title" :href="pathTo('thema', t.id, t.title)">{{ t.title }}</a>
        <span v-if="t.pinned" class="badge">Angepinnt</span> <span v-if="t.closed" class="badge">Geschlossen</span>
        <div v-if="t.tags.length" class="chips"><TagChip v-for="g in t.tags" :key="g.id" :tag="g" /></div>
        <p class="muted">von {{ t.author.name }}<template v-if="board"> in <a class="plain" :href="pathTo('bereich', t.boardId, t.board)">{{ t.board }}</a></template></p>
      </div>
      <span class="count muted">{{ formatNumber(t.replies) }} {{ t.replies === 1 ? 'Antwort' : 'Antworten' }}</span>
      <a class="last plain muted" :href="pathTo('thema', t.id, t.title, { beitrag: t.lastPost || undefined })" :title="`Zum neuesten Beitrag, ${formatDateTime(t.lastAt)} Uhr`">
        {{ when(t.lastAt) }}<small v-if="t.replies && t.lastAuthor">{{ t.lastAuthor.name }}</small>
      </a>
    </li>
  </ul>
</template>

<style scoped>
.topics { margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 8px minmax(0, 1fr) 100px 150px; align-items: center; gap: 12px; padding: 10px 14px; border-top: 1px solid var(--line); }
li:first-child { border-top: 0; }
li:hover { background: var(--surface-2); }
.dot { width: 8px; height: 8px; border-radius: 50%; }
.unread .dot { background: var(--brand-red); }
.title { color: var(--text); font-size: 16px; overflow-wrap: anywhere; text-decoration: none; }
.unread .title { color: #fff; font-weight: 600; }
.title:hover { text-decoration: underline; }
.chips { margin: 4px 0 3px; }
p { font-size: 13px; }
.count { font-size: 13px; text-align: right; font-variant-numeric: tabular-nums; }
.last { font-size: 13px; text-align: right; }
.last small { display: block; overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
@media (max-width: 700px) {
  li { grid-template-columns: 8px minmax(0, 1fr) auto; row-gap: 2px; }
  .main { grid-column: 2 / -1; }
  .count { grid-column: 2; text-align: left; }
  .last small { display: none; }
}
</style>
