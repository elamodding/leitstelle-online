<script setup lang="ts">
import { ref, watch } from 'vue'
import AuthorName from './AuthorName.vue'
import { api, reason, when } from './forum'
import PageProblem from './PageProblem.vue'
import { pathTo } from './router'
import type { Hit } from './types'
import { ApiError } from '@/lib/api'

const props = defineProps<{ q: string }>()
const hits = ref<Hit[] | null>(null)
const problem = ref<{ status: number; text: string } | null>(null)
async function search() {
  const q = props.q
  hits.value = null
  problem.value = null
  if (!q) return
  document.title = `Suche nach „${q}“ – Leitstelle-Live Forum`
  try {
    const found = await api<Hit[]>('GET', `/search?q=${encodeURIComponent(q)}`)
    if (q === props.q) hits.value = found
  } catch (error) {
    if (q === props.q) problem.value = { status: error instanceof ApiError ? error.status : 0, text: reason(error) }
  }
}
watch(() => props.q, search, { immediate: true })
</script>

<template>
  <nav class="crumbs" aria-label="Pfad"><a href="/">Forum</a> <span>›</span></nav>
  <h1>{{ q ? `Suche nach „${q}“` : 'Suche' }}</h1>
  <p v-if="problem && problem.status === 400" class="sheet empty">{{ problem.text }}</p>
  <PageProblem v-else-if="problem" :problem="problem" @retry="search" />
  <p v-else-if="!q" class="sheet empty">Gib oben ein, wonach du suchst.</p>
  <p v-else-if="hits && !hits.length" class="sheet empty">Dazu steht nichts im Forum.</p>
  <ul v-else-if="hits" class="sheet">
    <li v-for="h in hits" :key="h.postId">
      <a :href="pathTo('thema', h.topicId, h.title, { beitrag: h.postId })">{{ h.title }}</a>
      <p>{{ h.text }}</p>
      <small class="muted"><AuthorName :author="h.author" /> in {{ h.board }}, {{ when(h.at) }}</small>
    </li>
  </ul>
</template>

<style scoped>
h1 { margin-bottom: 14px; font-size: 28px; overflow-wrap: anywhere; }
ul { margin: 0; padding: 0; list-style: none; }
li { display: grid; gap: 3px; padding: 12px 16px; border-top: 1px solid var(--line); overflow-wrap: anywhere; }
li:first-child { border-top: 0; }
li a { color: #fff; font-size: 16px; font-weight: 600; text-decoration: none; }
li a:hover { text-decoration: underline; }
</style>
