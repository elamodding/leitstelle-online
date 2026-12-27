<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { imageUrl } from '@/lib/graphics'
import type { FoundImage, ImageKind } from '@/lib/types'

/** Sucht in den Bildern, die andere Spieler freigegeben haben. */
const props = defineProps<{ kind: ImageKind; busy?: boolean }>()
const emit = defineEmits<{ pick: [image: FoundImage] }>()
const PAGE = 40
const PAUSE_MS = 300
const game = useGame()
const query = ref('')
const found = ref<FoundImage[]>()
const more = ref(false)
let page = 0
let request = 0
let timer: ReturnType<typeof setTimeout> | undefined

async function load(next = 0) {
  clearTimeout(timer)
  const id = ++request
  const result = await game.attempt(() => api.searchImages(props.kind, query.value.trim(), next))
  if (!result || id !== request) return
  page = next
  found.value = next ? [...(found.value ?? []), ...result] : result
  more.value = result.length === PAGE
}
onMounted(() => load())
watch(query, () => {
  clearTimeout(timer)
  timer = setTimeout(load, PAUSE_MS)
})
</script>

<template>
  <div class="search">
    <form role="search" @submit.prevent="load()">
      <input v-model="query" class="input" type="search" maxlength="60" placeholder="Zum Beispiel: Löwe Feuerwehr" aria-label="Bildersuche" />
    </form>
    <p class="muted">Gesucht wird im Namen des Bildes, des Grafikpacks und des Spielers. Das Team hat alle Bilder hier geprüft.</p>
    <ul v-if="found?.length">
      <li v-for="image in found" :key="image.id">
        <button type="button" :disabled="busy" :aria-label="`${image.name} von ${image.author} übernehmen`" @click="emit('pick', image)">
          <img :src="imageUrl(image.id)" alt="" loading="lazy" />
          <strong :title="image.name">{{ image.name }}</strong>
          <span class="muted">{{ image.authorId === game.me?.id ? 'dein Bild' : `von ${image.author}` }}</span>
        </button>
      </li>
    </ul>
    <p v-else-if="found" class="empty">{{ query.trim() ? 'Dazu ist noch kein Bild dabei. Lade deins hoch und gib es frei, dann finden es auch andere.' : 'Noch hat niemand ein passendes Bild freigegeben.' }}</p>
    <button v-if="more" type="button" class="btn" @click="load(page + 1)">Weitere zeigen</button>
  </div>
</template>

<style scoped>
.search { display: grid; gap: 10px; align-content: start; }
.input { width: 100%; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
li button { display: grid; gap: 4px; width: 100%; padding: 8px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); text-align: left; }
li button:hover:enabled { border-color: var(--text-muted); }
img { width: 100%; height: 76px; object-fit: contain; }
strong, li span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.search > .btn { justify-self: start; }
</style>
