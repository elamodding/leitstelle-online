<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { EQUIPMENT_WIDTHS, mapWidth, opposite, PRESETS, STEPS } from '@/lib/graphics'
import type { Light, LightShape, Picture } from '@/lib/types'
import PackPicture from './PackPicture.vue'

/** Blaulicht auf ein Bild setzen: Leuchten platzieren und Takt für Takt festlegen, wann sie blitzen. */
const picture = defineModel<Picture>({ required: true })
const props = defineProps<{ view: 'side' | 'top'; others: { name: string; picture: Picture }[]; equipment?: 'TRAILER' | 'CONTAINER' }>()
const COLORS = [
  { value: '#1e6bff', name: 'Blau' }, { value: '#ffb300', name: 'Gelb' }, { value: '#ffffff', name: 'Weiß' }, { value: '#ff2a1f', name: 'Rot' },
]
const SHAPES: { key: LightShape; label: string }[] = [
  { key: 'ROUND', label: 'rund' }, { key: 'BAR', label: 'Lichtbalken' }, { key: 'FLASH', label: 'Frontblitzer' },
]
const WHEN: { key: NonNullable<Light['when']> | ''; label: string }[] = [
  { key: '', label: 'mit Blaulicht' }, { key: 'BRAKE', label: 'beim Bremsen' }, { key: 'NIGHT', label: 'nachts (19 bis 7 Uhr)' }, { key: 'ALWAYS', label: 'immer, sobald es fährt' },
]

const game = useGame()
const stage = useTemplateRef<HTMLElement>('stage')
const chosen = ref(-1)
const lit = ref(true)
const lights = computed(() => picture.value.lights)
const light = computed(() => lights.value[chosen.value])
const full = computed(() => lights.value.length >= game.limits.graphicLights)

const change = (part: Partial<Picture>) => (picture.value = { ...picture.value, ...part })
const setLight = (index: number, part: Partial<Light>) =>
  change({ lights: lights.value.map((l, i) => (i === index ? { ...l, ...part } : l)) })
const edit = (part: Partial<Light>) => setLight(chosen.value, part)
function add(next: Light) {
  if (full.value) return
  const all = [...lights.value, next]
  change({ lights: all })
  chosen.value = all.length - 1
}
function remove(index: number) {
  const rest = lights.value.filter((_, i) => i !== index)
  change({ lights: rest })
  chosen.value = Math.min(index, rest.length - 1)
}
/** Zweite Leuchte auf der anderen Seite, die im Wechsel blitzt. */
const pair = (l: Light) => add({ ...l, x: props.view === 'top' ? 1 - l.x : Math.min(1, l.x + l.size * 1.5), pattern: opposite(l.pattern) })

const limit = (value: number) => Math.min(1, Math.max(0, value))
function at(event: PointerEvent) {
  const box = stage.value!.getBoundingClientRect()
  return { x: limit((event.clientX - box.left) / box.width), y: limit((event.clientY - box.top) / box.height) }
}
function place(event: PointerEvent) {
  // Eine weitere Leuchte sieht aus wie die zuletzt gewählte.
  const last = light.value ?? lights.value.at(-1) ?? { size: 0.06, shape: 'ROUND', color: COLORS[0]!.value, pattern: PRESETS[0]!.pattern }
  add({ ...last, ...at(event) })
}
function grab(event: PointerEvent, index: number) {
  chosen.value = index
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
}
function drag(event: PointerEvent, index: number) {
  if ((event.currentTarget as HTMLElement).hasPointerCapture(event.pointerId)) setLight(index, at(event))
}
const KEYS: Record<string, [number, number]> = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }
function key(event: KeyboardEvent, index: number) {
  const l = lights.value[index]!
  const step = KEYS[event.key]
  if (step) setLight(index, { x: limit(l.x + step[0] * 0.005), y: limit(l.y + step[1] * 0.01) })
  else if (event.key === 'Delete' || event.key === 'Backspace') remove(index)
  else return
  event.preventDefault()
}
const toggle = (index: number, step: number) =>
  setLight(index, { pattern: [...lights.value[index]!.pattern].map((on, i) => (i === step ? (on === '1' ? '0' : '1') : on)).join('') })

