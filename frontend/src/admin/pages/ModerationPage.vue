<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import MeasureForm from '../components/MeasureForm.vue'
import { formatUntil, isActive } from '../dates'
import PageTitle from '../components/PageTitle.vue'
import TabBar from '../components/TabBar.vue'
import { useAdmin } from '../store'
import { useTab } from '../tabs'
import type { GraphicsWork, MessageCase, OwnMissionWork, PostCase, ProfileCase, SoundsWork, Subject } from '../types'
import GraphicsTab from './moderation/GraphicsTab.vue'
import SoundsTab from './moderation/SoundsTab.vue'
import MissionsTab from './moderation/MissionsTab.vue'
import ClinicGroupsTab from './moderation/ClinicGroupsTab.vue'
import WordsTab from './moderation/WordsTab.vue'

const REFRESH_MS = 15_000
const admin = useAdmin()
const messages = ref<MessageCase[]>()
const graphics = ref<GraphicsWork>()
const sounds = ref<SoundsWork>()
const missions = ref<OwnMissionWork>()
const profiles = ref<ProfileCase[]>([])
const posts = ref<PostCase[]>([])
const { tabs, tab, open } = useTab('moderation')
let timer: ReturnType<typeof setInterval> | undefined

const both = (work?: { pending: unknown[]; reports: unknown[] }) => (work?.pending.length ?? 0) + (work?.reports.length ?? 0)
const counts = computed(() => ({ meldungen: (messages.value?.length ?? 0) + profiles.value.length + posts.value.length, grafiken: both(graphics.value), toene: both(sounds.value), einsaetze: both(missions.value) }))

async function load() {
  const [result, work, built, heard] = await Promise.all([admin.attempt(adminApi.reports), admin.attempt(adminApi.graphics), admin.attempt(adminApi.ownMissions), admin.attempt(adminApi.sounds)])
  if (work) graphics.value = work
  if (heard) sounds.value = heard
  if (built) missions.value = built
  if (!result) return
  messages.value = result.messages
  profiles.value = result.profiles
  posts.value = result.posts
}
onMounted(async () => {
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
  await load()
})
onBeforeUnmount(() => clearInterval(timer))

