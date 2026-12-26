<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, useTemplateRef, watch } from 'vue'
import { crop, cutOut, erase, finish, mirror, pixelsOf, type Point, readImage, rotate, type PictureKind } from '@/lib/imaging'
import BaseDialog from './BaseDialog.vue'

/** Bild vor dem Hochladen zuschneiden, drehen und freistellen. */
const props = defineProps<{ file: File; kind: PictureKind }>()
const emit = defineEmits<{ close: []; done: [file: File, name: string]; fail: [text: string] }>()
const HISTORY = 12
const TOOLS = [
  { key: 'crop', label: 'Zuschneiden', hint: 'Zieh einen Rahmen um den Teil, der bleiben soll.' },
  { key: 'wand', label: 'Hintergrund löschen', hint: 'Tippe auf eine Fläche, zum Beispiel den Himmel. Ähnliche Farben daneben verschwinden mit.' },
  { key: 'outline', label: 'Umriss zeichnen', hint: 'Setze rund um das Motiv Punkte und schließe den Umriss ab. Alles außerhalb verschwindet.' },
] as const

const forAlliance = computed(() => props.kind.startsWith('ALLIANCE'))
const view = useTemplateRef<HTMLCanvasElement>('view')
const name = ref(props.file.name.replace(/\.[^.]*$/, '').slice(0, 60) || 'Bild')
const steps = shallowRef<HTMLCanvasElement[]>([])
const picture = computed(() => steps.value.at(-1))
const tool = ref<(typeof TOOLS)[number]['key']>('crop')
const tolerance = ref(12)
const angle = ref(0)
const points = ref<Point[]>([])
const busy = ref(false)
let dragging = false

onMounted(async () => {
  try {
    steps.value = [await readImage(props.file)]
  } catch {
    emit('fail', 'Dieses Bild lässt sich nicht öffnen. Nimm eine PNG- oder JPEG-Datei.')
    emit('close')
  }
})

const push = (next: HTMLCanvasElement) => {
  points.value = []
  steps.value = [...steps.value, next].slice(-HISTORY)
}
const undo = () => {
  points.value = []
  steps.value = steps.value.slice(0, -1)
}
const change = (work: (source: HTMLCanvasElement) => HTMLCanvasElement) => picture.value && push(work(picture.value))
function straighten() {
  if (angle.value) change((c) => rotate(c, angle.value))
  angle.value = 0
}

/** Gedrehte Vorschau, solange der Regler nicht losgelassen ist. */
const shown = computed(() => (picture.value && angle.value ? rotate(picture.value, angle.value) : picture.value))
async function draw() {
  await nextTick()
  const canvas = view.value
  const source = shown.value
  if (!canvas || !source) return
  if (canvas.width !== source.width || canvas.height !== source.height) {
    canvas.width = source.width
    canvas.height = source.height
  }
  const context = canvas.getContext('2d')!
  context.clearRect(0, 0, canvas.width, canvas.height)
  context.drawImage(source, 0, 0)
  if (!points.value.length) return
  const unit = canvas.width / Math.max(1, canvas.clientWidth)
  context.lineWidth = 2 * unit
  context.strokeStyle = '#e3121b'
  context.fillStyle = '#fff'
  context.beginPath()
  if (tool.value === 'crop') {
    const [a, b] = [points.value[0]!, points.value.at(-1)!]
    context.fillStyle = 'rgb(0 0 0 / 55%)'
    context.rect(0, 0, canvas.width, canvas.height)
    context.rect(a.x, a.y, b.x - a.x, b.y - a.y)
    context.fill('evenodd')
    context.strokeRect(a.x, a.y, b.x - a.x, b.y - a.y)
    return
  }
  points.value.forEach((p) => context.lineTo(p.x, p.y))
  context.stroke()
  for (const p of points.value) {
    context.beginPath()
    context.arc(p.x, p.y, 4 * unit, 0, 7)
    context.fill()
    context.stroke()
  }
}
watch([shown, points], draw, { deep: true })
watch(tool, () => (points.value = []))

function at(event: PointerEvent): Point {
  const box = view.value!.getBoundingClientRect()
  const limit = (value: number, max: number) => Math.min(max, Math.max(0, Math.round(value * max)))
  return { x: limit((event.clientX - box.left) / box.width, view.value!.width), y: limit((event.clientY - box.top) / box.height, view.value!.height) }
}
function down(event: PointerEvent) {
  const source = picture.value
  if (!source || angle.value) return
  const point = at(event)
  if (tool.value === 'crop') {
    dragging = true
    view.value!.setPointerCapture(event.pointerId)
    points.value = [point, point]
  } else if (tool.value === 'outline') points.value = [...points.value, point]
  else {
    const pixels = pixelsOf(source)
    erase(pixels.data, pixels.width, pixels.height, Math.min(point.x, pixels.width - 1), Math.min(point.y, pixels.height - 1), tolerance.value)
    const next = document.createElement('canvas')
    next.width = pixels.width
    next.height = pixels.height
    next.getContext('2d', { willReadFrequently: true })!.putImageData(pixels, 0, 0)
    push(next)
  }
}
function move(event: PointerEvent) {
  if (dragging) points.value = [points.value[0]!, at(event)]
}
const ready = computed(() => {
  const [a, b] = [points.value[0], points.value.at(-1)]
  return tool.value === 'outline' ? points.value.length > 2 : tool.value === 'crop' && !!a && !!b && Math.abs(a.x - b.x) > 8 && Math.abs(a.y - b.y) > 8
})
const apply = () => change((c) => (tool.value === 'crop' ? crop(c, points.value[0]!, points.value[1]!) : cutOut(c, points.value)))