const lamps = computed(() => props.others.filter((o) => o.picture.lights.length))
const source = ref<number>()
function copy() {
  const from = lamps.value[source.value ?? -1]
  if (from) change({ lights: from.picture.lights.slice(0, game.limits.graphicLights), cycle: from.picture.cycle })
  source.value = undefined
  chosen.value = -1
}
const number = (event: Event) => Number((event.target as HTMLInputElement).value)
</script>

<template>
  <div class="lights">
    <div class="scene">
      <div ref="stage" class="stage" :class="view" @pointerdown.self="place">
        <PackPicture :picture="picture" :all="lit" />
        <button
          v-for="(l, i) in lights" :key="i" type="button" class="handle" :aria-pressed="i === chosen" :aria-label="`Leuchte ${i + 1}, mit den Pfeiltasten verschieben`"
          :style="{ left: `${l.x * 100}%`, top: `${l.y * 100}%`, width: `max(22px, ${l.size * 100}%)` }"
          @pointerdown="grab($event, i)" @pointermove="drag($event, i)" @keydown="key($event, i)" @focus="chosen = i"
        />
      </div>
      <p class="muted">{{ lights.length ? 'Tippe ins Bild für eine weitere Leuchte. Vorhandene lassen sich ziehen.' : equipment ? 'Hat er eigene Leuchten, tippe im Bild auf ihre Stelle.' : 'Tippe im Bild auf die Stelle, an der das Blaulicht sitzt.' }} {{ lights.length }} von {{ game.limits.graphicLights }} Leuchten.</p>
      <div class="road" aria-hidden="true">
        <span class="muted">So groß auf der Karte</span>
        <span class="mini" :style="{ width: `${mapWidth(picture, view, equipment && EQUIPMENT_WIDTHS[equipment])}px` }"><PackPicture :picture="picture" :all="lit" /></span>
      </div>
    </div>

    <div class="settings">
      <label class="check"><input v-model="lit" type="checkbox" /> Leuchten in der Vorschau an</label>
      <label>Ein Durchgang dauert {{ (picture.cycle / 1000).toLocaleString('de-DE') }} Sekunden <input type="range" min="800" max="4000" step="50" :value="picture.cycle" @input="change({ cycle: number($event) })" /></label>
      <fieldset v-if="light">
        <legend>Leuchte {{ chosen + 1 }}</legend>
        <div class="row">
          <button v-for="c in COLORS" :key="c.value" type="button" class="color" :style="{ background: c.value }" :aria-label="c.name" :title="c.name" :aria-pressed="light.color === c.value" @click="edit({ color: c.value })" />
          <input type="color" :value="light.color" aria-label="Andere Farbe" @input="edit({ color: ($event.target as HTMLInputElement).value })" />
        </div>
        <label>Form
          <select class="input" :value="light.shape" @change="edit({ shape: ($event.target as HTMLSelectElement).value as LightShape })"><option v-for="s in SHAPES" :key="s.key" :value="s.key">{{ s.label }}</option></select>
        </label>
        <label>Leuchtet
          <select class="input" :value="light.when ?? ''" @change="edit({ when: (($event.target as HTMLSelectElement).value || undefined) as Light['when'] })"><option v-for="w in WHEN" :key="w.key" :value="w.key">{{ w.label }}</option></select>
        </label>
        <label>Größe <input type="range" min="0.01" max="0.4" step="0.005" :value="light.size" @input="edit({ size: number($event) })" /></label>
        <label>Blitzmuster
          <select class="input" :value="light.pattern" @change="edit({ pattern: ($event.target as HTMLSelectElement).value })">
            <option v-for="p in PRESETS" :key="p.pattern" :value="p.pattern">{{ p.name }}</option>
            <option v-if="!PRESETS.some((p) => p.pattern === light!.pattern)" :value="light.pattern">Eigenes Muster</option>
          </select>
        </label>
        <div class="row">
          <button type="button" class="btn btn-small" :disabled="full" @click="pair(light)">Zweite im Wechsel dazu</button>
          <button type="button" class="btn btn-small" @click="remove(chosen)">Leuchte löschen</button>
        </div>
      </fieldset>
      <div v-if="lamps.length" class="row">
        <select v-model="source" class="input" aria-label="Blaulicht übernehmen von"><option :value="undefined">Blaulicht übernehmen von …</option><option v-for="(o, i) in lamps" :key="i" :value="i">{{ o.name }}</option></select>
        <button type="button" class="btn" :disabled="source === undefined" @click="copy">Übernehmen</button>
      </div>
    </div>

    <div v-if="lights.length" class="timeline">
      <h4>Ablauf <span class="muted">Jedes Feld ist ein Takt. Hell heißt: Die Leuchte ist an.</span></h4>
      <div v-for="(l, i) in lights" :key="i" class="track" :class="{ active: i === chosen }">
        <button type="button" class="link" @click="chosen = i">Leuchte {{ i + 1 }}</button>
        <div role="group" :aria-label="`Takte der Leuchte ${i + 1}`">
          <button v-for="step in STEPS" :key="step" type="button" class="step" :aria-label="`Takt ${step}`" :aria-pressed="l.pattern[step - 1] === '1'" :style="l.pattern[step - 1] === '1' ? { background: l.color } : {}" @click="toggle(i, step - 1)" />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.lights { display: grid; grid-template-columns: minmax(0, 1fr) 270px; gap: 16px; }