const history = (s: Subject) => [
  s.warnings ? `${s.warnings} ${s.warnings === 1 ? 'Verwarnung' : 'Verwarnungen'}` : 'noch keine Verwarnung',
  s.mutedUntil && isActive(s.mutedUntil) && `stumm bis ${formatUntil(s.mutedUntil)}`,
  s.bannedUntil && isActive(s.bannedUntil) && `gesperrt bis ${formatUntil(s.bannedUntil)}`,
].filter(Boolean).join(', ')
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <TabBar :tabs="tabs" :tab="tab" :counts="counts" @open="open($event as typeof tab)" />

    <GraphicsTab v-if="tab === 'grafiken'" v-model="graphics" />
    <SoundsTab v-else-if="tab === 'toene'" v-model="sounds" />
    <MissionsTab v-else-if="tab === 'einsaetze'" v-model="missions" />
    <template v-else-if="tab === 'meldungen'">
      <div v-if="messages?.length || profiles.length || posts.length" class="boxes cases">
        <article v-for="item in messages" :key="`m${item.messageId}`" class="box">
          <div class="page-head">
            <h2>Nachricht von {{ item.subject.name }}</h2>
            <button v-if="admin.can('PLAYERS_VIEW')" class="btn btn-small" @click="admin.go('spieler', item.subject.id)">Profil</button>
          </div>
          <p class="muted">{{ item.alliance ? `Verbund ${item.alliance}` : 'Verbund aufgelöst' }} · {{ history(item.subject) }}</p>
          <ul class="context">
            <li v-for="line in item.context" :key="line.id" :class="{ reported: line.reported }">
              <time class="muted">{{ formatDateTime(line.createdAt) }}</time>
              <span><strong>{{ line.author }}</strong><template v-if="line.recipient"> flüstert an {{ line.recipient }}</template>: {{ line.text }} <em v-if="line.deleted" class="muted">gelöscht</em></span>
            </li>
          </ul>
          <p class="muted">Gemeldet von <template v-for="(r, i) in item.reporters" :key="r.id">{{ i ? ', ' : '' }}<button v-if="admin.can('PLAYERS_VIEW')" type="button" class="link" @click="admin.go('spieler', r.id)">{{ r.name }}</button><template v-else>{{ r.name }}</template></template></p>
          <MeasureForm v-if="admin.can('MODERATION_REPORTS')" resolves message="Nachricht" :apply="(body) => adminApi.resolveMessage(item.messageId, body)" @done="load" />
        </article>
        <article v-for="item in posts" :key="`f${item.postId}`" class="box">
          <div class="page-head">
            <h2>Forum: Beitrag von {{ item.subject?.name ?? item.author ?? 'jemandem auf Discord' }}</h2>
            <button v-if="item.subject && admin.can('PLAYERS_VIEW')" class="btn btn-small" @click="admin.go('spieler', item.subject.id)">Profil</button>
          </div>
          <p class="muted">Thema „{{ item.title }}“ in „{{ item.board }}“, {{ formatDateTime(item.at) }} · {{ item.subject ? history(item.subject) : 'auf Discord geschrieben, ohne Spielkonto' }}</p>
          <p class="post">{{ item.text }}</p>
          <ul class="context">
            <li v-for="r in item.reporters" :key="r.id"><time class="muted">{{ formatDateTime(r.at) }}</time><span><strong>{{ r.name }}</strong>: {{ r.reason }}</span></li>
          </ul>
          <MeasureForm v-if="admin.can('MODERATION_REPORTS')" resolves message="Beitrag" :none="!item.subject" :apply="(body) => adminApi.resolvePost(item.postId, body)" @done="load" />
        </article>
        <article v-for="item in profiles" :key="`p${item.subject.id}`" class="box">
          <div class="page-head">
            <h2>Profil von {{ item.subject.name }}</h2>
            <button v-if="admin.can('PLAYERS_VIEW')" class="btn btn-small" @click="admin.go('spieler', item.subject.id)">Profil</button>
          </div>
          <p class="muted">{{ history(item.subject) }}</p>
          <ul class="context">
            <li v-for="r in item.reporters" :key="r.id"><time class="muted">{{ formatDateTime(r.at) }}</time><span><strong>{{ r.name }}</strong>: {{ r.reason }}</span></li>
          </ul>
          <MeasureForm v-if="admin.can('MODERATION_REPORTS')" resolves :apply="(body) => adminApi.resolveProfile(item.subject.id, body)" @done="load" />
        </article>
      </div>
      <EmptyNote v-if="messages && !messages.length && !profiles.length && !posts.length" icon="shield" title="Keine offenen Meldungen">Meldet ein Spieler eine Nachricht, ein Profil oder einen Beitrag, steht der Fall hier.</EmptyNote>
    </template>

    <ClinicGroupsTab v-else-if="tab === 'kliniken'" />
    <WordsTab v-else />
  </section>
</template>

<style scoped>
.cases { grid-template-columns: repeat(auto-fit, minmax(min(460px, 100%), 1fr)); }
.page-head h2 { margin-right: auto; }
.context { margin: 0; padding: 0; list-style: none; }
.context li { display: flex; gap: 10px; padding: 3px 8px; border-left: 3px solid transparent; overflow-wrap: anywhere; }
.context time { flex: none; }
.context .reported { border-color: var(--brand-red); background: #3a1316; }
.post { max-height: 260px; overflow: auto; padding: 8px; border-left: 3px solid var(--brand-red); background: #3a1316; white-space: pre-wrap; overflow-wrap: anywhere; }
</style>
