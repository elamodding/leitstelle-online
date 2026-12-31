<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { allianceImageUrl } from '@/lib/alliance'
import { formatDateTime } from '@/lib/format'
import { adminApi } from '../../api'
import ReasonButton from '../../components/ReasonButton.vue'
import { useAdmin } from '../../store'
import type { AllianceImage } from '../../types'

/** Logos und Banner der Verbünde, die neuesten zuerst. */
const PAGE = 60
const admin = useAdmin()
const images = ref<AllianceImage[]>()
const query = ref('')
const page = ref(0)

async function load(next = 0) {
  const result = await admin.attempt(() => adminApi.allianceImages(query.value.trim(), next))
  if (!result) return
  page.value = next
  images.value = result
}
onMounted(load)

async function drop(image: AllianceImage, reason: string) {
  await admin.run('Bild gelöscht.', () => adminApi.deleteAllianceImage(image.id, reason))
  await load(page.value)
}
</script>

<template>
  <form class="search" @submit.prevent="load()">
    <input v-model="query" class="input" type="search" placeholder="Name oder Kürzel des Verbunds" aria-label="Verbund suchen" />
    <button class="btn">Suchen</button>
  </form>
  <ul v-if="images?.length" class="images">
    <li v-for="image in images" :key="image.id">
      <img :src="allianceImageUrl(image.id)" alt="" loading="lazy" />
      <strong>{{ image.kind === 'LOGO' ? 'Logo' : 'Banner' }}: {{ image.alliance }}</strong>
      <span class="muted">{{ image.user ? `von ${image.user}, ` : '' }}{{ formatDateTime(image.createdAt) }}</span>
      <div class="actions">
        <ReasonButton v-if="admin.can('MODERATION_REVIEW')" title="Bild löschen" :text="`${image.user ?? 'Wer es hochgeladen hat,'} bekommt die Begründung ins Postfach.`" @confirm="drop(image, $event)">Löschen</ReasonButton>
        <button v-if="admin.can('ALLIANCES')" type="button" class="btn btn-small" @click="admin.go('verbuende', image.allianceId)">Verbund</button>
      </div>
    </li>
  </ul>
  <p v-else-if="images" class="empty">Kein Verbund hat ein Logo oder Banner.</p>
  <div class="actions">
    <button v-if="page" class="btn" @click="load(page - 1)">Zurück</button>
    <button v-if="images?.length === PAGE" class="btn" @click="load(page + 1)">Weiter</button>
  </div>
</template>

<style scoped>
.search { display: flex; gap: 6px; max-width: 420px; }
.images { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
li { display: grid; gap: 6px; align-content: start; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
img { width: 100%; height: 100px; object-fit: contain; background: var(--surface-3); }
strong { overflow-wrap: anywhere; }
</style>
