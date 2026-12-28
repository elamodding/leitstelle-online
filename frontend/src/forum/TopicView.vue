<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch, watchEffect } from 'vue'
import FormatField from '@/components/FormatField.vue'
import { api, attempt, info, quote, signIn, tell } from './forum'
import PageLinks from '@/site/PageLinks.vue'
import PageProblem from './PageProblem.vue'
import PostItem from './PostItem.vue'
import { go, pathTo } from './router'
import type { Home, Place, Post, TopicChange, TopicPage } from './types'
import { useDraft } from './useDraft'
import { usePage } from './usePage'

const props = defineProps<{ id: number; page: number; post: number | null }>()
/** Diese Seite wird gezeigt, auch wenn die Adresse nur einen Beitrag oder gar nichts nennt. */
let wanted = 0
const marked = ref<number | null>(null)
const { data, problem, reload } = usePage(() => [props.id, props.page, props.post], async (first) => {
  if (first) {
    marked.value = props.post
    wanted = props.post ? await api<Place>('GET', `/posts/${props.post}`).then((p) => p.page, () => 1) : props.page
  }
  const fresh = await api<TopicPage>('GET', `/topics/${props.id}?page=${wanted}`)
  wanted = fresh.page
  return fresh
}, () => props.id)
const me = computed(() => info.value?.me ?? null)
const topic = computed(() => data.value?.topic)
const mine = computed(() => !!me.value && topic.value?.author.id === me.value.id)
const mayReply = computed(() => !!me.value && (!topic.value?.closed || me.value.moderates))
const path = (page: number) => pathTo('thema', props.id, topic.value?.title ?? '', { seite: page })
watchEffect(() => { if (topic.value) document.title = `${topic.value.title} – Leitstelle-Live Forum` })

// Erst nach dem Anzeigen an die richtige Stelle, und nur beim Betreten der Seite.
watch(data, async (fresh, before) => {
  if (!fresh) return
  const last = fresh.posts.at(-1)
  if (me.value && last) void api('POST', `/topics/${props.id}/read/${last.id}`).catch(() => {})
  if (before) return
  await nextTick()
  if (marked.value) document.getElementById(`beitrag-${marked.value}`)?.scrollIntoView({ block: 'center' })
})

const { text, clear } = useDraft(`antwort:${props.id}`)
const box = useTemplateRef<HTMLElement>('box')
const busy = ref(false)
async function reply() {
  busy.value = true
  await attempt(async () => {
    const place = await api<Place>('POST', `/topics/${props.id}/posts`, { text: text.value })
    clear()
    go(pathTo('thema', props.id, topic.value!.title, { beitrag: place.id }), true)
  }, 'Deine Antwort steht im Forum.')
  busy.value = false
}
async function cite(post: Post) {
  text.value = `${text.value.trim() ? `${text.value.trimEnd()}\n\n` : ''}${quote(post.author.name, post.text)}`
  await nextTick()
  box.value?.scrollIntoView({ block: 'center' })
  box.value?.querySelector('textarea')?.focus()
}
const follow = () => attempt(async () => {
  await api(data.value!.following ? 'DELETE' : 'PUT', `/topics/${props.id}/follow`)
  await reload()
}, data.value!.following ? 'Du bekommst keine Nachrichten mehr zu diesem Thema.' : 'Bei neuen Antworten bekommst du eine Nachricht in dein Postfach im Spiel.')

const editing = ref(false)
const title = ref('')
const board = ref(0)
const boards = ref<Home['boards']>([])
async function edit() {
  title.value = topic.value!.title
  board.value = topic.value!.boardId
  editing.value = !editing.value
  if (editing.value && me.value?.moderates) await attempt(async () => { boards.value = (await api<Home>('GET', '')).boards })
}
const change = (body: TopicChange, done: string) => attempt(async () => {
  await api('PUT', `/topics/${props.id}`, body)
  await reload()
  editing.value = false
}, done)
const save = () => change({ title: title.value, board: me.value?.moderates && board.value !== topic.value!.boardId ? board.value : undefined }, 'Thema geändert.')
async function remove() {
  if (!confirm(`„${topic.value!.title}“ mit allen Beiträgen löschen? Auch auf Discord verschwindet es.`)) return
  const back = pathTo('bereich', topic.value!.boardId, topic.value!.board)
  if (await attempt(() => api('DELETE', `/topics/${props.id}`))) {
    go(back)
    tell('Thema gelöscht.')
  }
}
</script>

