<script setup lang="ts">
import { onMounted, ref } from 'vue'
import FormattedText from '@/components/FormattedText.vue'
import { formatDateTime } from '@/lib/format'
import type { AllianceBoard, ForumPost, ForumTopic } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { useAdmin } from '../../store'

/** Termine, Umfragen und Forum eines Verbunds: nachsehen und löschen. */
const props = defineProps<{ id: number }>()
const admin = useAdmin()
const data = ref<AllianceBoard>()
const topic = ref<ForumTopic>()
const posts = ref<ForumPost[]>([])

async function load() {
  data.value = await admin.attempt(() => adminApi.allianceBoard(props.id)) ?? data.value
}
onMounted(load)
async function open(next: ForumTopic) {
  if (topic.value?.id === next.id) {
    topic.value = undefined
    return
  }
  const found = await admin.attempt(() => adminApi.alliancePosts(props.id, next.id))
  if (!found) return
  topic.value = next
  posts.value = found
}
async function drop(kind: 'dates' | 'polls' | 'topics' | 'posts', item: number) {
  const result = await admin.attempt(() => adminApi.removeFromBoard(props.id, kind, item))
  if (!result) return
  data.value = result
  posts.value = posts.value.filter((p) => kind !== 'posts' || p.id !== item)
  if (topic.value && !result.topics.some((t) => t.id === topic.value!.id)) topic.value = undefined
  admin.notify('Gelöscht')
}
</script>

<template>
  <div class="box">
    <h2>Termine, Umfragen und Forum</h2>
    <p v-if="data && !data.dates.length && !data.polls.length && !data.topics.length" class="muted">Hier steht noch nichts.</p>
    <template v-if="data">
      <h3 v-if="data.dates.length">Termine</h3>
      <div v-for="d in data.dates" :key="d.id" class="line">
        <div><b>{{ d.title }}</b> <span class="muted">{{ formatDateTime(d.startsAt) }}, von {{ d.author ?? 'gelöschtem Konto' }}, {{ d.yes.length }} Zusagen</span><p v-if="d.text">{{ d.text }}</p></div>
        <ConfirmButton v-if="admin.can('ALLIANCES_EDIT')" small title="Termin löschen" text="Der Termin verschwindet im Spiel und auf Discord." @confirm="drop('dates', d.id)">Löschen</ConfirmButton>
      </div>
      <h3 v-if="data.polls.length">Umfragen</h3>
      <div v-for="p in data.polls" :key="p.id" class="line">
        <div><b>{{ p.question }}</b> <span class="muted">von {{ p.author ?? 'gelöschtem Konto' }}, {{ p.open ? 'läuft' : 'beendet' }}</span><p>{{ p.options.map((o) => `${o.text} (${o.votes})`).join(' · ') }}</p></div>
        <ConfirmButton v-if="admin.can('ALLIANCES_EDIT')" small title="Umfrage löschen" text="Die Umfrage verschwindet mit allen Stimmen." @confirm="drop('polls', p.id)">Löschen</ConfirmButton>
      </div>
      <h3 v-if="data.topics.length">Forum</h3>
      <template v-for="t in data.topics" :key="t.id">
        <div class="line">
          <div><button type="button" class="link" :aria-expanded="topic?.id === t.id" @click="open(t)"><b>{{ t.title }}</b></button> <span class="muted">von {{ t.author ?? 'gelöschtem Konto' }}, {{ t.posts }} Beiträge, zuletzt {{ formatDateTime(t.postedAt) }}</span></div>
          <ConfirmButton v-if="admin.can('ALLIANCES_EDIT')" small title="Thema löschen" text="Das Thema verschwindet mit allen Beiträgen." @confirm="drop('topics', t.id)">Löschen</ConfirmButton>
        </div>
        <template v-if="topic?.id === t.id">
          <div v-for="p in posts" :key="p.id" class="line post">
            <div><b>{{ p.author ?? 'Gelöschtes Konto' }}</b> <span class="muted">{{ formatDateTime(p.createdAt) }}</span><FormattedText :text="p.text" /></div>
            <ConfirmButton v-if="admin.can('ALLIANCES_EDIT')" small title="Beitrag löschen" text="Der Beitrag verschwindet aus dem Forum." @confirm="drop('posts', p.id)">Löschen</ConfirmButton>
          </div>
        </template>
      </template>
    </template>
    <div class="actions"><button type="button" class="btn btn-small" @click="load">Aktualisieren</button></div>
  </div>
</template>

<style scoped>
h3 { margin-top: 14px; font-size: 16px; }
.line { display: flex; align-items: start; justify-content: space-between; gap: 12px; padding: 8px 0; border-top: 1px solid var(--line); }
.line > div { min-width: 0; overflow-wrap: anywhere; }
.post { margin-left: 18px; }
</style>
