<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useBoard } from '@/board'
import { useGame } from '@/game'
import { confirmLeave } from '@/lib/leave'
import { api } from '@/lib/api'
import { formatDateTime, formatRelative } from '@/lib/format'
import type { ForumPost, ForumThread, ForumTopic } from '@/lib/types'
import FormatField from './FormatField.vue'
import FormattedText from './FormattedText.vue'
import UiIcon from './UiIcon.vue'

/** Forum des Verbunds: Themen mit Beiträgen, die im Unterschied zum Chat stehen bleiben. */
const game = useGame()
const board = useBoard()
const busy = ref(false)
const thread = ref<ForumThread>()
const creating = ref(false)
const title = ref('')
const text = ref('')
const editing = ref<ForumPost>()

/** Ein angefangener Beitrag soll ein selbsttätiges Neuladen überstehen. */
watch(text, (value) => (value.trim() ? game.unsaved.add('forum') : game.unsaved.delete('forum')))
onBeforeUnmount(() => game.unsaved.delete('forum'))

async function run<T>(action: () => Promise<T>) {
  busy.value = true
  const result = await game.attempt(action)
  busy.value = false
  return result
}
function reset() {
  creating.value = false
  editing.value = undefined
  title.value = text.value = ''
}
async function open(topic: ForumTopic) {
  const found = await run(() => api.topic(topic.id))
  if (!found) return
  reset()
  thread.value = found
  void board.load()
}
function back() {
  if (text.value.trim() && !confirmLeave('Den angefangenen Beitrag verwerfen?')) return
  reset()
  thread.value = undefined
}
/** Kommt im offenen Thema etwas dazu, erscheint es gleich. */
watch(() => board.view, async (view) => {
  const shown = thread.value
  const now = shown && view?.topics.find((t) => t.id === shown.topic.id)
  if (!shown || busy.value) return
  if (!now) {
    if (view) thread.value = undefined
  } else {
    // Auch ein geänderter Text soll ankommen, den sieht man der Übersicht nicht an.
    const next = await api.topic(shown.topic.id).catch(() => undefined)
    if (next && thread.value?.topic.id === next.topic.id) thread.value = next
    // Gelesen ist es damit auch.
    if (now.postedAt !== shown.topic.postedAt || now.posts !== shown.topic.posts) void board.load()
  }
})
async function send() {
  const [topic, post] = [thread.value?.topic, editing.value]
  const result = await run(() => (post ? api.editPost(post.id, text.value) : topic ? api.replyTopic(topic.id, text.value) : api.addTopic(title.value.trim(), text.value)))
  if (!result) return
  reset()
  thread.value = result
}
function edit(post: ForumPost) {
  if (text.value.trim() && text.value !== editing.value?.text && !confirmLeave('Den angefangenen Beitrag verwerfen?')) return
  editing.value = post
  text.value = post.text
}
async function removePost(post: ForumPost) {
  if (!confirm('Diesen Beitrag löschen?')) return
  const result = await run(() => api.removePost(post.id))
  if (result) thread.value = result.thread
}
async function mark(pinned: boolean, closed: boolean) {
  const result = await run(() => api.markTopic(thread.value!.topic.id, pinned, closed))
  if (result) thread.value = result
}
async function removeTopic() {
  if (!confirm('Das ganze Thema mit allen Beiträgen löschen?')) return
  const result = await run(() => api.removeTopic(thread.value!.topic.id))
  if (!result) return
  reset()
  thread.value = undefined
  board.show(result)
}
</script>

