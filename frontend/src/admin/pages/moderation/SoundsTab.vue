<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { soundUrl, summaryOf } from '@/lib/soundpack'
import type { SoundGalleryEntry } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ReasonButton from '../../components/ReasonButton.vue'
import { useAdmin } from '../../store'
import type { SoundsWork, UploadedSound } from '../../types'
import SoundContents from './SoundContents.vue'

/** Soundpacks freigeben, Meldungen bearbeiten und Töne der Spieler prüfen. */
const work = defineModel<SoundsWork>()
const PACK_PAGE = 24
const FILE_PAGE = 60
const admin = useAdmin()
const area = ref<'work' | 'gallery' | 'files'>('work')
const packs = ref<SoundGalleryEntry[]>([])
const packQuery = ref('')
const packPage = ref(0)
const files = ref<UploadedSound[]>([])
const fileQuery = ref('')
const filePage = ref(0)
const busy = ref(false)

const loadWork = async () => {
  const result = await admin.attempt(adminApi.sounds)
  if (result) work.value = result
}
async function loadPacks(page = 0) {
  const result = await admin.attempt(() => adminApi.publishedSoundPacks(packQuery.value.trim(), page))
  if (!result) return
  packPage.value = page
  packs.value = result
}
async function loadFiles(page = 0) {
  const result = await admin.attempt(() => adminApi.playerSounds(fileQuery.value.trim(), page))
  if (!result) return
  filePage.value = page
  files.value = result
}
onMounted(loadWork)

function open(next: typeof area.value) {
  area.value = next
  if (next === 'gallery') void loadPacks()
  if (next === 'files') void loadFiles()
}
function inspect(name: string) {
  fileQuery.value = name
  open('files')
}
async function act(action: () => Promise<unknown>, text: string) {
  busy.value = true
  const done = await admin.attempt(() => action().then(() => true))
  busy.value = false
  // Auch nach einem Fehler neu laden, denn vielleicht hat jemand anderes schon entschieden.
  await Promise.all([loadWork(), area.value === 'gallery' && loadPacks(packPage.value), area.value === 'files' && loadFiles(filePage.value)])
  if (done) admin.notify(text)
}
</script>

