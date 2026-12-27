<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { summaryOf } from '@/lib/soundpack'
import type { SoundGalleryEntry } from '@/lib/types'
import { useSounds } from '@/sounds'
import GraphicsReport from './GraphicsReport.vue'
import SoundList from './SoundList.vue'

/** Vom Team freigegebene Packs anderer Spieler. */
const PAGE = 24
const game = useGame()
const { overview, busy, run } = useSounds()
const query = ref('')
const entries = ref<SoundGalleryEntry[]>()
const more = ref(false)
const reported = ref<SoundGalleryEntry>()
let page = 0
let request = 0

async function load(next = 0) {
  const id = ++request
  const found = await game.attempt(() => api.soundGallery(query.value.trim(), next))
  if (!found || id !== request) return
  page = next
  entries.value = next ? [...(entries.value ?? []), ...found] : found
  more.value = found.length === PAGE
}
onMounted(() => load())

const adopted = (entry: SoundGalleryEntry) => !!overview.value?.adopted.some((p) => p.id === entry.id)
async function toggle(entry: SoundGalleryEntry) {
  const had = adopted(entry)
  if (!await run(() => (had ? api.dropSoundPack(entry.id) : api.adoptSoundPack(entry.id)))) return
  entry.users += had ? -1 : 1
  if (!had) game.toast(`„${entry.name}“ steht jetzt unter „Meine Packs“ zur Auswahl`, 'success')
}
</script>

<template>
  <div class="gallery">
    <form class="search" @submit.prevent="load()">
      <input v-model="query" class="input" type="search" placeholder="Name des Packs oder des Spielers" aria-label="Galerie durchsuchen" />
      <button class="btn">Suchen</button>
    </form>
    <ul v-if="entries?.length">
      <li v-for="entry in entries" :key="entry.id">
        <SoundList :content="entry.content" :files="entry.files" />
        <h3>{{ entry.name }}</h3>
        <p class="muted">von {{ entry.author }} · {{ summaryOf(entry.content) }} · {{ entry.users }}-mal übernommen</p>
        <p v-if="entry.description" class="text">{{ entry.description }}</p>
        <div class="row">
          <button v-if="entry.authorId !== game.me?.id" class="btn" :class="{ 'btn-primary': !adopted(entry) }" :disabled="busy" @click="toggle(entry)">{{ adopted(entry) ? 'Nicht mehr verwenden' : 'Übernehmen' }}</button>
          <span v-else class="muted">Dein eigenes Pack</span>
          <button v-if="entry.authorId !== game.me?.id" class="btn btn-quiet" @click="reported = entry">Melden</button>
        </div>
      </li>
    </ul>
    <p v-else-if="entries" class="empty">{{ query.trim() ? 'Dazu gibt es nichts in der Galerie.' : 'Die Galerie ist noch leer. Reiche das erste Pack ein!' }}</p>
    <button v-if="more" class="btn" @click="load(page + 1)">Weitere zeigen</button>
    <GraphicsReport v-if="reported" :target="{ soundPackId: reported.id }" :name="`Soundpack „${reported.name}“`" @close="reported = undefined" />
  </div>
</template>

<style scoped>
.gallery { display: grid; justify-items: start; gap: 14px; padding: 14px; }
.search { display: flex; gap: 6px; width: min(420px, 100%); }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(270px, 1fr)); gap: 12px; width: 100%; margin: 0; padding: 0; list-style: none; }
li { display: grid; gap: 6px; align-content: start; padding: 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.text { overflow-wrap: anywhere; }
.row { display: flex; align-items: center; gap: 8px; margin-top: 4px; }
</style>
