<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useGame } from '@/game'
import { confirmLeave } from '@/lib/leave'
import { api } from '@/lib/api'
import { summaryOf } from '@/lib/soundpack'
import type { OwnSoundPack } from '@/lib/types'
import { endPreview, previewFile, soundDrafts, useSounds } from '@/sounds'
import BaseDialog from './BaseDialog.vue'
import PackMembers from './PackMembers.vue'
import SoundEditor from './SoundEditor.vue'
import SoundGallery from './SoundGallery.vue'
import SoundList from './SoundList.vue'

const emit = defineEmits<{ close: [] }>()
type Tab = 'packs' | 'gallery' | 'files'

const game = useGame()
const { overview, busy, usable, load, run } = useSounds()
const tab = ref<Tab>('packs')
const tabs = computed(() => ([
  { key: 'packs', label: 'Meine Packs' }, { key: 'gallery', label: 'Galerie' }, { key: 'files', label: 'Meine Töne' },
] as { key: Tab; label: string }[]).filter((t) => t.key !== 'gallery' || game.has('soundGallery')))
const name = ref('')
const editing = ref<number>()
const editable = computed(() => [...overview.value?.packs ?? [], ...overview.value?.shared ?? []])
const edited = computed(() => editable.value.find((p) => p.id === editing.value))
const dirty = ref(false)
/** Rückfragen stehen beim Pack selbst, das Einreichen braucht außerdem die Zusage zu den Rechten. */
const asking = ref<{ id: number; what: 'delete' | 'submit' | 'withdraw' }>()
const rights = ref(false)
const used = computed(() => (overview.value?.files ?? []).reduce((sum, i) => sum + i.bytes, 0) / 1_000_000)
onUnmounted(endPreview)
onMounted(async () => {
  await load()
  editing.value = editable.value.find((p) => soundDrafts.has(p.id))?.id
})

function mayLeave() {
  if (dirty.value && !confirmLeave('Die letzten Änderungen am Soundpack sind nicht gespeichert. Trotzdem verlassen?')) return false
  if (editing.value !== undefined) soundDrafts.delete(editing.value)
  return true
}
function edit(id: number | undefined) {
  if (editing.value !== undefined && !mayLeave()) return
  dirty.value = false
  editing.value = id
}
async function create() {
  const created = await run(() => api.createSoundPack(name.value.trim()))
  if (!created || !('id' in created)) return
  name.value = ''
  edit(Number(created.id))
}
async function use(pack: { id: number; name: string }) {
  if (await run(() => api.chooseSoundPack(pack.id))) game.toast(`Dein Spiel klingt jetzt nach „${pack.name}“`, 'success')
}
const ask = (id: number, what: 'delete' | 'submit' | 'withdraw') => {
  rights.value = false
  asking.value = { id, what }
}
async function confirm() {
  const { id, what } = asking.value!
  const done = await run(() => (what === 'delete' ? api.deleteSoundPack(id) : what === 'submit' ? api.submitSoundPack(id) : api.withdrawSoundPack(id)))
  if (!done) return
  asking.value = undefined
  if (what === 'submit') game.toast('Eingereicht. Das Team hört sich dein Pack an, die Antwort kommt per Post.', 'success')
}
const stateOf = (pack: OwnSoundPack) => [
  pack.published && `in der Galerie, ${pack.users}-mal übernommen`,
  pack.submission === 'PENDING' && 'wartet auf die Freigabe',
  pack.submission === 'REJECTED' && `nicht freigegeben: ${pack.reason}`,
].filter(Boolean).join(' · ')
</script>