<template>
  <div class="pane">
    <p v-if="!board.view" class="empty">{{ board.failed ? 'Das Forum ist gerade nicht erreichbar.' : 'Wird geladen.' }}</p>
    <template v-else-if="thread">
      <div class="row">
        <button class="btn btn-small" @click="back">Alle Themen</button>
        <h3>{{ thread.topic.title }}</h3>
        <template v-if="game.can('BOARD')">
          <button class="btn btn-small push" :disabled="busy" @click="mark(!thread.topic.pinned, thread.topic.closed)">{{ thread.topic.pinned ? 'Nicht mehr anheften' : 'Anheften' }}</button>
          <button class="btn btn-small" :disabled="busy" @click="mark(thread.topic.pinned, !thread.topic.closed)">{{ thread.topic.closed ? 'Wieder öffnen' : 'Schließen' }}</button>
          <button class="btn btn-small" :disabled="busy" @click="removeTopic">Löschen</button>
        </template>
      </div>
      <article v-for="post in thread.posts" :key="post.id" class="card">
        <div class="row">
          <button v-if="post.authorId" class="link" @click="game.dialog = { kind: 'player', id: post.authorId }"><strong>{{ post.author }}</strong></button><strong v-else>Ehemaliger Spieler</strong>
          <span class="muted">{{ formatDateTime(post.createdAt) }}{{ post.editedAt ? ', geändert' : '' }}</span>
          <span class="push row">
            <button v-if="post.mine && !thread.topic.closed" class="link muted" @click="edit(post)">Ändern</button>
            <button v-if="post.mine || game.can('CHAT')" class="link muted" :disabled="busy" @click="removePost(post)">Löschen</button>
            <button v-if="!post.mine && post.authorId" class="link muted" @click="game.dialog = { kind: 'report', id: post.authorId, name: post.author ?? '' }">Melden</button>
          </span>
        </div>
        <FormattedText :text="post.text" />
      </article>
      <p v-if="thread.topic.closed" class="muted">Dieses Thema ist geschlossen.</p>
      <form v-else @submit.prevent="send">
        <FormatField v-model="text" :label="editing ? 'Beitrag ändern' : 'Antwort'" :rows="5" :maxlength="4000" />
        <div class="row"><button class="btn btn-primary" :disabled="busy || !text.trim()">{{ editing ? 'Speichern' : 'Antworten' }}</button><button v-if="editing" type="button" class="btn" @click="reset">Abbrechen</button></div>
      </form>
    </template>
    <template v-else>
      <div class="row"><h3>Forum</h3><button v-if="!creating" class="btn btn-primary btn-small push" @click="creating = true">Neues Thema</button></div>
      <form v-if="creating" class="card" @submit.prevent="send">
        <label class="field">Titel <input v-model="title" class="input" required maxlength="100" /></label>
        <FormatField v-model="text" label="Beitrag" :rows="6" :maxlength="4000" />
        <div class="row"><button class="btn btn-primary" :disabled="busy || !title.trim() || !text.trim()">Thema eröffnen</button><button type="button" class="btn" @click="reset">Abbrechen</button></div>
      </form>
      <button v-for="topic in board.view.topics" :key="topic.id" class="topic" :class="{ unread: topic.unread }" :disabled="busy" @click="open(topic)">
        <UiIcon v-if="topic.pinned" name="flag" :size="16" aria-label="Angeheftet" />
        <span class="name">{{ topic.title }}<small v-if="topic.closed" class="muted"> geschlossen</small></span>
        <span class="muted">{{ topic.posts === 1 ? '1 Beitrag' : `${topic.posts} Beiträge` }}, zuletzt {{ topic.lastAuthor ? `von ${topic.lastAuthor} ` : '' }}{{ formatRelative(topic.postedAt, game.now) }}</span>
        <b v-if="topic.unread">neu</b>
      </button>
      <p v-if="!board.view.topics.length" class="empty">Noch keine Themen. Alle Mitglieder können eins eröffnen.</p>
    </template>
  </div>
</template>

<style scoped>
.push { margin-left: auto; }
form { display: grid; gap: 10px; }
.topic { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; min-height: 48px; padding: 10px 12px; background: var(--surface-2); border: 0; border-left: 3px solid transparent; border-radius: var(--radius); color: var(--text); text-align: left; }
.topic:hover { background: var(--surface-3); }
.unread { border-color: var(--brand-red); }
.name { flex: 1 1 240px; color: #fff; font-size: 16px; font-weight: 600; overflow-wrap: anywhere; }
.topic b { padding: 0 6px; background: var(--brand-red); border-radius: var(--radius); color: #fff; font-size: 12px; }
</style>
