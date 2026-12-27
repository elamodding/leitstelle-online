<script setup lang="ts">
import { computed, ref } from 'vue'
import { MAX_SIZE, MIN_SIZE, PLAIN } from '@/lib/graphics'
import type { Picture, Tune } from '@/lib/types'

/** Größe, Form und Farben eines Bildes, ohne es neu hochzuladen. */
const picture = defineModel<Picture>({ required: true })
const props = defineProps<{ view: 'side' | 'top'; others: { name: string; picture: Picture }[]; equipment?: 'TRAILER' | 'CONTAINER' }>()

const tune = computed(() => picture.value.tune ?? PLAIN)
const same = (a: Tune, b: Tune) => (Object.keys(PLAIN) as (keyof Tune)[]).every((k) => a[k] === b[k])
function set(part: Partial<Tune>) {
  const next = { ...tune.value, ...part }
  picture.value = { ...picture.value, tune: same(next, PLAIN) ? undefined : next }
}
const percent = (value: number) => `${Math.round(value * 100)} %`
const degrees = (value: number) => `${value > 0 ? '+' : ''}${value}°`
interface Slider { key: keyof Tune; label: string; min: number; max: number; step: number; show: (value: number) => string }
const SLIDERS = computed<Slider[]>(() => [
  { key: 'stretch', label: props.view === 'top' ? 'Länge strecken' : 'Höhe strecken', min: 0.4, max: 2.5, step: 0.05, show: percent },
  { key: 'turn', label: 'Auf der Karte drehen', min: -180, max: 180, step: 1, show: degrees },
  { key: 'bright', label: 'Helligkeit', min: 0.3, max: 2, step: 0.05, show: percent },
  { key: 'contrast', label: 'Kontrast', min: 0.3, max: 2, step: 0.05, show: percent },
  { key: 'saturation', label: 'Farbkraft', min: 0, max: 2, step: 0.05, show: percent },
  { key: 'hue', label: 'Farbton verschieben', min: -180, max: 180, step: 5, show: degrees },
])
/** Fertige Looks für die Farben. */
const LOOKS: { name: string; tune: Partial<Tune> }[] = [
  { name: 'Original', tune: { bright: 1, contrast: 1, saturation: 1, hue: 0 } },
  { name: 'Kräftig', tune: { bright: 1.05, contrast: 1.15, saturation: 1.4, hue: 0 } },
  { name: 'Verblasst', tune: { bright: 1.1, contrast: 0.85, saturation: 0.65, hue: 0 } },
  { name: 'Schwarz-weiß', tune: { bright: 1, contrast: 1.1, saturation: 0, hue: 0 } },
]
const active = (look: Partial<Tune>) => (Object.keys(look) as (keyof Tune)[]).every((k) => tune.value[k] === look[k])
const quarter = (by: number) => set({ turn: ((tune.value.turn + by + 540) % 360) - 180 })
const source = ref<number>()
function copy() {
  const from = props.others[source.value ?? -1]?.picture
  if (from) picture.value = { ...picture.value, size: from.size, tune: from.tune }
  source.value = undefined
}
const number = (event: Event) => Number((event.target as HTMLInputElement).value)
</script>

<template>
  <div class="tune">
    <label v-if="view === 'side'" class="check"><input type="checkbox" :checked="picture.right" @change="picture = { ...picture, right: !picture.right }" /> {{ equipment === 'TRAILER' ? 'Die Deichsel zeigt nach rechts' : equipment ? 'Der Bügel für den Haken ist rechts' : 'Das Fahrzeug schaut nach rechts' }}</label>
    <div class="grid">
      <label v-if="!equipment">Größe auf der Karte ({{ percent(picture.size) }}) <input type="range" :min="MIN_SIZE" :max="MAX_SIZE" step="0.05" :value="picture.size" @input="picture = { ...picture, size: number($event) }" /></label>
      <label v-for="s in SLIDERS" :key="s.key">{{ s.label }} ({{ s.show(tune[s.key]) }}) <input type="range" :min="s.min" :max="s.max" :step="s.step" :value="tune[s.key]" @input="set({ [s.key]: number($event) })" /></label>
    </div>
    <div class="row">
      <button type="button" class="btn btn-small" @click="quarter(-90)">90° nach links</button>
      <button type="button" class="btn btn-small" @click="quarter(90)">90° nach rechts</button>
      <span class="sep">Farben:</span>
      <button v-for="l in LOOKS" :key="l.name" type="button" class="btn btn-small" :aria-pressed="active(l.tune)" :class="{ 'btn-primary': active(l.tune) }" @click="set(l.tune)">{{ l.name }}</button>
      <button type="button" class="btn btn-small" :disabled="!picture.tune" @click="set(PLAIN)">Alles zurücksetzen</button>
    </div>
    <div v-if="others.length" class="row">
      <select v-model="source" class="input" aria-label="Größe und Farben übernehmen von"><option :value="undefined">Größe und Farben übernehmen von …</option><option v-for="(o, i) in others" :key="i" :value="i">{{ o.name }}</option></select>
      <button type="button" class="btn" :disabled="source === undefined" @click="copy">Übernehmen</button>
    </div>
  </div>
</template>

<style scoped>
.tune { display: grid; gap: 12px; }
.grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 10px 20px; }
.grid label { display: grid; gap: 4px; }
.check { display: flex; align-items: center; gap: 8px; }
.row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.row .input { flex: 0 1 300px; min-width: 0; }
.sep { margin-left: 8px; color: var(--text-muted); }
</style>
