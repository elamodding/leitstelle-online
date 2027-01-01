<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { imageUrl } from '@/lib/graphics'
import { poseRig, rigOf } from '@/lib/rig'
import type { Motion, Picture, Rotor, VehicleLook, VehicleType } from '@/lib/types'
import PackPicture from './PackPicture.vue'

/** Animation eines Hubschraubers im Flug: drehende Rotoren und eine Folge weiterer Bilder, mit Probeflug wie auf der Karte. */
const picture = defineModel<Picture>({ required: true })
const props = defineProps<{ type: VehicleType; view: 'side' | 'top'; others: { name: string; picture: Picture }[] }>()
/** Lässt ein Bild aussuchen und gibt seine Nummer weiter. */
const emit = defineEmits<{ pick: [title: string, use: (id: string) => void] }>()

const game = useGame()
const stage = useTemplateRef<HTMLElement>('stage')
const chosen = ref(0)
const flying = ref(true)
const motion = computed<Motion>(() => picture.value.motion ?? { rotors: [], frames: [], frameMs: 120 })
const rotor = computed(() => motion.value.rotors[chosen.value])
const full = computed(() => motion.value.rotors.length >= game.limits.graphicRotors)

function change(part: Partial<Motion>) {
  const next = { ...motion.value, ...part }
  picture.value = { ...picture.value, motion: next.rotors.length || next.frames.length ? next : undefined }
}
const setRotor = (index: number, part: Partial<Rotor>) => change({ rotors: motion.value.rotors.map((r, i) => (i === index ? { ...r, ...part } : r)) })
const edit = (part: Partial<Rotor>) => setRotor(chosen.value, part)
function add(next: Rotor) {
  if (full.value) return
  chosen.value = motion.value.rotors.length
  change({ rotors: [...motion.value.rotors, next] })
}
const BASE = { color: '#1b1b1d', blades: 4, turnMs: 500, flat: false }
const addMain = () => add(props.view === 'top' ? { ...BASE, x: 0.5, y: 0.4, size: 1.6 } : { ...BASE, x: 0.45, y: 0.12, size: 0.95, flat: true })
const addTail = () => add(props.view === 'top' ? { ...BASE, x: 0.5, y: 0.95, size: 0.35, flat: true, turnMs: 300 } : { ...BASE, x: picture.value.right ? 0.06 : 0.94, y: 0.35, size: 0.18, turnMs: 300 })
function remove(index: number) {
  const rotors = motion.value.rotors.filter((_, i) => i !== index)
  change({ rotors })
  chosen.value = Math.max(0, Math.min(index, rotors.length - 1))
}
const addFrame = () => emit('pick', `${props.type.shortName}: Bild für den Flug`, (id) => change({ frames: [...motion.value.frames, id] }))
function shiftFrame(index: number, by: number) {
  const frames = [...motion.value.frames]
  frames.splice(index + by, 0, ...frames.splice(index, 1))
  change({ frames })
}
const number = (event: Event) => Number((event.target as HTMLInputElement).value)

const limit = (value: number) => Math.min(1, Math.max(0, value))
function grab(event: PointerEvent, index: number) {
  chosen.value = index
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
}
function drag(event: PointerEvent, index: number) {
  if (!(event.currentTarget as HTMLElement).hasPointerCapture(event.pointerId)) return
  const box = stage.value!.getBoundingClientRect()
  setRotor(index, { x: limit((event.clientX - box.left) / box.width), y: limit((event.clientY - box.top) / box.height) })
}
const KEYS: Record<string, [number, number]> = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }
function key(event: KeyboardEvent, index: number) {
  const r = motion.value.rotors[index]!
  const step = KEYS[event.key]
  if (step) setRotor(index, { x: limit(r.x + step[0] * 0.005), y: limit(r.y + step[1] * 0.01) })
  else if (event.key === 'Delete' || event.key === 'Backspace') remove(index)
  else return
  event.preventDefault()
}

const source = ref<number>()
const designed = computed(() => props.others.filter((o) => o.picture.motion))
function copy() {
  const from = designed.value[source.value ?? -1]?.picture.motion
  if (from) picture.value = { ...picture.value, motion: { ...from, rotors: from.rotors.slice(0, game.limits.graphicRotors), frames: from.frames.slice(0, game.limits.graphicFrames) } }
  source.value = undefined
}