<template>
  <PageProblem v-if="problem" :problem="problem" @retry="reload" />
  <template v-else-if="data && topic">
    <nav class="crumbs" aria-label="Pfad"><a href="/">Forum</a> <span>›</span> <a :href="pathTo('bereich', topic.boardId, topic.board)">{{ topic.board }}</a></nav>
    <header class="head">
      <h1>{{ topic.title }} <span v-if="topic.pinned" class="badge">Angepinnt</span> <span v-if="topic.closed" class="badge">Geschlossen</span></h1>
      <div v-if="me" class="actions">
        <button class="btn btn-small" :aria-pressed="data.following" @click="follow">{{ data.following ? 'Nicht mehr folgen' : 'Folgen' }}</button>
        <button v-if="me.moderates || (mine && !topic.closed)" class="btn btn-small" :aria-expanded="editing" @click="edit">{{ me.moderates ? 'Titel und Bereich' : 'Titel ändern' }}</button>
        <template v-if="me.moderates">
          <button class="btn btn-small" @click="change({ pinned: !topic.pinned }, topic.pinned ? 'Nicht mehr angepinnt.' : 'Angepinnt.')">{{ topic.pinned ? 'Lösen' : 'Anpinnen' }}</button>
          <button class="btn btn-small" @click="change({ closed: !topic.closed }, topic.closed ? 'Wieder geöffnet.' : 'Geschlossen.')">{{ topic.closed ? 'Öffnen' : 'Schließen' }}</button>
        </template>
        <button v-if="me.moderates || (mine && !topic.replies)" class="btn btn-small" @click="remove">Löschen</button>
      </div>
    </header>
    <form v-if="editing" class="sheet edit" @submit.prevent="save">
      <label>Titel<input v-model="title" class="input" required minlength="3" :maxlength="info?.title" /></label>
      <label v-if="me?.moderates && boards.length">Bereich<select v-model="board" class="input"><option v-for="b in boards" :key="b.id" :value="b.id">{{ b.name }}</option></select></label>
      <p v-if="board !== topic.boardId" class="muted">Auf Discord wird der Beitrag dafür gelöscht und im neuen Kanal noch einmal angelegt.</p>
      <div class="actions"><button class="btn btn-primary">Speichern</button><button type="button" class="btn btn-quiet" @click="editing = false">Abbrechen</button></div>
    </form>

    <PageLinks v-if="data.pages > 1" class="top" :page="data.page" :pages="data.pages" :to="path" />
    <PostItem
      v-for="p in data.posts" :key="p.id" :post="p" :topic="topic" :marked="marked === p.id" :may-reply="mayReply"
      @quote="cite(p)" @changed="reload"
    />
    <PageLinks class="bottom" :page="data.page" :pages="data.pages" :to="path" />

    <div ref="box" class="sheet reply">
      <form v-if="mayReply" @submit.prevent="reply">
        <FormatField v-model="text" label="Antworten" :rows="6" :maxlength="info?.text" />
        <div class="actions"><button class="btn btn-primary" :disabled="busy || text.trim().length < 2">Antwort abschicken</button><span v-if="topic.closed" class="muted">Das Thema ist geschlossen, nur das Team kann noch antworten.</span></div>
      </form>
      <p v-else-if="topic.closed" class="muted">Dieses Thema ist geschlossen.</p>
      <template v-else><p>Zum Antworten brauchst du ein Spielkonto.</p><button class="btn btn-primary" @click="signIn">Mit Spielkonto anmelden</button></template>
    </div>
  </template>
</template>

<style scoped>
.head { display: flex; flex-wrap: wrap; align-items: start; justify-content: space-between; gap: 10px 16px; margin-bottom: 14px; }
h1 { font-size: 28px; line-height: 1.15; overflow-wrap: anywhere; }
.edit { display: grid; gap: 12px; margin-bottom: 14px; padding: 14px; }
.edit label { display: grid; gap: 5px; }
.top { margin-bottom: 12px; }
.bottom { margin-top: 12px; }
.reply { display: grid; justify-items: start; gap: 12px; margin-top: 20px; padding: 16px; }
.reply form { display: grid; gap: 12px; width: 100%; }
</style>