<template>
  <div class="sounds">
    <nav class="tabbar" aria-label="Töne">
      <button type="button" :aria-pressed="area === 'work'" @click="open('work')">Zu erledigen ({{ (work?.pending.length ?? 0) + (work?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="area === 'gallery'" @click="open('gallery')">Galerie</button>
      <button type="button" :aria-pressed="area === 'files'" @click="fileQuery = ''; open('files')">Alle Töne</button>
    </nav>

    <template v-if="area === 'work'">
      <p v-if="work" class="muted">Töne: {{ formatNumber(work.usage.files) }} mit {{ formatNumber(Math.round(work.usage.bytes / 1_000_000)) }} MB. Packs: {{ formatNumber(work.usage.packs) }}, in der Galerie: {{ formatNumber(work.usage.published) }}. Grenzen und Schalter stehen unter „Spieleinstellungen“.</p>
      <article v-for="pack in work?.pending" :key="`p${pack.id}`" class="box">
        <h2>{{ pack.name }} <small class="muted">{{ pack.update ? 'neue Fassung' : 'neu' }}</small></h2>
        <p class="muted">von {{ pack.author }} · {{ summaryOf(pack.content) }} · {{ formatDateTime(pack.updatedAt) }}</p>
        <p v-if="pack.description" class="text">{{ pack.description }}</p>
        <SoundContents :content="pack.content" :files="pack.files" />
        <p class="muted">Hör jeden Ton ganz an. Achte auf bekannte Musik, Stimmen echter Personen, Beleidigungen, erschreckend laute Stellen und Töne, die offensichtlich aus anderen Spielen stammen.</p>
        <div class="actions">
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small btn-primary" :disabled="busy" @click="act(() => adminApi.approveSoundPack(pack.id), 'Soundpack freigegeben')">Freigeben</button>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Ablehnen" :text="`${pack.author} kann das Pack weiter selbst verwenden und nach einer Änderung neu einreichen.`" :disabled="busy" @confirm="act(() => adminApi.rejectSoundPack(pack.id, $event), 'Soundpack abgelehnt')">Ablehnen</ReasonButton>
          <button class="btn btn-small" @click="inspect(pack.author)">Töne des Spielers</button>
        </div>
      </article>
      <article v-for="report in work?.reports" :key="`r${report.packId}`" class="box">
        <h2>Soundpack „{{ report.name }}“ gemeldet</h2>
        <ul><li v-for="(r, i) in report.reporters" :key="i"><strong>{{ r.name }}</strong>, {{ formatDateTime(r.at) }}: {{ r.reason }}</li></ul>
        <div class="actions">
          <button class="btn btn-small" @click="packQuery = report.name; open('gallery')">In der Galerie zeigen</button>
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="act(() => adminApi.closeSoundReport(report.packId), 'Meldung erledigt')">Erledigt</button>
        </div>
      </article>
      <EmptyNote v-if="work && !work.pending.length && !work.reports.length" icon="sound" title="Nichts zu tun">Es gibt keine Einreichungen und keine Meldungen.</EmptyNote>
    </template>

    <template v-else-if="area === 'gallery'">
      <form class="search" @submit.prevent="loadPacks()"><input v-model="packQuery" class="input" type="search" placeholder="Pack oder Spieler" aria-label="Galerie durchsuchen" /><button class="btn">Suchen</button></form>
      <article v-for="pack in packs" :key="pack.id" class="box">
        <h2>{{ pack.name }}</h2>
        <p class="muted">von {{ pack.author }} · {{ summaryOf(pack.content) }} · {{ pack.users }}-mal übernommen</p>
        <p v-if="pack.description" class="text">{{ pack.description }}</p>
        <SoundContents :content="pack.content" :files="pack.files" />
        <div class="actions">
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Aus der Galerie nehmen" text="Das Pack verschwindet auch bei allen, die es übernommen haben." :disabled="busy" @confirm="act(() => adminApi.removeSoundPack(pack.id, $event), 'Soundpack entfernt')">Aus der Galerie nehmen</ReasonButton>
        </div>
      </article>
      <p v-if="!packs.length" class="empty">Keine freigegebenen Packs gefunden.</p>
      <div class="actions"><button v-if="packPage" class="btn" @click="loadPacks(packPage - 1)">Zurück</button><button v-if="packs.length === PACK_PAGE" class="btn" @click="loadPacks(packPage + 1)">Weiter</button></div>
    </template>

    <template v-else>
      <form class="search" @submit.prevent="loadFiles()"><input v-model="fileQuery" class="input" type="search" placeholder="Name des Spielers" aria-label="Töne eines Spielers suchen" /><button class="btn">Suchen</button></form>
      <ul class="files">
        <li v-for="file in files" :key="file.id">
          <strong>{{ file.name }}</strong>
          <audio controls preload="none" :src="soundUrl(file.id)" />
          <span class="muted">{{ file.uploader ?? 'Gelöschtes Konto' }}{{ file.blocked ? ' (gesperrt)' : '' }}<template v-if="file.uploaderId !== file.userId">, Mitarbeiter bei {{ file.user }}</template><br />{{ file.seconds.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }} s, {{ Math.ceil(file.bytes / 1024) }} KB, {{ file.used ? 'in Verwendung' : 'unbenutzt' }}<br />{{ formatDateTime(file.createdAt) }}</span>
          <div class="actions">
            <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Ton löschen" text="Der Ton verschwindet sofort überall, auch aus Packs in der Galerie." :disabled="busy" @confirm="act(() => adminApi.deletePlayerSound(file.id, $event), 'Ton gelöscht')">Löschen</ReasonButton>
            <ReasonButton v-if="admin.can('MODERATION_REVIEW') && file.uploaderId" :title="file.blocked ? 'Gestalten erlauben' : 'Gestalten sperren'" :text="file.blocked ? `${file.uploader} darf danach wieder Bilder und Töne hochladen.` : `${file.uploader} kann danach nichts mehr hochladen, ändern oder einreichen.`" :disabled="busy" @confirm="act(() => adminApi.blockDesigner(file.uploaderId!, !file.blocked, $event), file.blocked ? 'Gestalten erlaubt' : 'Gestalten gesperrt')">{{ file.blocked ? 'Entsperren' : 'Spieler sperren' }}</ReasonButton>
          </div>
        </li>
      </ul>
      <p v-if="!files.length" class="empty">Keine Töne gefunden.</p>
      <div class="actions"><button v-if="filePage" class="btn" @click="loadFiles(filePage - 1)">Zurück</button><button v-if="files.length === FILE_PAGE" class="btn" @click="loadFiles(filePage + 1)">Weiter</button></div>
    </template>
  </div>
</template>

<style scoped>
.sounds { display: grid; gap: 14px; }
.sounds > * { min-width: 0; }
.box { display: grid; gap: 8px; }
.text { overflow-wrap: anywhere; }
.search { display: flex; gap: 6px; max-width: 420px; }
.files { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
.files li { display: grid; gap: 6px; align-content: start; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.files audio { width: 100%; height: 34px; }
.files strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