/* Probeflug */
const marker = useTemplateRef<HTMLElement>('marker')
const rig = computed(() => rigOf({ look: { [props.view]: picture.value } as VehicleLook, icon: props.type.icon, org: props.type.org, air: !!props.type.capabilities.air }))
let frame = 0
let last = 0
let way = 0
function draw(time: number) {
  frame = requestAnimationFrame(draw)
  if (flying.value) way += Math.min(100, time - last) / 3200
  last = time
  const element = marker.value
  if (!element) return
  element.style.left = `${50 + 36 * Math.cos(way)}%`
  element.style.top = `${50 + 30 * Math.sin(way)}%`
  poseRig(element, rig.value, { heading: (Math.atan2(-Math.sin(way) * 2, -Math.cos(way)) * 180) / Math.PI })
}
onMounted(() => (frame = requestAnimationFrame(draw)))
onBeforeUnmount(() => cancelAnimationFrame(frame))
</script>

<template>
  <section class="motion-editor">
    <h4>Animation im Flug <span class="muted">Läuft auf der Karte, solange der Hubschrauber fliegt. An der Wache steht alles still.</span></h4>
    <div class="grid">
      <div class="scene">
        <div class="air">
          <!-- eslint-disable-next-line vue/no-v-html -- eigene Zeichnung aus geprüften Zahlen und Bildnummern -->
          <div ref="marker" class="marker-vehicle" :class="{ flying, emergency: flying }" v-html="rig.html" />
          <button type="button" class="btn btn-small" @click="flying = !flying">{{ flying ? 'Anhalten' : 'Probeflug starten' }}</button>
        </div>
        <div ref="stage" class="stage" :class="view">
          <PackPicture :picture="picture" :flying="flying" />
          <button
            v-for="(r, i) in motion.rotors" :key="i" type="button" class="handle" :aria-pressed="i === chosen" :aria-label="`Drehpunkt von Rotor ${i + 1}, mit den Pfeiltasten verschieben`"
            :style="{ left: `${r.x * 100}%`, top: `${r.y * 100}%` }" @pointerdown="grab($event, i)" @pointermove="drag($event, i)" @keydown="key($event, i)" @focus="chosen = i"
          >{{ i + 1 }}</button>
        </div>
        <p class="muted">Ziehe die Nummern auf die Drehpunkte. Am besten zeigt dein Bild den Hubschrauber ohne Rotorblätter.</p>
      </div>
      <div class="settings">
        <div class="row">
          <button type="button" class="btn btn-small" :disabled="full" @click="addMain">Hauptrotor dazu</button>
          <button type="button" class="btn btn-small" :disabled="full" @click="addTail">Heckrotor dazu</button>
          <small class="muted">{{ motion.rotors.length }} von {{ game.limits.graphicRotors }}</small>
        </div>
        <fieldset v-if="rotor">
          <legend>Rotor {{ chosen + 1 }}</legend>
          <div class="row">
            <img v-if="rotor.image" class="own" :src="imageUrl(rotor.image)" alt="Eigenes Bild des Rotors" />
            <button type="button" class="btn btn-small" @click="emit('pick', 'Bild des Rotors', (id) => edit({ image: id }))">{{ rotor.image ? 'Bild tauschen' : 'Eigenes Bild nehmen' }}</button>
            <button v-if="rotor.image" type="button" class="btn btn-small" @click="edit({ image: undefined })">Wieder zeichnen</button>
          </div>
          <small v-if="rotor.image" class="muted">Der Drehpunkt ist die Mitte dieses Bildes.</small>
          <template v-else>
            <label v-if="!rotor.flat">Rotorblätter ({{ rotor.blades }}) <input type="range" min="2" max="8" :value="rotor.blades" @input="edit({ blades: number($event) })" /></label>
            <label>Farbe <input type="color" :value="rotor.color" @input="edit({ color: ($event.target as HTMLInputElement).value })" /></label>
          </template>
          <label>Größe ({{ Math.round(rotor.size * 100) }} %) <input type="range" min="0.03" max="3" step="0.01" :value="rotor.size" @input="edit({ size: number($event) })" /></label>
          <label>Eine Umdrehung dauert {{ (rotor.turnMs / 1000).toLocaleString('de-DE') }} Sekunden <input type="range" min="100" max="5000" step="50" :value="rotor.turnMs" @input="edit({ turnMs: number($event) })" /></label>
          <label class="check"><input type="checkbox" :checked="rotor.flat" @change="edit({ flat: !rotor.flat })" /> Genau von der Seite zu sehen, die Blätter werden kürzer und länger</label>
          <button type="button" class="btn btn-small" @click="remove(chosen)">Rotor löschen</button>
        </fieldset>
        <fieldset>
          <legend>Bildfolge ({{ motion.frames.length }} von {{ game.limits.graphicFrames }})</legend>
          <small class="muted">Im Flug wechseln sich diese Bilder mit dem ersten ab, zum Beispiel für eine laufende Winde oder selbst gezeichnete Rotoren.</small>
          <ol v-if="motion.frames.length" class="frames">
            <li v-for="(id, i) in motion.frames" :key="i">
              <img :src="imageUrl(id)" alt="" />
              <span class="row">
                <button type="button" class="btn btn-small" :disabled="!i" :aria-label="`Bild ${i + 2} nach vorn`" @click="shiftFrame(i, -1)">←</button>
                <button type="button" class="btn btn-small" :disabled="i === motion.frames.length - 1" :aria-label="`Bild ${i + 2} nach hinten`" @click="shiftFrame(i, 1)">→</button>
                <button type="button" class="btn btn-small" @click="change({ frames: motion.frames.filter((_, n) => n !== i) })">Entfernen</button>
              </span>
            </li>
          </ol>
          <button type="button" class="btn btn-small" :disabled="motion.frames.length >= game.limits.graphicFrames" @click="addFrame">Bild hinzufügen</button>
          <label v-if="motion.frames.length">Jedes Bild steht {{ (motion.frameMs / 1000).toLocaleString('de-DE') }} Sekunden <input type="range" min="40" max="2000" step="20" :value="motion.frameMs" @input="change({ frameMs: number($event) })" /></label>
        </fieldset>
        <div v-if="designed.length" class="row">
          <select v-model="source" class="input" aria-label="Animation übernehmen von"><option :value="undefined">Animation übernehmen von …</option><option v-for="(o, i) in designed" :key="i" :value="i">{{ o.name }}</option></select>
          <button type="button" class="btn" :disabled="source === undefined" @click="copy">Übernehmen</button>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.motion-editor { display: grid; gap: 10px; padding-top: 12px; border-top: 1px solid var(--line); }
