<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../api'
import MeasureForm from '../components/MeasureForm.vue'
import { formatUntil, isActive } from '../dates'
import { useAdmin } from '../store'
import type { GraphicsWork, MessageCase, OwnMissionWork, ProfileCase, SoundsWork, Subject } from '../types'
import { useUnsaved } from '../unsaved'
import GraphicsTab from './moderation/GraphicsTab.vue'
import SoundsTab from './moderation/SoundsTab.vue'
import MissionsTab from './moderation/MissionsTab.vue'

const REFRESH_MS = 15_000
const admin = useAdmin()
const messages = ref<MessageCase[]>()
const graphics = ref<GraphicsWork>()
const sounds = ref<SoundsWork>()
const missions = ref<OwnMissionWork>()
const profiles = ref<ProfileCase[]>([])
const words = ref('')
const savedWords = ref('')
const tab = ref<'reports' | 'graphics' | 'sounds' | 'missions' | 'words'>('reports')
useUnsaved(() => words.value !== savedWords.value)
let timer: ReturnType<typeof setInterval> | undefined

async function load() {
  const [result, work, built, heard] = await Promise.all([admin.attempt(adminApi.reports), admin.attempt(adminApi.graphics), admin.attempt(adminApi.ownMissions), admin.attempt(adminApi.sounds)])
  if (work) graphics.value = work
  if (heard) sounds.value = heard
  if (built) missions.value = built
  if (!result) return
  messages.value = result.messages
  profiles.value = result.profiles
}
function showWords(list: string[]) {
  savedWords.value = list.join('\n')
  words.value = savedWords.value
}
onMounted(async () => {
  timer = setInterval(() => document.hidden || void load(), REFRESH_MS)
  await load()
  const list = await admin.attempt(adminApi.words)
  if (list) showWords(list)
})
onBeforeUnmount(() => clearInterval(timer))

async function saveWords() {
  const list = await admin.attempt(() => adminApi.saveWords(words.value.split('\n')))
  if (!list) return
  showWords(list)
  admin.notify('Wortfilter gespeichert')
}

const history = (s: Subject) => [
  s.warnings ? `${s.warnings} ${s.warnings === 1 ? 'Verwarnung' : 'Verwarnungen'}` : 'noch keine Verwarnung',
  s.mutedUntil && isActive(s.mutedUntil) && `stumm bis ${formatUntil(s.mutedUntil)}`,
  s.bannedUntil && isActive(s.bannedUntil) && `gesperrt bis ${formatUntil(s.bannedUntil)}`,
].filter(Boolean).join(', ')
</script>

<template>
  <section class="page">
    <div class="page-head"><h1>Moderation</h1></div>
    <nav class="tabbar" aria-label="Bereiche">
      <button type="button" :aria-pressed="tab === 'reports'" @click="tab = 'reports'">Meldungen ({{ (messages?.length ?? 0) + profiles.length }})</button>
      <button type="button" :aria-pressed="tab === 'graphics'" @click="tab = 'graphics'">Grafiken ({{ (graphics?.pending.length ?? 0) + (graphics?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="tab === 'sounds'" @click="tab = 'sounds'">Töne ({{ (sounds?.pending.length ?? 0) + (sounds?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="tab === 'missions'" @click="tab = 'missions'">Einsätze ({{ (missions?.pending.length ?? 0) + (missions?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="tab === 'words'" @click="tab = 'words'">Wortfilter</button>
    </nav>

    <GraphicsTab v-if="tab === 'graphics'" v-model="graphics" />
    <SoundsTab v-else-if="tab === 'sounds'" v-model="sounds" />
    <MissionsTab v-else-if="tab === 'missions'" v-model="missions" />
    <template v-else-if="tab === 'reports'">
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
        <p class="muted">Gemeldet von {{ item.reporters.map((r) => r.name).join(', ') }}</p>
        <MeasureForm resolves message :apply="(body) => adminApi.resolveMessage(item.messageId, body)" @done="load" />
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
        <MeasureForm resolves :apply="(body) => adminApi.resolveProfile(item.subject.id, body)" @done="load" />
      </article>
      <p v-if="messages && !messages.length && !profiles.length" class="empty">Keine offenen Meldungen.</p>
    </template>

    <form v-else class="box" @submit.prevent="saveWords">
      <p>Ein Eintrag je Zeile. Ohne Stern zählt nur das ganze Wort, <code>wort*</code> trifft auch Wörter, die so beginnen, <code>*wort*</code> jedes Vorkommen. Groß und klein ist egal.</p>
      <p class="muted">Im Chat und in Rückmeldungen erscheinen Sterne. Namen und Verbundstexte mit einem solchen Wort lehnt das Spiel ab.</p>
      <label class="field">Gesperrte Wörter <textarea v-model="words" class="input" rows="14" /></label>
      <div class="actions"><button class="btn btn-primary" :disabled="words === savedWords">Speichern</button></div>
    </form>
  </section>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
.context { margin: 0; padding: 0; list-style: none; }
.context li { display: flex; gap: 10px; padding: 3px 8px; border-left: 3px solid transparent; overflow-wrap: anywhere; }
.context time { flex: none; }
.context .reported { border-color: var(--brand-red); background: #3a1316; }
</style>
