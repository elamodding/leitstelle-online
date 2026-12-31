<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import type { OwnMissionEntry } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import ReasonButton from '../../components/ReasonButton.vue'
import { useAdmin } from '../../store'
import type { MissionContent, OwnMissionWork } from '../../types'
import MissionFacts from './MissionFacts.vue'
import MissionRework from './MissionRework.vue'

/** Von Spielern gebaute Einsätze freigeben, überarbeiten und ins Spiel für alle übernehmen. */
const work = defineModel<OwnMissionWork>()
const PAGE = 24
const admin = useAdmin()
const area = ref<'work' | 'gallery'>('work')
const published = ref<OwnMissionEntry[]>([])
const blocked = ref<number[]>([])
const query = ref('')
const org = ref('')
const page = ref(0)
const busy = ref(false)
/** Wird gerade überarbeitet. */
const editing = ref<{ mission: OwnMissionEntry; approve: boolean }>()

const loadWork = async () => {
  const result = await admin.attempt(adminApi.ownMissions)
  if (result) work.value = result
}
async function loadPublished(next = 0) {
  const result = await admin.attempt(() => adminApi.publishedMissions(query.value.trim(), org.value, next))
  if (!result) return
  page.value = next
  published.value = result.missions
  blocked.value = result.blocked
}
onMounted(loadWork)
function open(next: typeof area.value) {
  area.value = next
  if (next === 'gallery') void loadPublished()
}
async function act(action: () => Promise<unknown>, text: string) {
  busy.value = true
  const done = await admin.attempt(() => action().then(() => true))
  busy.value = false
  // Auch nach einem Fehler neu laden, denn vielleicht hat jemand anderes schon entschieden.
  await Promise.all([loadWork(), area.value === 'gallery' && loadPublished(page.value)])
  if (done) admin.notify(text)
  return !!done
}
async function rework(data: MissionContent) {
  const now = editing.value
  if (!now) return
  const { id, updatedAt } = now.mission
  if (await act(() => (now.approve ? adminApi.approveMission(id, updatedAt, data) : adminApi.editPublishedMission(id, updatedAt, data)), now.approve ? 'Geändert und freigegeben' : 'Einsatz geändert')) editing.value = undefined
}
const isBlocked = (id: number) => (area.value === 'gallery' ? blocked.value : work.value?.blocked ?? []).includes(id)
const block = (m: OwnMissionEntry, reason: string) => {
  const next = !isBlocked(m.authorId)
  return act(() => adminApi.blockMissionAuthor(m.authorId, next, reason), next ? 'Bauen gesperrt' : 'Bauen erlaubt')
}
</script>

