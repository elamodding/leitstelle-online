<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { packDrafts, useGraphics } from '@/graphics'
import { confirmLeave } from '@/lib/leave'
import { api } from '@/lib/api'
import { imageUrl, previewOf, summaryOf } from '@/lib/graphics'
import type { ImageKind, OwnPack } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import GraphicsGallery from './GraphicsGallery.vue'
import PackEditor from './PackEditor.vue'
import PackMembers from './PackMembers.vue'
import PackPicture from './PackPicture.vue'

const emit = defineEmits<{ close: [] }>()
const SHARE = { PENDING: 'Freigabe wird geprüft', APPROVED: 'Für alle freigegeben', REJECTED: 'Nicht freigegeben', WITHDRAWN: 'Freigabe beendet' }
const KINDS: Record<ImageKind, string> = { VEHICLE: 'Fahrzeug', ICON: 'Symbol', BANNER: 'Banner' }
type Tab = 'packs' | 'gallery' | 'images'

const game = useGame()
const { overview, busy, usable, load, run } = useGraphics()
const tab = ref<Tab>('packs')
const tabs = computed(() => ([
  { key: 'packs', label: 'Meine Packs' }, { key: 'gallery', label: 'Galerie' }, { key: 'images', label: 'Meine Bilder' },
] as { key: Tab; label: string }[]).filter((t) => t.key !== 'gallery' || game.has('graphicGallery')))
const name = ref('')
const editing = ref<number>()
const editable = computed(() => [...overview.value?.packs ?? [], ...overview.value?.shared ?? []])
const edited = computed(() => editable.value.find((p) => p.id === editing.value))
const dirty = ref(false)
/** Rückfragen stehen beim Pack selbst, das Einreichen braucht außerdem die Zusage zu den Rechten. */
const asking = ref<{ id: number; what: 'delete' | 'submit' | 'withdraw' }>()
const rights = ref(false)
/** Wachen mit eigenem Pack behalten es, auch wenn das Konto ein anderes bekommt. */
const apart = computed(() => (overview.value?.stations ?? []).filter((s) => s.packId && s.packId !== overview.value?.packId))
async function alignStations() {
  if (await run(api.alignStations)) game.toast('Alle Wachen verwenden jetzt das Pack des Kontos.', 'success')
}
/** Vor der Freigabe eines Bildes fragt die Karte nach den Rechten. */
const offering = ref<string>()
const label = ref('')
function propose(id: string, name: string) {
  label.value = name
  offering.value = id
}
async function offer(id: string) {
  if (!await run(() => api.shareImage(id, label.value))) return
  offering.value = undefined
  game.toast('Das Team sieht sich dein Bild an, danach können es alle finden.', 'success')
}
const used = computed(() => (overview.value?.images ?? []).reduce((sum, i) => sum + i.bytes, 0) / 1_000_000)
onMounted(async () => {
  await load()
  editing.value = editable.value.find((p) => packDrafts.has(p.id))?.id
})

function mayLeave() {
  if (dirty.value && !confirmLeave('Die letzten Änderungen am Grafikpack sind nicht gespeichert. Trotzdem verlassen?')) return false
  if (editing.value !== undefined) packDrafts.delete(editing.value)
  return true
}
function edit(id: number | undefined) {
  if (editing.value !== undefined && !mayLeave()) return
  dirty.value = false
  editing.value = id
}
async function create() {
  const created = await run(() => api.createPack(name.value.trim()))
  if (!created || !('id' in created)) return
  name.value = ''
  edit(Number(created.id))
}
const ask = (id: number, what: 'delete' | 'submit' | 'withdraw') => {
  rights.value = false
  asking.value = { id, what }
}
async function confirm() {
  const { id, what } = asking.value!
  const done = await run(() => (what === 'delete' ? api.deletePack(id) : what === 'submit' ? api.submitPack(id) : api.withdrawPack(id)))
  if (!done) return
  asking.value = undefined
  if (what === 'submit') game.toast('Eingereicht. Das Team sieht sich dein Pack an, die Antwort kommt per Post.', 'success')
}
const stateOf = (pack: OwnPack) => [
  pack.published && `in der Galerie, ${pack.users}-mal übernommen`,
  pack.submission === 'PENDING' && 'wartet auf die Freigabe',
  pack.submission === 'REJECTED' && `nicht freigegeben: ${pack.reason}`,
].filter(Boolean).join(' · ')
</script>

