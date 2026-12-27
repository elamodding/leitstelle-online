<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { ORG_KEYS, ORGS } from '@/lib/orgs'
import type { OwnMissionEntry, OwnMissionOverview } from '@/lib/types'
import OwnMissionCard from './OwnMissionCard.vue'
import OwnMissionReport from './OwnMissionReport.vue'

/** Vom Team freigegebene Einsätze aller Spieler. */
const props = defineProps<{ overview: OwnMissionOverview; busy: boolean; run: (action: () => Promise<OwnMissionOverview>) => Promise<boolean> }>()
const PAGE = 24
const game = useGame()
const query = ref('')
const org = ref('')
const entries = ref<OwnMissionEntry[]>()
const more = ref(false)
const reported = ref<OwnMissionEntry>()
let page = 0
let request = 0

async function load(next = 0) {
  const id = ++request
  const found = await game.attempt(() => api.missionGallery(query.value.trim(), org.value, next))
  if (!found || id !== request) return
  page = next
  entries.value = next ? [...(entries.value ?? []), ...found] : found
  more.value = found.length === PAGE
}
onMounted(() => load())
watch(org, () => void load())

const adopted = (entry: OwnMissionEntry) => props.overview.adopted.some((m) => m.id === entry.id)
async function toggle(entry: OwnMissionEntry) {
  const had = adopted(entry)
  if (!await props.run(() => (had ? api.dropMission(entry.id) : api.adoptMission(entry.id)))) return
  entry.users += had ? -1 : 1
  if (!had) game.toast(entry.missing.length ? `Übernommen. Sobald du hast, was fehlt, kann „${entry.data.keyword}“ entstehen` : `„${entry.data.keyword}“ kann jetzt bei dir entstehen`, 'success')
}
</script>

<template>
  <div class="gallery">
    <form @submit.prevent="load()">
      <input v-model="query" class="input" type="search" placeholder="Stichwort oder Spieler" aria-label="Galerie durchsuchen" />
      <select v-model="org" class="input" aria-label="Organisation"><option value="">Alle Organisationen</option><option v-for="key in ORG_KEYS" :key="key" :value="key">{{ ORGS[key].name }}</option></select>
      <button class="btn">Suchen</button>
    </form>
    <p class="muted">Übernommene Einsätze entstehen bei dir wie alle anderen auch, mit voller Vergütung. {{ overview.adopted.length }} von {{ overview.maxAdopted }} übernommen.</p>
    <ul v-if="entries?.length">
      <OwnMissionCard v-for="entry in entries" :key="entry.id" :data="entry.data" :missing="entry.key || entry.authorId === game.me?.id ? [] : entry.missing" :line="`von ${entry.author} · ${entry.users}-mal übernommen`">
        <span v-if="entry.key" class="muted">Schon im Spiel für alle</span>
        <span v-else-if="entry.authorId === game.me?.id" class="muted">Dein eigener Einsatz</span>
        <button v-else class="btn" :class="{ 'btn-primary': !adopted(entry) }" :disabled="busy" @click="toggle(entry)">{{ adopted(entry) ? 'Wieder ablegen' : 'Übernehmen' }}</button>
        <button v-if="entry.authorId !== game.me?.id" class="btn btn-quiet" @click="reported = entry">Melden</button>
      </OwnMissionCard>
    </ul>
    <p v-else-if="entries" class="empty">{{ query.trim() || org ? 'Dazu gibt es nichts in der Galerie.' : 'Die Galerie ist noch leer. Reiche den ersten Einsatz ein!' }}</p>
    <button v-if="more" class="btn" @click="load(page + 1)">Weitere zeigen</button>
    <OwnMissionReport v-if="reported" :mission="reported" @close="reported = undefined" />
  </div>
</template>

<style scoped>
.gallery { display: grid; gap: 12px; padding: 14px; justify-items: start; }
.gallery p { margin: 0; }
form { display: flex; flex-wrap: wrap; gap: 6px; width: 100%; }
form input { flex: 0 1 300px; }
form select { width: auto; }
ul { display: grid; gap: 8px; width: 100%; margin: 0; padding: 0; list-style: none; }
</style>