<template>
  <div class="missions">
    <nav class="tabbar" aria-label="Einsätze der Spieler">
      <button type="button" :aria-pressed="area === 'work'" @click="open('work')">Zu erledigen ({{ (work?.pending.length ?? 0) + (work?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="area === 'gallery'" @click="open('gallery')">Galerie</button>
    </nav>

    <template v-if="area === 'work'">
      <article v-for="m in work?.pending" :key="`p${m.id}`" class="box">
        <h2>{{ m.data.keyword }} <small class="muted">{{ m.update ? 'neue Fassung' : 'neu' }}</small></h2>
        <p class="muted">von {{ m.author }} · {{ formatDateTime(m.updatedAt) }} · {{ m.consent ? 'darf ins Spiel für alle' : 'nur für die Galerie' }}</p>
        <MissionFacts :mission="m.data" />
        <p v-if="m.credits !== undefined && m.credits !== m.data.credits"><strong>Andere Vergütung:</strong> Die freigegebene Fassung bringt {{ formatNumber(m.credits) }} Credits, diese {{ formatNumber(m.data.credits) }}. Soll der bisherige Wert bleiben, trag ihn unter „Ändern und freigeben“ ein.</p>
        <p class="muted">Achte auf echte Namen, abgeschriebene Texte und darauf, dass Bedarf und Lage zusammenpassen.</p>
        <div class="actions">
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small btn-primary" :disabled="busy" @click="act(() => adminApi.approveMission(m.id, m.updatedAt), 'Einsatz freigegeben')">Freigeben</button>
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="editing = { mission: m, approve: true }">Ändern und freigeben</button>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Ablehnen" :text="`${m.author} kann den Einsatz ändern und neu einreichen.`" :disabled="busy" @confirm="act(() => adminApi.rejectMission(m.id, $event), 'Einsatz abgelehnt')">Ablehnen</ReasonButton>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" :title="isBlocked(m.authorId) ? 'Bauen erlauben' : 'Bauen sperren'" :text="isBlocked(m.authorId) ? `${m.author} darf danach wieder Einsätze bauen.` : `${m.author} kann danach nichts mehr bauen oder einreichen.`" :disabled="busy" @confirm="block(m, $event)">{{ isBlocked(m.authorId) ? 'Bauen erlauben' : 'Bauen sperren' }}</ReasonButton>
        </div>
      </article>
      <article v-for="r in work?.reports" :key="`r${r.mission.id}`" class="box">
        <h2>„{{ r.mission.data.keyword }}“ gemeldet</h2>
        <p class="muted">von {{ r.mission.author }}</p>
        <ul><li v-for="(who, i) in r.reporters" :key="i"><strong>{{ who.name }}</strong>, {{ formatDateTime(who.at) }}: {{ who.reason }}</li></ul>
        <MissionFacts :mission="r.mission.data" />
        <div class="actions">
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="act(() => adminApi.closeMissionReports(r.mission.id), 'Meldung erledigt')">Erledigt</button>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Aus der Galerie nehmen" text="Der Einsatz verschwindet auch bei allen, die ihn übernommen haben." :disabled="busy" @confirm="act(() => adminApi.removeMission(r.mission.id, $event), 'Einsatz entfernt')">Aus der Galerie nehmen</ReasonButton>
        </div>
      </article>
      <EmptyNote v-if="work && !work.pending.length && !work.reports.length" icon="missions" title="Nichts zu tun">Es gibt keine Einreichungen und keine Meldungen.</EmptyNote>
    </template>

    <template v-else>
      <form class="search" @submit.prevent="loadPublished()">
        <input v-model="query" class="input" type="search" placeholder="Stichwort oder Spieler" aria-label="Galerie durchsuchen" />
        <select v-model="org" class="input" aria-label="Organisation" @change="loadPublished()"><option value="">Alle Organisationen</option><option v-for="key in ORG_KEYS" :key="key" :value="key">{{ ORGS[key].name }}</option></select>
        <button class="btn">Suchen</button>
      </form>
      <article v-for="m in published" :key="m.id" class="box">
        <h2>{{ m.data.keyword }} <small v-if="m.key" class="muted">im Spiel für alle</small></h2>
        <p class="muted">von {{ m.author }} · {{ m.users }}-mal übernommen · {{ m.consent ? 'einverstanden mit dem Spiel für alle' : 'noch nicht einverstanden mit dem Spiel für alle' }}</p>
        <MissionFacts :mission="m.data" />
        <div class="actions">
          <ConfirmButton
            v-if="m.consent && admin.can('CONTENT_EDIT')" small :title="m.key ? 'Fassung im Spiel ersetzen' : 'Ins Spiel übernehmen'" :disabled="busy"
            :text="m.key ? 'Die Fassung im Spiel wird durch diese ersetzt, auch wenn sie unter „Inhalte“ geändert wurde.' : 'Der Einsatz kann danach bei allen Spielern entstehen. Du findest ihn unter „Inhalte“. Wer ihn gebaut hat, bekommt beim ersten Mal die Belohnung.'"
            @confirm="act(() => adminApi.takeOverMission(m.id, m.updatedAt), 'Einsatz ist im Spiel')"
          >{{ m.key ? 'Im Spiel ersetzen' : 'Ins Spiel übernehmen' }}</ConfirmButton>
          <button v-if="!m.consent && admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="act(() => adminApi.askMissionConsent(m.id), 'Nachricht verschickt')">Um Einverständnis bitten</button>
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="editing = { mission: m, approve: false }">Ändern</button>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Aus der Galerie nehmen" text="Der Einsatz verschwindet auch bei allen, die ihn übernommen haben." :disabled="busy" @confirm="act(() => adminApi.removeMission(m.id, $event), 'Einsatz entfernt')">Aus der Galerie nehmen</ReasonButton>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" :title="isBlocked(m.authorId) ? 'Bauen erlauben' : 'Bauen sperren'" :text="isBlocked(m.authorId) ? `${m.author} darf danach wieder Einsätze bauen.` : `${m.author} kann danach nichts mehr bauen oder einreichen.`" :disabled="busy" @confirm="block(m, $event)">{{ isBlocked(m.authorId) ? 'Bauen erlauben' : 'Bauen sperren' }}</ReasonButton>
        </div>
      </article>
      <p v-if="!published.length" class="empty">Keine freigegebenen Einsätze gefunden.</p>
      <div class="actions"><button v-if="page" class="btn" @click="loadPublished(page - 1)">Zurück</button><button v-if="published.length === PAGE" class="btn" @click="loadPublished(page + 1)">Weiter</button></div>
    </template>
    <MissionRework v-if="editing" :mission="editing.mission" :button="editing.approve ? 'Freigeben' : 'Speichern'" :busy="busy" @save="rework" @close="editing = undefined" />
  </div>
</template>

<style scoped>
.missions { display: grid; gap: 14px; }
.missions > * { min-width: 0; }
.search { display: flex; flex-wrap: wrap; gap: 6px; }
.search input { flex: 0 1 300px; }
.search select { width: auto; }
</style>
