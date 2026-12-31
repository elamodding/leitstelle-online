<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { formatDateTime, formatNumber } from '@/lib/format'
import { imageUrl, summaryOf } from '@/lib/graphics'
import type { GalleryEntry } from '@/lib/types'
import { adminApi } from '../../api'
import EmptyNote from '../../components/EmptyNote.vue'
import ReasonButton from '../../components/ReasonButton.vue'
import { useAdmin } from '../../store'
import type { GraphicsWork, UploadedImage } from '../../types'
import AlliancePicturesCheck from './AlliancePicturesCheck.vue'
import PackContents from './PackContents.vue'

/** Grafikpacks freigeben, Meldungen zur Gestaltung bearbeiten und Bilder der Spieler prüfen. */
const work = defineModel<GraphicsWork>()
const PACK_PAGE = 24
const IMAGE_PAGE = 60
const KINDS = { VEHICLE: 'Fahrzeug', ICON: 'Symbol', BANNER: 'Banner' }
const admin = useAdmin()
const area = ref<'work' | 'gallery' | 'images' | 'alliances'>('work')
const packs = ref<GalleryEntry[]>([])
const packQuery = ref('')
const packPage = ref(0)
const images = ref<UploadedImage[]>([])
const imageQuery = ref('')
const imageUser = ref(0)
const imagePage = ref(0)
const busy = ref(false)

const loadWork = async () => {
  const result = await admin.attempt(adminApi.graphics)
  if (result) work.value = result
}
async function loadPacks(page = 0) {
  const result = await admin.attempt(() => adminApi.publishedPacks(packQuery.value.trim(), page))
  if (!result) return
  packPage.value = page
  packs.value = result
}
async function loadImages(page = 0) {
  const result = await admin.attempt(() => adminApi.playerImages(imageQuery.value.trim(), imageUser.value, page))
  if (!result) return
  imagePage.value = page
  images.value = result
}
onMounted(loadWork)

function open(next: typeof area.value) {
  area.value = next
  if (next === 'gallery') void loadPacks()
  if (next === 'images') void loadImages()
}
/** Bilder eines gemeldeten Spielers. */
function inspect(user: number, name: string) {
  imageQuery.value = name
  imageUser.value = user
  open('images')
}
async function act(action: () => Promise<unknown>, text: string) {
  busy.value = true
  const done = await admin.attempt(() => action().then(() => true))
  busy.value = false
  // Auch nach einem Fehler neu laden, denn vielleicht hat jemand anderes schon entschieden.
  await Promise.all([loadWork(), area.value === 'gallery' && loadPacks(packPage.value), area.value === 'images' && loadImages(imagePage.value)])
  if (done) admin.notify(text)
}
</script>