async function save() {
  if (!picture.value || busy.value) return
  busy.value = true
  const file = await finish(picture.value, props.kind)
  busy.value = false
  if (file) emit('done', file, name.value.trim())
  else emit('fail', 'Auf dem Bild ist nichts mehr zu sehen.')
}
</script>

<template>
  <BaseDialog wide title="Bild bearbeiten" @close="emit('close')">
    <div class="editor">
      <div class="stage">
        <canvas ref="view" :class="tool" @pointerdown="down" @pointermove="move" @pointerup="dragging = false" @pointercancel="dragging = false" />
      </div>
      <form id="cropper" class="tools" @submit.prevent="save">
        <div class="row" role="group" aria-label="Werkzeug">
          <button v-for="t in TOOLS" :key="t.key" type="button" class="btn" :class="{ 'btn-primary': tool === t.key }" :aria-pressed="tool === t.key" @click="tool = t.key">{{ t.label }}</button>
        </div>
        <p class="muted">{{ TOOLS.find((t) => t.key === tool)!.hint }}</p>
        <label v-if="tool === 'wand'">Wie ähnlich die Farbe sein muss <input v-model.number="tolerance" type="range" min="2" max="60" /></label>
        <div class="row">
          <button v-if="tool !== 'wand'" type="button" class="btn" :disabled="!ready" @click="apply">{{ tool === 'crop' ? 'Rahmen zuschneiden' : 'Umriss ausschneiden' }}</button>
          <button v-if="tool === 'outline' && points.length" type="button" class="btn" @click="points = points.slice(0, -1)">Letzten Punkt löschen</button>
          <button type="button" class="btn" :disabled="steps.length < 2" @click="undo">Rückgängig</button>
        </div>
        <div class="row">
          <button type="button" class="btn" @click="change((c) => rotate(c, 90))">Um 90° drehen</button>
          <button type="button" class="btn" @click="change(mirror)">Spiegeln</button>
        </div>
        <label>Gerade richten ({{ angle }}°) <input v-model.number="angle" type="range" min="-45" max="45" step="0.5" @change="straighten" /></label>
        <label v-if="!forAlliance">Name <input v-model="name" class="input" maxlength="60" required /></label>
        <p v-if="kind === 'VEHICLE'" class="muted">Am besten wirkt ein Fahrzeug, das ganz zu sehen und freigestellt ist: gerade von der Seite, oder von oben mit der Front nach oben.</p>
        <p v-else-if="kind === 'BANNER'" class="muted">Banner sind breit, etwa fünfmal so breit wie hoch. Was darüber hinausgeht, schneidet das Fenster ab.</p>
        <p v-else-if="kind === 'ALLIANCE_LOGO'" class="muted">Logos sind quadratisch und oft klein zu sehen. Was fehlt, füllt durchsichtiger Rand auf.</p>
        <p v-else-if="kind === 'ALLIANCE_BANNER'" class="muted">Banner sind dreimal so breit wie hoch. Was darüber hinausgeht, fällt oben und unten oder an den Seiten weg.</p>
        <p v-else class="muted">Symbole sind auf der Karte klein. Wenige klare Formen sind dort am besten zu erkennen.</p>
      </form>
    </div>
    <template #footer><button class="btn btn-primary" form="cropper" :disabled="busy || !picture || !name.trim()">Bild hochladen</button></template>
  </BaseDialog>
</template>

<style scoped>
.editor { display: grid; grid-template-columns: minmax(0, 1fr) 340px; gap: 16px; height: 100%; padding: 14px; }
.stage { display: grid; place-items: center; min-height: 0; overflow: hidden; background: repeating-conic-gradient(var(--surface-3) 0 25%, #2a2a2a 0 50%) 0 0 / 22px 22px; border-radius: var(--radius); }
canvas { max-width: 100%; max-height: 100%; touch-action: none; cursor: crosshair; }
.tools { display: grid; gap: 12px; align-content: start; overflow: auto; }
.row { display: flex; flex-wrap: wrap; gap: 6px; }
label { display: grid; gap: 5px; }
@media (max-width: 900px) { .editor { grid-template-columns: minmax(0, 1fr); height: auto; } canvas { max-height: 45vh; } }
</style>