<template>
  <BaseDialog wide title="Grafikpacks" :may-close="mayLeave" @close="emit('close')">
    <PackEditor v-if="edited" :key="edited.id" v-model:dirty="dirty" :pack="edited" @back="edit(undefined)" />
    <template v-else>
      <nav class="tabs" aria-label="Bereiche">
        <button v-for="t in tabs" :key="t.key" :aria-current="tab === t.key" @click="tab = t.key">{{ t.label }}</button>
      </nav>
      <p v-if="overview?.blocked" class="blocked" role="status">Das Team hat das Gestalten für dein Konto gesperrt. Du kannst Packs weiter auswählen, aber nichts hochladen oder ändern.</p>
      <p v-if="!overview" class="empty">Lädt …</p>
      <div v-else-if="tab === 'packs'" class="body">
        <label class="account">Dein ganzes Konto verwendet
          <select class="input" :value="overview.packId ?? ''" :disabled="busy" @change="run(() => api.choosePack(Number(($event.target as HTMLSelectElement).value) || null))">
            <option value="">die mitgelieferten Grafiken</option>
            <option v-for="p in usable" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <small class="muted">Einzelne Wachen können etwas anderes verwenden. Das stellst du in ihrem Fenster unter „Gestaltung“ ein. Dein Verbund sieht deine Gestaltung ebenfalls.</small>
        </label>
        <div v-if="apart.length" class="ask">
          <p>{{ apart.length === 1 ? 'Eine Wache verwendet' : `${apart.length} Wachen verwenden` }} ein eigenes Pack statt dem des Kontos: {{ apart.map((s) => game.buildings.get(s.buildingId)?.name).filter(Boolean).join(', ') }}</p>
          <div class="row"><button class="btn" :disabled="busy" @click="alignStations">Überall das Pack des Kontos verwenden</button></div>
        </div>
        <form v-if="!overview.blocked" class="row" @submit.prevent="create">
          <input v-model="name" class="input" maxlength="40" required placeholder="Name für ein neues Pack" aria-label="Name für ein neues Pack" />
          <button class="btn btn-primary" :disabled="busy || !name.trim() || overview.packs.length >= game.limits.graphicPacks">Neues Pack</button>
          <span class="muted">{{ overview.packs.length }} von {{ game.limits.graphicPacks }}</span>
        </form>
        <ul>
          <li v-for="pack in overview.packs" :key="pack.id">
            <div class="pictures"><PackPicture v-for="(p, i) in previewOf(pack.content)" :key="i" :picture="p" :height="130" lit flying /></div>
            <h3>{{ pack.name }}</h3>
            <p class="muted">{{ summaryOf(pack.content) }}</p>
            <p v-if="stateOf(pack)" class="state">{{ stateOf(pack) }}</p>
            <div v-if="asking?.id === pack.id" class="ask">
              <template v-if="asking.what === 'submit'">
                <p>Das Team prüft dein Pack. Danach kann es jeder übernehmen. Spätere Änderungen musst du neu einreichen.</p>
                <label class="check"><input v-model="rights" type="checkbox" /> Ich habe die Rechte an allen Bildern und darf sie hier teilen.</label>
              </template>
              <p v-else-if="asking.what === 'withdraw'">Das Pack verschwindet aus der Galerie und bei allen, die es übernommen haben.</p>
              <p v-else>Das Pack ist danach weg, auch aus der Galerie. Deine Bilder bleiben.</p>
              <div class="row">
                <button class="btn btn-primary" :disabled="busy || (asking.what === 'submit' && !rights)" @click="confirm">{{ { submit: 'Einreichen', withdraw: 'Zurückziehen', delete: 'Löschen' }[asking.what] }}</button>
                <button class="btn" @click="asking = undefined">Abbrechen</button>
              </div>
            </div>
            <div v-else class="row">
              <button class="btn" :disabled="overview.blocked" @click="edit(pack.id)">Bearbeiten</button>
              <button v-if="game.has('graphicGallery') && !overview.blocked" class="btn" @click="ask(pack.id, 'submit')">{{ pack.published ? 'Neue Fassung einreichen' : 'In die Galerie' }}</button>
              <button v-if="pack.published || pack.submission === 'PENDING'" class="btn" @click="ask(pack.id, 'withdraw')">Zurückziehen</button>
              <button class="btn btn-quiet" @click="ask(pack.id, 'delete')">Löschen</button>
            </div>
            <PackMembers :pack="pack" own />
          </li>
          <li v-for="pack in overview.shared" :key="pack.id">
            <div class="pictures"><PackPicture v-for="(p, i) in previewOf(pack.content)" :key="i" :picture="p" :height="130" lit flying /></div>
            <h3>{{ pack.name }}</h3>
            <p class="muted">von {{ pack.author }}, du arbeitest mit · {{ summaryOf(pack.content) }}</p>
            <div class="row"><button class="btn" :disabled="overview.blocked" @click="edit(pack.id)">Bearbeiten</button></div>
            <PackMembers :pack="pack" />
          </li>
          <li v-for="pack in overview.adopted" :key="pack.id">
            <div class="pictures"><PackPicture v-for="(p, i) in previewOf(pack.content)" :key="i" :picture="p" :height="130" lit flying /></div>
            <h3>{{ pack.name }}</h3>
            <p class="muted">von {{ pack.author }}, aus der Galerie · {{ summaryOf(pack.content) }}</p>
            <div class="row"><button class="btn btn-quiet" :disabled="busy" @click="run(() => api.dropPack(pack.id))">Nicht mehr verwenden</button></div>
          </li>
        </ul>
        <p v-if="!overview.packs.length && !overview.shared.length && !overview.adopted.length" class="empty">Mit einem Grafikpack bekommen deine Fahrzeuge echte Bilder mit eigenem Blaulicht. Leg eins an oder sieh dich in der Galerie um.</p>
      </div>
      <GraphicsGallery v-else-if="tab === 'gallery'" />
      <div v-else class="body">
        <p class="muted">{{ overview.images.length }} von {{ game.limits.graphicImages }} Bildern, {{ used.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }} von {{ game.limits.graphicMegabytes }} MB. Neue Bilder lädst du beim Gestalten hoch. Löschen lässt sich, was nirgends verwendet wird.<template v-if="game.has('imageSearch')"> Freigegebene Bilder finden andere in der Bildersuche und dürfen sie übernehmen.</template></p>
        <ul class="images">
          <li v-for="image in overview.images" :key="image.id">
            <img :src="imageUrl(image.id)" alt="" loading="lazy" />
            <strong>{{ image.name }}</strong>
            <span class="muted">{{ KINDS[image.kind] }}, {{ image.width }} × {{ image.height }}</span>
            <template v-if="game.has('imageSearch') && image.original && !overview.blocked">
              <span v-if="image.share" class="state">{{ SHARE[image.share] }}</span>
              <div v-if="offering === image.id" class="ask">
                <label>Name für die Suche<input v-model="label" class="input" maxlength="60" /></label>
                <p>Ich habe die Rechte an dem Bild, und jeder darf es verwenden.</p>
                <div class="row"><button class="btn btn-small btn-primary" :disabled="busy" @click="offer(image.id)">Freigeben</button><button class="btn btn-small" @click="offering = undefined">Abbrechen</button></div>
              </div>
              <button v-else-if="image.share === 'PENDING' || image.share === 'APPROVED'" class="btn btn-small" :disabled="busy" title="Wer es schon übernommen hat, behält es" @click="run(() => api.unshareImage(image.id))">Freigabe beenden</button>
              <button v-else class="btn btn-small" :disabled="busy" @click="propose(image.id, image.name)">Für alle freigeben</button>
            </template>
            <button class="btn btn-small" :disabled="busy || image.used" @click="run(() => api.deleteGraphic(image.id))">{{ image.used ? 'In Verwendung' : 'Löschen' }}</button>
          </li>
        </ul>
        <p v-if="!overview.images.length" class="empty">Du hast noch keine Bilder hochgeladen.</p>
      </div>
    </template>
  </BaseDialog>
</template>

<style scoped>
.tabs { position: sticky; top: 0; z-index: 2; display: flex; padding: 0 10px; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tabs button { padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); }
.tabs button[aria-current='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.blocked { margin: 14px 14px 0; padding: 10px 12px; background: #5a1c20; }
.body { display: grid; gap: 16px; padding: 14px; }
.account { display: grid; gap: 5px; max-width: 520px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
form.row .input { width: min(300px, 100%); }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(290px, 1fr)); gap: 12px; margin: 0; padding: 0; list-style: none; }
li { display: grid; gap: 7px; align-content: start; padding: 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.pictures { display: grid; grid-template-columns: 1fr 1fr; align-items: center; gap: 8px; min-height: 110px; padding: 10px; background: var(--surface-3); border-radius: var(--radius); }
.pictures > * { justify-self: center; width: 100%; }
.state { color: var(--fms-3); overflow-wrap: anywhere; }
.ask { display: grid; gap: 8px; padding: 10px; background: var(--surface-3); border-radius: var(--radius); }
.check { display: flex; align-items: flex-start; gap: 8px; }
.images { grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); }
.images img { width: 100%; height: 90px; object-fit: contain; }
.images strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