<template>
  <div class="graphics">
    <nav class="tabbar" aria-label="Grafiken">
      <button type="button" :aria-pressed="area === 'work'" @click="open('work')">Zu erledigen ({{ (work?.pending.length ?? 0) + (work?.images.length ?? 0) + (work?.reports.length ?? 0) }})</button>
      <button type="button" :aria-pressed="area === 'gallery'" @click="open('gallery')">Galerie</button>
      <button type="button" :aria-pressed="area === 'images'" @click="imageUser = 0; imageQuery = ''; open('images')">Alle Bilder</button>
      <button type="button" :aria-pressed="area === 'alliances'" @click="open('alliances')">Verbünde</button>
    </nav>

    <template v-if="area === 'work'">
      <p v-if="work" class="muted">Bilder: {{ formatNumber(work.usage.images) }} mit {{ formatNumber(Math.round(work.usage.bytes / 1_000_000)) }} MB. Packs: {{ formatNumber(work.usage.packs) }}, in der Galerie: {{ formatNumber(work.usage.published) }}. Grenzen und Schalter stehen unter „Spieleinstellungen“.</p>
      <article v-for="pack in work?.pending" :key="`p${pack.id}`" class="box">
        <h2>{{ pack.name }} <small class="muted">{{ pack.update ? 'neue Fassung' : 'neu' }}</small></h2>
        <p class="muted">von {{ pack.author }} · {{ summaryOf(pack.content) }} · {{ formatDateTime(pack.updatedAt) }}</p>
        <p v-if="pack.description" class="text">{{ pack.description }}</p>
        <PackContents :content="pack.content" />
        <p class="muted">Achte auf echte Logos, Kennzeichen, Gesichter und Bilder, die offensichtlich aus anderen Spielen stammen.</p>
        <div class="actions">
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small btn-primary" :disabled="busy" @click="act(() => adminApi.approvePack(pack.id), 'Grafikpack freigegeben')">Freigeben</button>
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Ablehnen" :text="`${pack.author} kann das Pack weiter selbst verwenden und nach einer Änderung neu einreichen.`" :disabled="busy" @confirm="act(() => adminApi.rejectPack(pack.id, $event), 'Grafikpack abgelehnt')">Ablehnen</ReasonButton>
          <button class="btn btn-small" @click="inspect(pack.authorId, pack.author)">Bilder des Spielers</button>
        </div>
      </article>
      <section v-if="work?.images.length" class="box">
        <h2>Bilder für die Bildersuche</h2>
        <p class="muted">Freigegebene Bilder kann jeder Spieler finden und übernehmen. Achte auf echte Logos ohne Erlaubnis, Gesichter und Kennzeichen, und ob der Name zum Bild passt. Beim Ablehnen behält der Spieler sein Bild.</p>
        <ul class="images">
          <li v-for="image in work.images" :key="image.id">
            <img :src="imageUrl(image.id)" alt="" loading="lazy" />
            <strong :title="image.name">{{ image.name }}</strong>
            <span class="muted">{{ image.user }}<br />{{ KINDS[image.kind] }}, {{ formatDateTime(image.createdAt) }}</span>
            <div class="actions">
              <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small btn-primary" :disabled="busy" @click="act(() => adminApi.approveImage(image.id), 'Bild freigegeben')">Freigeben</button>
              <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Ablehnen" :text="`${image.user} kann das Bild weiter selbst verwenden.`" :disabled="busy" @confirm="act(() => adminApi.rejectImage(image.id, $event), 'Bild abgelehnt')">Ablehnen</ReasonButton>
            </div>
          </li>
        </ul>
      </section>
      <article v-for="report in work?.reports" :key="`r${report.userId ?? 0}-${report.packId ?? 0}`" class="box">
        <h2>{{ report.userId ? `Gestaltung von ${report.name} gemeldet` : `Grafikpack „${report.name}“ gemeldet` }}</h2>
        <ul><li v-for="(r, i) in report.reporters" :key="i"><strong>{{ r.name }}</strong>, {{ formatDateTime(r.at) }}: {{ r.reason }}</li></ul>
        <div class="actions">
          <button v-if="report.userId" class="btn btn-small" @click="inspect(report.userId, report.name)">Bilder ansehen</button>
          <button v-else class="btn btn-small" @click="packQuery = report.name; open('gallery')">In der Galerie zeigen</button>
          <button v-if="admin.can('MODERATION_REVIEW')" class="btn btn-small" :disabled="busy" @click="act(() => adminApi.closeGraphicsReport(report), 'Meldung erledigt')">Erledigt</button>
        </div>
      </article>
      <EmptyNote v-if="work && !work.pending.length && !work.images.length && !work.reports.length" icon="palette" title="Nichts zu tun">Es gibt keine Einreichungen und keine Meldungen.</EmptyNote>
    </template>

    <template v-else-if="area === 'gallery'">
      <form class="search" @submit.prevent="loadPacks()"><input v-model="packQuery" class="input" type="search" placeholder="Pack oder Spieler" aria-label="Galerie durchsuchen" /><button class="btn">Suchen</button></form>
      <article v-for="pack in packs" :key="pack.id" class="box">
        <h2>{{ pack.name }}</h2>
        <p class="muted">von {{ pack.author }} · {{ summaryOf(pack.content) }} · {{ pack.users }}-mal übernommen</p>
        <p v-if="pack.description" class="text">{{ pack.description }}</p>
        <PackContents :content="pack.content" />
        <div class="actions">
          <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Aus der Galerie nehmen" text="Das Pack verschwindet auch bei allen, die es übernommen haben." :disabled="busy" @confirm="act(() => adminApi.removePack(pack.id, $event), 'Grafikpack entfernt')">Aus der Galerie nehmen</ReasonButton>
        </div>
      </article>
      <p v-if="!packs.length" class="empty">Keine freigegebenen Packs gefunden.</p>
      <div class="actions"><button v-if="packPage" class="btn" @click="loadPacks(packPage - 1)">Zurück</button><button v-if="packs.length === PACK_PAGE" class="btn" @click="loadPacks(packPage + 1)">Weiter</button></div>
    </template>

    <AlliancePicturesCheck v-else-if="area === 'alliances'" />

    <template v-else>
      <form class="search" @submit.prevent="imageUser = 0; loadImages()"><input v-model="imageQuery" class="input" type="search" placeholder="Name des Spielers" aria-label="Bilder eines Spielers suchen" /><button class="btn">Suchen</button></form>
      <ul class="images">
        <li v-for="image in images" :key="image.id">
          <img :src="imageUrl(image.id)" alt="" loading="lazy" />
          <strong>{{ image.name }}</strong>
          <span class="muted">{{ image.uploader ?? 'Gelöschtes Konto' }}{{ image.blocked ? ' (gesperrt)' : '' }}<template v-if="image.uploaderId !== image.userId">, Mitarbeiter bei {{ image.user }}</template><br />{{ KINDS[image.kind] }}, {{ Math.ceil(image.bytes / 1024) }} KB, {{ image.used ? 'in Verwendung' : 'unbenutzt' }}{{ image.share === 'APPROVED' ? ', in der Bildersuche' : '' }}{{ image.copy ? ', aus der Bildersuche übernommen' : '' }}<br />{{ formatDateTime(image.createdAt) }}</span>
          <div class="actions">
            <ReasonButton v-if="admin.can('MODERATION_REVIEW') && image.share === 'APPROVED'" title="Aus der Bildersuche nehmen" text="Der Spieler behält das Bild. Wer es schon übernommen hat, auch." :disabled="busy" @confirm="act(() => adminApi.rejectImage(image.id, $event), 'Bild aus der Bildersuche genommen')">Aus der Suche nehmen</ReasonButton>
            <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Bild löschen" text="Das Bild verschwindet sofort überall, auch aus Packs in der Galerie, dazu das Original und alle Kopien aus der Bildersuche." :disabled="busy" @confirm="act(() => adminApi.deletePlayerImage(image.id, $event), 'Bild gelöscht')">Löschen</ReasonButton>
            <ReasonButton v-if="admin.can('MODERATION_REVIEW') && image.uploaderId" :title="image.blocked ? 'Gestalten erlauben' : 'Gestalten sperren'" :text="image.blocked ? `${image.uploader} darf danach wieder Bilder hochladen.` : `${image.uploader} kann danach nichts mehr hochladen, ändern oder einreichen.`" :disabled="busy" @confirm="act(() => adminApi.blockDesigner(image.uploaderId!, !image.blocked, $event), image.blocked ? 'Gestalten erlaubt' : 'Gestalten gesperrt')">{{ image.blocked ? 'Entsperren' : 'Spieler sperren' }}</ReasonButton>
          </div>
        </li>
      </ul>
      <p v-if="!images.length" class="empty">Keine Bilder gefunden.</p>
      <div class="actions"><button v-if="imagePage" class="btn" @click="loadImages(imagePage - 1)">Zurück</button><button v-if="images.length === IMAGE_PAGE" class="btn" @click="loadImages(imagePage + 1)">Weiter</button></div>
    </template>
  </div>
</template>

<style scoped>
.graphics { display: grid; gap: 14px; }
.graphics > * { min-width: 0; }
.box { display: grid; gap: 8px; }
.text { overflow-wrap: anywhere; }
.search { display: flex; gap: 6px; max-width: 420px; }
.images { display: grid; grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
.images li { display: grid; gap: 6px; align-content: start; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.images img { width: 100%; height: 100px; object-fit: contain; background: var(--surface-3); }
.images strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
