<script setup lang="ts">
import { computed, ref, watchEffect } from 'vue'
import FormatField from '@/components/FormatField.vue'
import UiIcon from '@/components/UiIcon.vue'
import { formatNumber } from '@/lib/format'
import { api, attempt, info, signIn } from './forum'
import PageLinks from '@/site/PageLinks.vue'
import PageProblem from './PageProblem.vue'
import { go, pathTo } from './router'
import TagPicker from './TagPicker.vue'
import TopicList from './TopicList.vue'
import type { BoardPage } from './types'
import { useDraft } from './useDraft'
import { usePage } from './usePage'

const props = defineProps<{ id: number; page: number; write: boolean; tag: number | null }>()
const { data, problem, reload } = usePage(() => [props.id, props.page, props.tag],
  () => api<BoardPage>('GET', `/boards/${props.id}?page=${props.page}${props.tag ? `&tag=${props.tag}` : ''}`))
const mayOpen = computed(() => !!data.value && (!data.value.board.teamOnly || !!info.value?.me?.staff))
const path = (query: Record<string, string | number | undefined> = {}) => pathTo('bereich', props.id, data.value?.board.name ?? '', query)
watchEffect(() => { if (data.value) document.title = `${data.value.board.name} – Leitstelle-Live Forum` })

const { text: title, clear: clearTitle } = useDraft(`titel:${props.id}`)
const { text, clear } = useDraft(`thema:${props.id}`)
const tags = ref<number[]>([])
const moderates = computed(() => !!info.value?.me?.moderates)
const missing = computed(() => !!data.value?.board.tagRequired && !tags.value.length && !!data.value.board.tags?.some((t) => moderates.value || !t.team))
const busy = ref(false)
async function open() {
  busy.value = true
  await attempt(async () => {
    const { id } = await api<{ id: number }>('POST', `/boards/${props.id}/topics`, { title: title.value, text: text.value, tags: tags.value })
    const name = title.value
    clearTitle()
    clear()
    go(pathTo('thema', id, name))
  })
  busy.value = false
}
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data">
    <nav class="crumbs" aria-label="Pfad"><a href="/">Forum</a> <span>›</span> <a v-if="write" :href="path()">{{ data.board.name }}</a></nav>
    <template v-if="write">
      <h1>Neues Thema in „{{ data.board.name }}“</h1>
      <div v-if="!info?.me" class="sheet form"><p>Zum Schreiben brauchst du ein Spielkonto.</p><div class="actions"><button class="btn btn-primary" @click="signIn">Mit Spielkonto anmelden</button></div></div>
      <p v-else-if="!mayOpen" class="sheet form">Hier eröffnet nur das Team Themen. Antworten darf jeder.</p>
      <form v-else class="sheet form" @submit.prevent="open">
        <label class="field">Titel<input v-model="title" class="input" required minlength="3" :maxlength="info.title" placeholder="Worum geht es?" /></label>
        <TagPicker v-model="tags" :tags="data.board.tags ?? []" :moderates="moderates" :required="data.board.tagRequired" />
        <FormatField v-model="text" label="Beitrag" :rows="12" :maxlength="info.text" />
        <div class="actions"><button class="btn btn-primary" :disabled="busy || missing || title.trim().length < 3 || text.trim().length < 2">Thema eröffnen</button><a class="btn btn-quiet" :href="path()">Abbrechen</a><span v-if="missing" class="muted">Wähle noch eine Markierung.</span></div>
      </form>
    </template>
    <template v-else>
      <header class="head">
        <div>
          <h1>{{ data.board.name }}</h1>
          <p class="muted">{{ data.board.description }}</p>
        </div>
        <a v-if="mayOpen" class="btn btn-primary" :href="path({ neu: 1 })"><UiIcon name="plus" :size="14" /> Neues Thema</a>
      </header>
      <nav v-if="data.board.tags?.length" class="chips filter" aria-label="Nach Markierung filtern">
        <a class="chip" :href="path()" :aria-current="!tag">Alle</a>
        <a v-for="t in data.board.tags" :key="t.id" class="chip" :href="path({ markierung: tag === t.id ? undefined : t.id })" :aria-current="tag === t.id"><span v-if="t.emoji" aria-hidden="true">{{ t.emoji }}</span>{{ t.name }}</a>
      </nav>
      <TopicList v-if="data.topics.length" :topics="data.topics" />
      <p v-else-if="tag" class="sheet empty">Mit dieser Markierung gibt es hier kein Thema.</p>
      <p v-else class="sheet empty">Hier gibt es noch kein Thema.<template v-if="mayOpen"> Eröffne das erste.</template></p>
      <footer class="foot"><span class="muted">{{ formatNumber(data.board.topics) }} {{ data.board.topics === 1 ? 'Thema' : 'Themen' }}</span><PageLinks :page="data.page" :pages="data.pages" :to="(p) => path({ markierung: tag ?? undefined, seite: p > 1 ? p : undefined })" /></footer>
    </template>
  </template>
</template>

<style scoped>
.head { display: flex; flex-wrap: wrap; align-items: end; justify-content: space-between; gap: 12px; margin-bottom: 14px; }
h1 { font-size: 28px; line-height: 1.15; }
.filter { margin-bottom: 12px; }
.form { display: grid; gap: 14px; margin-top: 14px; padding: 16px; }
.field { display: grid; gap: 5px; }
.foot { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 10px; margin-top: 12px; font-size: 14px; }
.btn :deep(svg) { vertical-align: -2px; }
</style>