h4 { margin: 0; }
h4 .muted { margin-left: 6px; font-weight: 400; }
.grid { display: grid; grid-template-columns: minmax(0, 1fr) 270px; gap: 16px; }
.scene, .settings { display: grid; gap: 10px; align-content: start; }
.air { position: relative; height: 170px; overflow: hidden; border-radius: var(--radius); background: #cfd8bd; --vehicle-scale: 1.6; }
.air .btn { position: absolute; right: 8px; bottom: 8px; }
.marker-vehicle { position: absolute; z-index: 0; width: 26px; height: 26px; margin: -13px 0 0 -13px; }
.marker-vehicle :deep(> div) { animation: none; }
.stage { position: relative; justify-self: center; width: min(72%, 420px); margin: 48px 0; background: repeating-conic-gradient(#8a8a8a 0 25%, #7d7d7d 0 50%) 0 0 / 22px 22px; }
.stage.top { width: min(50%, 150px); }
.handle { position: absolute; display: grid; place-items: center; width: 24px; height: 24px; padding: 0; translate: -50% -50%; border: 1px dashed #fff; border-radius: 50%; background: rgb(0 0 0 / 55%); color: #fff; font-size: 12px; cursor: grab; touch-action: none; }
.handle[aria-pressed='true'] { border: 2px solid #fff; background: var(--accent); }
.settings label:not(.check) { display: grid; gap: 4px; }
.check { display: flex; align-items: center; gap: 8px; }
fieldset { display: grid; gap: 10px; margin: 0; padding: 10px; border: 1px solid var(--line); border-radius: var(--radius); }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.row .input { flex: 1; min-width: 0; }
.own { width: 40px; height: 40px; object-fit: contain; background: #8a8a8a; }
.frames { display: grid; gap: 6px; margin: 0; padding: 0; list-style: none; }
.frames li { display: flex; align-items: center; gap: 8px; }
.frames img { width: 60px; height: 40px; object-fit: contain; background: #8a8a8a; }
@media (max-width: 900px) { .grid { grid-template-columns: minmax(0, 1fr); } }
</style>
