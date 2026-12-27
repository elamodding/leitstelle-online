<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { useGraphics } from '@/graphics'
import { api } from '@/lib/api'
import { imageUrl } from '@/lib/graphics'
import type { FoundImage, ImageKind } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import ImageCropper from './ImageCropper.vue'
import ImageSearch from './ImageSearch.vue'

/** Eigenes Bild auswählen, eins aus der Bildersuche übernehmen oder ein neues hochladen, beim Pack eines anderen (`shared`) eines aus dem Pack. */
const props = defineProps<{ kind: ImageKind; title: string; pack?: number; shared?: boolean }>()
const emit = defineEmits<{ close: []; pick: [id: string] }>()
const game = useGame()
const { imagesFor, busy, run } = useGraphics()
const images = computed(() => imagesFor(props.pack).filter((i) => i.kind === props.kind))
const file = ref<File>()
const area = ref<'own' | 'search'>('own')
const share = ref(false)
/** Wonach andere das neue Bild finden, sonst gilt der Dateiname. */
const label = ref('')
const input = useTemplateRef<HTMLInputElement>('input')

function choose(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
  // Sonst meldet sich dieselbe Datei beim zweiten Mal nicht.
  if (input.value) input.value.value = ''
}
async function send(picture: File, name: string) {
  const created = await run(() => api.uploadGraphic(props.kind, name, picture, props.shared ? props.pack : undefined))
  if (!created || !('id' in created)) return
  file.value = undefined
  const id = String(created.id)
  if (share.value && !props.shared && (await run(() => api.shareImage(id, label.value)))) game.toast('Das Team sieht sich dein Bild an, danach können es alle finden.', 'success')
  emit('pick', id)
}
async function take(image: FoundImage) {
  const taken = await run(() => api.takeImage(image.id, props.shared ? props.pack : undefined))
  if (taken && 'id' in taken) emit('pick', String(taken.id))
}
</script>

<template>
  <BaseDialog :title="title" @close="emit('close')">
    <nav v-if="game.has('imageSearch')" class="tabs" aria-label="Woher das Bild kommt">
      <button type="button" :aria-current="area === 'own'" @click="area = 'own'">{{ shared ? 'Bilder des Packs' : 'Meine Bilder' }}</button>
      <button type="button" :aria-current="area === 'search'" @click="area = 'search'">Bildersuche</button>
    </nav>
    <ImageSearch v-if="area === 'search'" class="picker" :kind="kind" :busy="busy" @pick="take" />
    <div v-else class="picker">
      <div class="new">
        <button class="btn btn-primary" :disabled="busy || images.length + 1 > game.limits.graphicImages" @click="input?.click()">Neues Bild von deinem Gerät</button>
        <input ref="input" type="file" accept="image/png,image/jpeg" hidden @change="choose" />
        <p class="muted">Nimm nur Bilder, an denen du die Rechte hast, zum Beispiel eigene Fotos. Auf ihnen darf niemand zu erkennen sein, der nicht einverstanden ist.<template v-if="shared"> Es gehört danach zum Pack und bleibt dort, auch wenn du nicht mehr mitarbeitest.</template></p>
        <label v-if="game.has('imageSearch') && !shared" class="check"><input v-model="share" type="checkbox" /> Neue Bilder für alle freigeben: Das Team prüft sie, danach finden andere sie in der Bildersuche und dürfen sie verwenden. Ich habe die Rechte dafür.</label>
        <label v-if="share" class="name">Name für die Suche<input v-model="label" class="input" maxlength="60" placeholder="Zum Beispiel: Wappen Musterstadt" /></label>
      </div>
      <ul v-if="images.length">
        <li v-for="image in images" :key="image.id">
          <button :title="image.name" :aria-label="`${image.name} auswählen`" @click="emit('pick', image.id)"><img :src="imageUrl(image.id)" alt="" loading="lazy" /><span>{{ image.name }}</span></button>
        </li>
      </ul>
      <p v-else class="empty">{{ shared ? 'Hier stehen später die Bilder dieses Packs.' : 'Hier stehen später deine schon hochgeladenen Bilder.' }}</p>
    </div>
    <ImageCropper v-if="file" :file="file" :kind="kind" @close="file = undefined" @done="send" @fail="game.toast($event, 'error')" />
  </BaseDialog>
</template>

<style scoped>
.picker { display: grid; gap: 14px; padding: 16px; }
.tabs { display: flex; padding: 0 10px; border-bottom: 1px solid var(--line); }
.tabs button { padding: 11px 14px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); }
.tabs button[aria-current='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.check { display: flex; align-items: flex-start; gap: 8px; }
.name { display: grid; gap: 4px; width: min(100%, 360px); }
.new { display: grid; justify-items: start; gap: 8px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
li button { display: grid; gap: 6px; width: 100%; padding: 8px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
li button:hover { border-color: var(--text-muted); }
img { width: 100%; height: 76px; object-fit: contain; }
li span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
