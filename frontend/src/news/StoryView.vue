<script setup lang="ts">
import { computed, watch } from 'vue'
import FormattedText from '@/components/FormattedText.vue'
import { formatDate } from '@/lib/format'
import PageProblem from '@/site/PageProblem.vue'
import { left, newsGet, title, useLoad, when } from './news'
import type { Info, Page } from './types'

const props = defineProps<{ info: Info; kind: string; name: string }>()
const { data, problem, reload } = useLoad(() => [props.kind, props.name], () => newsGet<Page>(`/${props.kind}/${encodeURIComponent(props.name)}`))
watch(data, (d) => { if (d) title(d.entry.title) })
const place = computed(() => props.info.kinds.find((k) => k.key === props.kind))
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <article v-else-if="data">
    <p class="crumbs"><a href="/">News</a> › <a :href="`/${kind}`">{{ place?.title }}</a></p>
    <h1>{{ data.entry.title }}</h1>
    <p class="muted meta">
      <time v-if="data.entry.at" :datetime="data.entry.at">{{ when(data.entry) }}</time><span v-if="data.author">von {{ data.author }}</span><span v-if="data.changedAt">geändert am {{ formatDate(data.changedAt) }}</span>
      <span v-if="data.entry.phase" class="badge" :class="{ team: data.entry.phase === 'RUNNING' }">{{ { SOON: 'Kommt', RUNNING: 'Läuft', OVER: 'Vorbei' }[data.entry.phase] }}</span>{{ left(data.entry) }}
    </p>
    <img v-if="data.entry.image" class="picture" :src="data.entry.image" alt="" />
    <FormattedText v-if="data.text" class="text" :text="data.text" />
    <section v-if="data.facts.length" class="sheet facts"><h2>{{ data.entry.phase === 'OVER' ? 'Das gab es' : 'Das bringt es' }}</h2><ul><li v-for="f in data.facts" :key="f">{{ f }}</li></ul></section>
    <p v-if="info.forum || info.game" class="actions"><a v-if="info.game" class="btn btn-primary" :href="info.game">Zum Spiel</a><a v-if="info.forum" class="btn" :href="info.forum">Im Forum darüber reden</a></p>
    <nav v-if="data.newer || data.older" class="near" aria-label="Weitere Meldungen">
      <a v-if="data.older" :href="data.older.path"><small class="muted">Davor</small>{{ data.older.title }}</a>
      <a v-if="data.newer" class="newer" :href="data.newer.path"><small class="muted">Danach</small>{{ data.newer.title }}</a>
    </nav>
  </article>
</template>

<style scoped>
article { max-width: 760px; }
h1 { font-size: 36px; line-height: 1.1; overflow-wrap: anywhere; }
.meta { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; margin: 8px 0 18px; }
.picture { display: block; width: 100%; max-height: 520px; margin-bottom: 18px; border-radius: var(--radius); object-fit: cover; }
.text { font-size: 16px; line-height: 1.6; overflow-wrap: anywhere; }
.facts { margin-top: 20px; padding: 14px 16px; }
.facts h2 { margin-bottom: 6px; font-size: 20px; }
.facts ul { margin: 0; padding-left: 20px; }
.actions { margin-top: 24px; }
.near { display: flex; justify-content: space-between; gap: 20px; margin-top: 28px; padding-top: 14px; border-top: 1px solid var(--line); }
.near a { color: inherit; font-weight: 600; text-decoration: none; overflow-wrap: anywhere; }
.near a:hover { color: #fff; text-decoration: underline; }
.near small { display: block; font-weight: 400; }
.newer { margin-left: auto; text-align: right; }
</style>