<template>
  <BaseDialog wide title="Soundpacks" :may-close="mayLeave" @close="emit('close')">
    <SoundEditor v-if="edited" :key="edited.id" v-model:dirty="dirty" :pack="edited" @back="edit(undefined)" />
    <template v-else>
      <nav class="tabs" aria-label="Bereiche">
        <button v-for="t in tabs" :key="t.key" :aria-current="tab === t.key" @click="tab = t.key">{{ t.label }}</button>
      </nav>
      <p v-if="overview?.blocked" class="blocked" role="status">Das Team hat das Gestalten für dein Konto gesperrt. Du kannst Packs weiter auswählen, aber nichts hochladen oder ändern.</p>
      <p v-if="!overview" class="empty">Lädt …</p>
      <div v-else-if="tab === 'packs'" class="body">
        <label class="account">Dein Spiel klingt nach
          <select class="input" :value="overview.packId ?? ''" :disabled="busy" @change="run(() => api.chooseSoundPack(Number(($event.target as HTMLSelectElement).value) || null))">
            <option value="">den Tönen des Spiels</option>
            <option v-for="p in usable" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <small class="muted">Das gewählte Pack gilt für dein ganzes Spiel: für jede Wache und für jedes Fahrzeug auf der Karte, auch für die deines Verbunds. Hören kannst nur du es. Wie laut einzelne Töne sind, stellst du in den Einstellungen unter „Ton und Stimmen“ ein.</small>
        </label>
        <form v-if="!overview.blocked" class="row" @submit.prevent="create">
          <input v-model="name" class="input" maxlength="40" required placeholder="Name für ein neues Pack" aria-label="Name für ein neues Pack" />
          <button class="btn btn-primary" :disabled="busy || !name.trim() || overview.packs.length >= game.limits.soundPacks">Neues Pack</button>
          <span class="muted">{{ overview.packs.length }} von {{ game.limits.soundPacks }}</span>
        </form>
        <ul>
          <li v-for="pack in overview.packs" :key="pack.id" :class="{ chosen: overview.packId === pack.id }">
            <SoundList :content="pack.content" />
            <h3>{{ pack.name }}</h3>
            <p class="muted">{{ summaryOf(pack.content) }}</p>
            <p v-if="stateOf(pack)" class="state">{{ stateOf(pack) }}</p>
            <div v-if="asking?.id === pack.id" class="ask">
              <template v-if="asking.what === 'submit'">
                <p>Das Team prüft dein Pack. Danach kann es jeder übernehmen. Spätere Änderungen musst du neu einreichen.</p>
                <label class="check"><input v-model="rights" type="checkbox" /> Ich habe die Rechte an allen Tönen und darf sie hier teilen.</label>
              </template>
              <p v-else-if="asking.what === 'withdraw'">Das Pack verschwindet aus der Galerie und bei allen, die es übernommen haben.</p>
              <p v-else>Das Pack ist danach weg, auch aus der Galerie. Deine Töne bleiben.</p>
              <div class="row">
                <button class="btn btn-primary" :disabled="busy || (asking.what === 'submit' && !rights)" @click="confirm">{{ { submit: 'Einreichen', withdraw: 'Zurückziehen', delete: 'Löschen' }[asking.what] }}</button>
                <button class="btn" @click="asking = undefined">Abbrechen</button>
              </div>
            </div>
            <div v-else class="row">
              <button class="btn" :class="{ 'btn-primary': overview.packId !== pack.id }" :disabled="busy || overview.packId === pack.id" @click="use(pack)">{{ overview.packId === pack.id ? '✓ In Verwendung' : 'Verwenden' }}</button>
              <button class="btn" :disabled="overview.blocked" @click="edit(pack.id)">Bearbeiten</button>
              <button v-if="game.has('soundGallery') && !overview.blocked" class="btn" @click="ask(pack.id, 'submit')">{{ pack.published ? 'Neue Fassung einreichen' : 'In die Galerie' }}</button>
              <button v-if="pack.published || pack.submission === 'PENDING'" class="btn" @click="ask(pack.id, 'withdraw')">Zurückziehen</button>
              <button class="btn btn-quiet" @click="ask(pack.id, 'delete')">Löschen</button>
            </div>
            <PackMembers sounds :pack="pack" own />
          </li>
          <li v-for="pack in overview.shared" :key="pack.id" :class="{ chosen: overview.packId === pack.id }">
            <SoundList :content="pack.content" />
            <h3>{{ pack.name }}</h3>
            <p class="muted">von {{ pack.author }}, du arbeitest mit · {{ summaryOf(pack.content) }}</p>
            <div class="row"><button class="btn" :class="{ 'btn-primary': overview.packId !== pack.id }" :disabled="busy || overview.packId === pack.id" @click="use(pack)">{{ overview.packId === pack.id ? '✓ In Verwendung' : 'Verwenden' }}</button><button class="btn" :disabled="overview.blocked" @click="edit(pack.id)">Bearbeiten</button></div>
            <PackMembers sounds :pack="pack" />
          </li>
          <li v-for="pack in overview.adopted" :key="pack.id" :class="{ chosen: overview.packId === pack.id }">
            <SoundList :content="pack.content" />
            <h3>{{ pack.name }}</h3>
            <p class="muted">von {{ pack.author }}, aus der Galerie · {{ summaryOf(pack.content) }}</p>
            <div class="row"><button class="btn" :class="{ 'btn-primary': overview.packId !== pack.id }" :disabled="busy || overview.packId === pack.id" @click="use(pack)">{{ overview.packId === pack.id ? '✓ In Verwendung' : 'Verwenden' }}</button><button class="btn btn-quiet" :disabled="busy" @click="run(() => api.dropSoundPack(pack.id))">Entfernen</button></div>
          </li>
        </ul>
        <p v-if="!overview.packs.length && !overview.shared.length && !overview.adopted.length" class="empty">Mit einem Soundpack bekommst du eigene Klingeltöne, Hinweistöne und Martinshörner. Leg eins an oder hör dich in der Galerie um.</p>
      </div>
      <SoundGallery v-else-if="tab === 'gallery'" />
      <div v-else class="body">
        <p class="muted">{{ overview.files.length }} von {{ game.limits.soundFiles }} Tönen, {{ used.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }} von {{ game.limits.soundMegabytes }} MB. Neue Töne legst du beim Bearbeiten eines Packs an. Löschen lässt sich, was nirgends verwendet wird.</p>
        <ul>
          <li v-for="file in overview.files" :key="file.id">
            <strong class="file">{{ file.name }}</strong>
            <span class="muted">{{ file.seconds.toLocaleString('de-DE', { maximumFractionDigits: 1 }) }} s</span>
            <div class="row">
              <button class="btn btn-small" @click="game.attempt(() => previewFile(file.id))">Anhören</button>
              <button class="btn btn-small" :disabled="busy || file.used" @click="run(() => api.deleteSound(file.id))">{{ file.used ? 'In Verwendung' : 'Löschen' }}</button>
            </div>
          </li>
        </ul>
        <p v-if="!overview.files.length" class="empty">Du hast noch keine eigenen Töne.</p>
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
.chosen { border-color: var(--accent); }
.state { color: var(--fms-3); overflow-wrap: anywhere; }
.ask { display: grid; gap: 8px; padding: 10px; background: var(--surface-3); border-radius: var(--radius); }
.check { display: flex; align-items: flex-start; gap: 8px; }
.file { overflow-wrap: anywhere; }
</style>
