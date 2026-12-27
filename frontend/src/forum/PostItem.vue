<script setup lang="ts">
import { ref } from 'vue'
import FormatField from '@/components/FormatField.vue'
import FormattedText from '@/components/FormattedText.vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import AuthorName from './AuthorName.vue'
import { api, attempt, info, tell, when } from './forum'
import { pathTo } from './router'
import type { Post, Topic } from './types'
import { useHold } from './useDraft'

const props = defineProps<{ post: Post; topic: Topic; marked: boolean; mayReply: boolean }>()
const emit = defineEmits<{ quote: []; changed: [] }>()

const editing = ref(false)
const text = ref('')
const reporting = ref(false)
const why = ref('')
useHold(() => editing.value && text.value !== props.post.text)
function edit() {
  text.value = props.post.text
  editing.value = true
}
async function save() {
  if (await attempt(() => api('PUT', `/posts/${props.post.id}`, { text: text.value }), 'Beitrag geändert.')) {
    editing.value = false
    emit('changed')
  }
}
async function remove() {
  if (confirm('Diesen Beitrag löschen? Auch auf Discord verschwindet er.') && await attempt(() => api('DELETE', `/posts/${props.post.id}`), 'Beitrag gelöscht.')) emit('changed')
}
async function report() {
  if (await attempt(() => api('POST', `/posts/${props.post.id}/report`, { text: why.value }), 'Danke, das Team sieht sich den Beitrag an.')) {
    reporting.value = false
    why.value = ''
  }
}
const path = () => pathTo('thema', props.topic.id, props.topic.title, { beitrag: props.post.id })
const copy = () => navigator.clipboard?.writeText(location.origin + path()).then(() => tell('Link kopiert.'), () => tell('Der Browser erlaubt das Kopieren nicht.', true))
</script>

<template>
  <article :id="`beitrag-${post.id}`" class="sheet post" :class="{ marked }">
    <header>
      <AuthorName :author="post.author" />
      <span v-if="post.author.id" class="muted written">{{ formatNumber(post.posts) }} {{ post.posts === 1 ? 'Beitrag' : 'Beiträge' }}</span>
      <a class="plain muted at" :href="path()" :title="`${formatDateTime(post.createdAt)} Uhr, Link zu diesem Beitrag`"><time :datetime="post.createdAt">{{ when(post.createdAt) }}</time></a>
    </header>
    <p v-if="post.deleted" class="muted gone">Dieser Beitrag wurde gelöscht.</p>
    <form v-else-if="editing" class="form" @submit.prevent="save">
      <FormatField v-model="text" label="Beitrag ändern" :rows="8" :maxlength="info?.text" />
      <div class="actions"><button class="btn btn-primary" :disabled="text.trim().length < 2">Speichern</button><button type="button" class="btn btn-quiet" @click="editing = false">Abbrechen</button></div>
    </form>
    <FormattedText v-else class="text" :text="post.text" />
    <footer v-if="!post.deleted && !editing">
      <small class="muted">
        <template v-if="post.editedAt">Geändert {{ when(post.editedAt) }}</template><template v-if="post.editedAt && post.fromDiscord"> · </template><template v-if="post.fromDiscord">Auf Discord geschrieben</template>
      </small>
      <div class="tools">
        <a v-if="post.link" class="btn btn-small btn-quiet" :href="post.link" target="_blank" rel="noopener noreferrer">Auf Discord</a>
        <button class="btn btn-small btn-quiet" @click="copy">Link</button>
        <button v-if="info?.me && !post.mine" class="btn btn-small btn-quiet" :aria-expanded="reporting" @click="reporting = !reporting">Melden</button>
        <button v-if="post.edit" class="btn btn-small btn-quiet" @click="edit">Ändern</button>
        <button v-if="!post.opening && (post.mine || info?.me?.moderates)" class="btn btn-small btn-quiet" @click="remove">Löschen</button>
        <button v-if="mayReply" class="btn btn-small" @click="emit('quote')">Zitieren</button>
      </div>
    </footer>
    <form v-if="reporting" class="form report" @submit.prevent="report">
      <label>Was stimmt an diesem Beitrag nicht?<textarea v-model="why" class="input" rows="3" maxlength="500" required /></label>
      <div class="actions"><button class="btn btn-primary" :disabled="!why.trim()">An das Team melden</button><button type="button" class="btn btn-quiet" @click="reporting = false">Abbrechen</button></div>
    </form>
  </article>
</template>

<style scoped>
.post { margin-top: 10px; scroll-margin: 80px; }
.marked { border-color: var(--brand-red); }
header { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 12px; padding: 9px 16px; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.written { font-size: 13px; }
.at { margin-left: auto; font-size: 13px; }
.text, .gone { padding: 14px 16px; }
.text { font-size: 16px; }
.form { display: grid; gap: 12px; padding: 14px 16px; }
.report { border-top: 1px solid var(--line); }
.report label { display: grid; gap: 5px; }
textarea { font: inherit; color: inherit; resize: vertical; }
footer { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 4px 10px; padding: 4px 10px 8px 16px; }
.tools { display: flex; flex-wrap: wrap; gap: 4px; margin-left: auto; }
@media (pointer: coarse) { .tools .btn { padding: 7px 10px; } }
</style>
