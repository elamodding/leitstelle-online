<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { useGraphics } from '@/graphics'
import { api } from '@/lib/api'
import { imageUrl } from '@/lib/graphics'
import type { ImageKind } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import ImageCropper from './ImageCropper.vue'

/** Eigenes Bild auswählen oder ein neues hochladen, beim Pack eines anderen (`shared`) eines aus dem Pack. */
const props = defineProps<{ kind: ImageKind; title: string; pack?: number; shared?: boolean }>()
const emit = defineEmits<{ close: []; pick: [id: string] }>()
const game = useGame()
const { imagesFor, busy, run } = useGraphics()
const images = computed(() => imagesFor(props.pack).filter((i) => i.kind === props.kind))
const file = ref<File>()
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
  emit('pick', String(created.id))
}
</script>

<template>
  <BaseDialog :title="title" @close="emit('close')">
    <div class="picker">
      <div class="new">
        <button class="btn btn-primary" :disabled="busy || images.length + 1 > game.limits.graphicImages" @click="input?.click()">Neues Bild von deinem Gerät</button>
        <input ref="input" type="file" accept="image/png,image/jpeg" hidden @change="choose" />
        <p class="muted">Nimm nur Bilder, an denen du die Rechte hast, zum Beispiel eigene Fotos. Auf ihnen darf niemand zu erkennen sein, der nicht einverstanden ist.<template v-if="shared"> Es gehört danach zum Pack und bleibt dort, auch wenn du nicht mehr mitarbeitest.</template></p>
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
.new { display: grid; justify-items: start; gap: 8px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 8px; margin: 0; padding: 0; list-style: none; }
li button { display: grid; gap: 6px; width: 100%; padding: 8px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
li button:hover { border-color: var(--text-muted); }
img { width: 100%; height: 76px; object-fit: contain; }
li span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
