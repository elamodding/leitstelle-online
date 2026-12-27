<script setup lang="ts">
import { ref } from 'vue'
import { allianceImageUrl } from '@/lib/alliance'
import { imageUrl } from '@/lib/graphics'
import type { AllianceImageKind, FoundImage } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import ImageCropper from './ImageCropper.vue'
import ImageSearch from './ImageSearch.vue'

/** Logo und Banner eines Verbunds ansehen, austauschen und entfernen. Mit `search` auch aus der Bildersuche. */
defineProps<{ logo?: string; banner?: string; busy?: boolean; search?: boolean }>()
const emit = defineEmits<{ upload: [kind: AllianceImageKind, file: File]; remove: [kind: AllianceImageKind]; fail: [text: string] }>()
const KINDS = [{ key: 'LOGO', label: 'Logo' }, { key: 'BANNER', label: 'Banner' }] as const
const chosen = ref<{ kind: AllianceImageKind; file: File }>()

function choose(kind: AllianceImageKind, event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (file) chosen.value = { kind, file }
  // Sonst meldet sich dieselbe Datei beim zweiten Mal nicht.
  input.value = ''
}
const searching = ref<AllianceImageKind>()
/** Das gefundene Bild geht wie ein eigenes durch den Zuschnitt. */
async function take(image: FoundImage) {
  const kind = searching.value
  if (!kind) return
  try {
    const response = await fetch(imageUrl(image.id))
    if (!response.ok) throw new Error(String(response.status))
    const data = await response.blob()
    chosen.value = { kind, file: new File([data], image.name, { type: data.type }) }
    searching.value = undefined
  } catch {
    emit('fail', 'Das Bild ließ sich nicht laden. Versuch es noch einmal.')
  }
}
function done(file: File) {
  if (chosen.value) emit('upload', chosen.value.kind, file)
  chosen.value = undefined
}
</script>

<template>
  <div class="pictures">
    <figure v-for="kind in KINDS" :key="kind.key" :class="kind.key.toLowerCase()">
      <img v-if="kind.key === 'LOGO' ? logo : banner" :src="allianceImageUrl((kind.key === 'LOGO' ? logo : banner)!)" :alt="kind.label" />
      <span v-else class="none">Noch kein {{ kind.label }}</span>
      <figcaption>
        <label class="btn btn-small" :class="{ off: busy }">{{ kind.label }} {{ (kind.key === 'LOGO' ? logo : banner) ? 'ersetzen' : 'hochladen' }}<input type="file" accept="image/png,image/jpeg" :disabled="busy" @change="choose(kind.key, $event)" /></label>
        <button v-if="search" type="button" class="btn btn-small" :disabled="busy" @click="searching = kind.key">Bildersuche</button>
        <button v-if="kind.key === 'LOGO' ? logo : banner" type="button" class="btn btn-small" :disabled="busy" @click="emit('remove', kind.key)">Entfernen</button>
      </figcaption>
    </figure>
    <p class="muted">Alle Spieler sehen diese Bilder, das Team prüft sie. Nimm nur Bilder, an denen du die Rechte hast, und keine echten Wappen oder Logos.</p>
    <Teleport v-if="searching" to="body">
      <BaseDialog :title="searching === 'LOGO' ? 'Logo suchen' : 'Banner suchen'" @close="searching = undefined">
        <ImageSearch class="found" :kind="searching === 'LOGO' ? 'ICON' : 'BANNER'" @pick="take" />
      </BaseDialog>
    </Teleport>
    <ImageCropper v-if="chosen" :file="chosen.file" :kind="`ALLIANCE_${chosen.kind}`" @close="chosen = undefined" @done="done" @fail="emit('fail', $event)" />
  </div>
</template>

<style scoped>
.found { padding: 16px; }
.pictures { display: flex; flex-wrap: wrap; gap: 12px; }
figure { display: grid; gap: 6px; align-content: start; margin: 0; }
img, .none { height: 100px; background: var(--surface-3); border-radius: var(--radius); object-fit: contain; }
.none { display: grid; place-items: center; padding: 6px; color: var(--text-muted); text-align: center; }
.logo img, .logo .none { width: 100px; }
.banner { flex: 0 1 300px; }
.banner img, .banner .none { width: 100%; }
figcaption { display: flex; flex-wrap: wrap; gap: 6px; }
label { position: relative; cursor: pointer; }
label:focus-within { outline: 2px solid var(--accent); }
label.off { opacity: .5; }
input { position: absolute; width: 1px; height: 1px; opacity: 0; }
p { flex-basis: 100%; }
</style>
