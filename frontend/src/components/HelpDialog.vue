<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useGame, type HelpTab } from '@/game'
import { api, viewedPlayer } from '@/lib/api'
import { formatDate } from '@/lib/format'
import type { Article } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import FormattedText from './FormattedText.vue'
import GuidePanel from './GuidePanel.vue'
import LegalLinks from './LegalLinks.vue'
import TicketPanel from './TicketPanel.vue'

const props = defineProps<{ initial?: HelpTab }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const tab = ref<HelpTab>(props.initial ?? 'news')
const articles = ref<Article[]>()

async function loadNews() {
  const list = await game.attempt(api.news)
  if (!list) return
  articles.value = list
  if (tab.value === 'news') game.markNewsRead()
}
onMounted(loadNews)
watch(() => game.world.newsAt, loadNews)
watch(tab, (now) => now === 'news' && articles.value && game.markNewsRead())
</script>

<template>
  <BaseDialog title="Hilfe" @close="emit('close')">
    <nav aria-label="Bereiche der Hilfe">
      <button :aria-pressed="tab === 'news'" @click="tab = 'news'">Neuigkeiten</button>
      <button :aria-pressed="tab === 'guide'" @click="tab = 'guide'">Anleitung</button>
      <button :aria-pressed="tab === 'tickets'" @click="tab = 'tickets'">Tickets</button>
      <button v-if="game.has('teamApplications') && !viewedPlayer && !game.me?.session && game.me?.role === 'PLAYER'" @click="game.dialog = { kind: 'application' }">Ins Team</button>
      <span class="legal"><LegalLinks /></span>
    </nav>
    <TicketPanel v-if="tab === 'tickets'" />
    <GuidePanel v-else-if="tab === 'guide'" @start="emit('close')" />
    <template v-else>
      <article v-for="article in articles" :key="article.id">
        <h3>{{ article.title }}</h3>
        <p class="muted">{{ article.publishedAt && formatDate(article.publishedAt) }} · {{ article.author }}</p>
        <FormattedText class="text" :text="article.text" />
      </article>
      <p v-if="articles && !articles.length" class="empty">Noch keine Neuigkeiten.</p>
    </template>
  </BaseDialog>
</template>

<style scoped>
nav { display: flex; flex-wrap: wrap; border-bottom: 1px solid var(--line); }
nav button { padding: 10px 14px; background: none; border: 0; border-bottom: 3px solid transparent; }
nav button[aria-pressed='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.legal { display: flex; align-items: center; gap: 16px; margin-left: auto; padding: 0 14px; font-size: 13px; }
.legal :deep(a) { padding: 8px 0; color: var(--text-muted); }
article { padding: 12px 14px; border-bottom: 1px solid var(--line); }
h3 { font-size: 16px; }
.text { margin-top: 6px; overflow-wrap: anywhere; }
</style>
