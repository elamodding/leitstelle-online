<script setup lang="ts">
import { ref } from 'vue'
import UiIcon from './UiIcon.vue'
import { shrinkPicture } from '@/lib/tickets'
import type { TicketImage } from '@/lib/types'

/** Bilder für eine Nachricht: auswählen, hineinziehen oder einfügen. `upload` meldet Fehler selbst und liefert dann nichts. */
const props = defineProps<{ max: number; root: string; upload: (image: Blob) => Promise<TicketImage | undefined> }>()
const images = defineModel<TicketImage[]>({ required: true })
const loading = ref(0)
const problem = ref('')

async function add(files: Iterable<File>) {
  problem.value = ''
  for (const file of files) {
    if (!file.type.startsWith('image/')) continue
    if (images.value.length + loading.value >= props.max) {
      problem.value = `Höchstens ${props.max} Bilder passen an eine Nachricht.`
      return
    }
    loading.value++
    try {
      const small = await shrinkPicture(file)
      const image = await props.upload(small)
      if (image) images.value = [...images.value, image]
    } catch {
      problem.value = `„${file.name}“ ließ sich nicht als Bild lesen.`
    } finally {
      loading.value--
    }
  }
}
function choose(event: Event) {
  const input = event.target as HTMLInputElement
  void add([...input.files ?? []])
  input.value = ''
}
/** Für das Textfeld daneben: Bild aus der Zwischenablage. */
function paste(event: ClipboardEvent) {
  const files = [...event.clipboardData?.files ?? []].filter((f) => f.type.startsWith('image/'))
  if (!files.length) return
  event.preventDefault()
  void add(files)
}
/** Solange noch etwas hochlädt, wartet der Knopf zum Senden. Sonst käme das Bild erst an die nächste Nachricht. */
defineExpose({ paste, loading })
</script>

<template>
  <div v-if="max" class="pictures" @dragover.prevent @drop.prevent="add($event.dataTransfer?.files ?? [])">
    <ul v-if="images.length">
      <li v-for="(image, i) in images" :key="image.id">
        <img :src="`${root}/${image.id}`" :alt="`Angehängtes Bild ${i + 1}`" />
        <button type="button" class="btn btn-small" :aria-label="`Bild ${i + 1} entfernen`" @click="images = images.filter((x) => x !== image)"><UiIcon name="close" /></button>
      </li>
    </ul>
    <label class="btn btn-small">Bild anhängen <input type="file" accept="image/png,image/jpeg,image/webp" multiple @change="choose" /></label>
    <span class="muted" role="status">{{ loading ? 'Bild wird hochgeladen …' : problem || `Bis zu ${max}, auch mit Strg+V aus der Zwischenablage.` }}</span>
  </div>
</template>

<style scoped>
.pictures { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 10px; }
.pictures > span { font-size: 12px; }
ul { display: flex; flex-wrap: wrap; gap: 8px; width: 100%; margin: 0; padding: 0; list-style: none; }
li { position: relative; }
img { display: block; width: 110px; height: 80px; object-fit: cover; border: 1px solid var(--line); border-radius: var(--radius); }
li .btn { position: absolute; top: 3px; right: 3px; padding: 2px 4px; }
label { position: relative; cursor: pointer; }
label input { position: absolute; inset: 0; width: 100%; opacity: 0; cursor: pointer; }
label:focus-within { outline: 2px solid #fff; outline-offset: 2px; }
</style>