.scene { display: grid; gap: 8px; align-content: start; }
.stage { position: relative; justify-self: center; width: min(100%, 560px); touch-action: none; cursor: copy; background: repeating-conic-gradient(#333 0 25%, #2a2a2a 0 50%) 0 0 / 22px 22px; }
.stage.top { width: min(100%, 200px); }
.stage > .pack-picture, .stage > .pack-image { pointer-events: none; }
.handle { position: absolute; aspect-ratio: 1; padding: 0; translate: -50% -50%; background: none; border: 1px dashed #fff; border-radius: 50%; box-shadow: 0 0 0 1px rgb(0 0 0 / 45%); cursor: grab; touch-action: none; }
.handle[aria-pressed='true'] { border: 2px solid #fff; box-shadow: 0 0 0 1px #000; }
.road { display: flex; align-items: center; justify-content: space-between; min-height: 60px; padding: 8px 14px; background: linear-gradient(#5b5f63 0 0) center / 100% 26px no-repeat, #d9d4c8; border-radius: var(--radius); overflow: hidden; }
.road .muted { color: #222; background: #d9d4c8; padding: 2px 6px; border-radius: 6px; }
.mini { display: block; flex: none; margin-inline: auto; }
.settings { display: grid; gap: 12px; align-content: start; }
.settings label:not(.check) { display: grid; gap: 4px; }
.check { display: flex; align-items: center; gap: 8px; }
fieldset { display: grid; gap: 10px; margin: 0; padding: 10px; border: 1px solid var(--line); border-radius: var(--radius); }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.row .input { flex: 1; min-width: 0; }
.color { width: 28px; height: 28px; border: 2px solid var(--line); border-radius: 50%; }
.color[aria-pressed='true'] { border-color: #fff; outline: 1px solid #000; }
.timeline { grid-column: 1 / -1; display: grid; gap: 4px; }
h4 { margin: 0 0 4px; }
h4 .muted { font-weight: 400; margin-left: 6px; }
.track { display: grid; grid-template-columns: 82px 1fr; align-items: center; gap: 8px; padding: 3px 6px; border-radius: var(--radius); }
.track.active { background: var(--surface-3); }
.track > div { display: grid; grid-template-columns: repeat(16, 1fr); gap: 2px; }
.step { height: 22px; padding: 0; background: #0c0c0c; border: 1px solid var(--line); border-radius: 2px; }
.step:nth-child(4n + 1) { border-left-color: #8a8a8a; }
@media (max-width: 900px) { .lights { grid-template-columns: minmax(0, 1fr); } }
</style>
