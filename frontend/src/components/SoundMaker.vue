<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { cut, headroom, MAX_STEPS, RATE, RECIPES, render, secondsOf, wave, type Recipe, type Waveform } from '@/lib/soundpack'
import { decode, endPreview, previewSamples, useSounds } from '@/sounds'
import BaseDialog from './BaseDialog.vue'
import UiIcon from './UiIcon.vue'

/** Neuer Ton: eine Aufnahme zuschneiden oder einen aus Tönen bauen. */
const props = defineProps<{ title: string; pack: number }>()
const emit = defineEmits<{ close: []; made: [id: string] }>()
const WAVEFORMS: Record<Waveform, string> = { sine: 'weich', triangle: 'rund', square: 'hart', sawtooth: 'schneidend' }
const copy = <T,>(value: T) => JSON.parse(JSON.stringify(value)) as T

const game = useGame()
const { overview, busy, run } = useSounds()
const mode = ref<'file' | 'build'>('file')
const name = ref('')
const recording = ref<Float32Array>()
const problem = ref('')
const reading = ref(false)
const range = ref({ start: 0, end: 0 })
const louder = ref(true)
const length = computed(() => (recording.value?.length ?? 0) / RATE)
const recipe = ref<Recipe>(copy(RECIPES[0]!.recipe))

const seconds = computed(() => (mode.value === 'file' ? Math.max(0, range.value.end - range.value.start) : secondsOf(recipe.value)))
const format = (value: number) => value.toLocaleString('de-DE', { minimumFractionDigits: 1, maximumFractionDigits: 1 })
const ready = computed(() => (mode.value === 'build' || !!recording.value) && seconds.value >= 0.05 && seconds.value <= game.limits.soundSeconds)

async function pick(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  problem.value = ''
  if (file.size > 30_000_000) {
    problem.value = 'Die Datei ist größer als 30 MB. Schneide sie vorher kürzer.'
    return
  }
  reading.value = true
  try {
    const samples = await decode(file)
    recording.value = samples
    range.value = { start: 0, end: Math.floor(Math.min(samples.length / RATE, game.limits.soundSeconds) * 100) / 100 }
    if (!name.value.trim()) name.value = file.name.replace(/\.[^.]+$/, '').slice(0, 60)
  } catch {
    problem.value = 'Dein Browser kann diese Datei nicht lesen. MP3 und WAV gehen überall.'
  } finally {
    reading.value = false
  }
}
/** Ende und Anfang bleiben in der richtigen Reihenfolge. */
function move(side: 'start' | 'end', value: number) {
  const next = { ...range.value, [side]: value }
  if (next.end < next.start) next[side === 'start' ? 'end' : 'start'] = value
  range.value = next
}

/** 60 Balken aus der ganzen Aufnahme, jeder zeigt die lauteste Stelle. */
const bars = computed(() => {
  const all = recording.value
  if (!all) return []
  const width = Math.max(1, Math.floor(all.length / 60))
  return Array.from({ length: 60 }, (_, i) => {
    let peak = 0
    for (let at = i * width; at < Math.min(all.length, (i + 1) * width); at++) peak = Math.max(peak, Math.abs(all[at]!))
    return { height: Math.max(3, Math.min(1, peak) * 100), used: ((i + 0.5) / 60) * length.value >= range.value.start && ((i + 0.5) / 60) * length.value <= range.value.end }
  })
})

function samples(): Float32Array {
  if (mode.value === 'build') return render(recipe.value)
  const piece = cut([recording.value!], range.value.start, range.value.end)
  return louder.value ? cut([piece], 0, piece.length / RATE, headroom(piece)) : piece
}
function toggleMode(next: typeof mode.value) {
  endPreview()
  mode.value = next
}
async function save() {
  const file = new File([wave(samples())], 'ton.wav', { type: 'audio/wav' })
  const own = overview.value?.packs.some((p) => p.id === props.pack)
  const created = await run(() => api.uploadSound(name.value.trim(), file, own ? undefined : props.pack))
  if (created) emit('made', created.id)
}
onUnmounted(endPreview)
</script>

<template>
  <BaseDialog :title="title" @close="emit('close')">
    <form id="sound-maker" class="form" @submit.prevent="save">
      <div class="modes" role="group" aria-label="Woher der Ton kommt">
        <button type="button" class="btn" :aria-pressed="mode === 'file'" @click="toggleMode('file')">Aufnahme hochladen</button>
        <button type="button" class="btn" :aria-pressed="mode === 'build'" @click="toggleMode('build')">Ton selbst bauen</button>
      </div>
      <template v-if="mode === 'file'">
        <label>Datei von deinem Gerät <input class="input" type="file" accept="audio/*" @change="pick" /></label>
        <p v-if="reading" class="muted" role="status">Liest die Aufnahme …</p>
        <p v-if="problem" class="problem" role="alert">{{ problem }}</p>
        <template v-if="recording">
          <div class="bars" aria-hidden="true"><i v-for="(b, i) in bars" :key="i" :class="{ used: b.used }" :style="{ height: `${b.height}%` }" /></div>
          <label>Anfang: {{ format(range.start) }} s <input type="range" min="0" :max="length" step="0.05" :value="range.start" @input="move('start', Number(($event.target as HTMLInputElement).value))" /></label>
          <label>Ende: {{ format(range.end) }} s <input type="range" min="0" :max="length" step="0.05" :value="range.end" @input="move('end', Number(($event.target as HTMLInputElement).value))" /></label>
          <label class="check"><input v-model="louder" type="checkbox" /> So laut wie möglich, ohne zu übersteuern</label>
        </template>
      </template>
      <template v-else>
        <div class="row"><span class="muted">Anfangen mit:</span><button v-for="r in RECIPES" :key="r.label" type="button" class="btn btn-small" @click="recipe = copy(r.recipe)">{{ r.label }}</button></div>
        <div class="row">
          <label>Klang <select v-model="recipe.waveform" class="input"><option v-for="(label, key) in WAVEFORMS" :key="key" :value="key">{{ label }}</option></select></label>
          <label>Wiederholungen <input v-model.number="recipe.repeat" class="input" type="number" min="1" max="20" required /></label>
        </div>
        <div class="steps">
          <table>
            <thead><tr><th>Ton in Hz</th><th>gleitet bis</th><th>zweiter Ton</th><th>Dauer in ms</th><th /></tr></thead>
            <tbody>
              <tr v-for="(s, i) in recipe.steps" :key="i">
                <td><input v-model.number="s.frequency" class="input" type="number" min="0" max="6000" required :aria-label="`Ton ${i + 1} in Hertz`" /></td>
                <td><input v-model.number="s.to" class="input" type="number" min="0" max="6000" required :aria-label="`Ton ${i + 1} gleitet bis`" /></td>
                <td><input v-model.number="s.second" class="input" type="number" min="0" max="6000" required :aria-label="`Zweiter Ton zu Ton ${i + 1}`" /></td>
                <td><input v-model.number="s.ms" class="input" type="number" min="20" max="5000" step="10" required :aria-label="`Dauer von Ton ${i + 1}`" /></td>
                <td><button type="button" class="btn btn-small" :aria-label="`Ton ${i + 1} entfernen`" :disabled="recipe.steps.length === 1" @click="recipe.steps.splice(i, 1)"><UiIcon name="close" :size="14" /></button></td>
              </tr>
            </tbody>
          </table>
        </div>
        <button type="button" class="btn btn-small" :disabled="recipe.steps.length >= MAX_STEPS" @click="recipe.steps.push({ ...recipe.steps[recipe.steps.length - 1]! })">Ton anhängen</button>
        <p class="muted">0 Hz ist eine Pause. Bei „gleitet bis“ und „zweiter Ton“ heißt 0: nicht benutzt.</p>
      </template>
      <p :class="seconds > game.limits.soundSeconds ? 'problem' : 'muted'">Länge: {{ format(seconds) }} s, höchstens {{ game.limits.soundSeconds }} s. Hörner laufen als Schleife, dafür reicht ein Durchgang.</p>
      <label>Name des Tons <input v-model="name" class="input" maxlength="60" required /></label>
    </form>
    <template #footer>
      <button class="btn" :disabled="!ready" @click="previewSamples(samples())">Anhören</button>
      <button class="btn btn-primary" form="sound-maker" :disabled="busy || !ready || !name.trim()">Speichern und verwenden</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 12px; justify-items: start; padding: 16px; }
.form > label:not(.check) { display: grid; gap: 5px; width: 100%; }
.modes, .row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
.row label { display: grid; gap: 4px; }
.row input { width: 110px; }
.modes [aria-pressed='true'] { background: var(--accent); color: #fff; }
.check { display: flex; align-items: center; gap: 8px; }
.problem { color: var(--fms-3); }
.bars { display: flex; align-items: center; gap: 2px; width: 100%; height: 70px; padding: 6px; background: var(--surface-3); border-radius: var(--radius); }
.bars i { flex: 1; background: var(--line); }
.bars .used { background: var(--accent); }
input[type='range'] { width: 100%; accent-color: var(--accent); }
.steps { width: 100%; overflow-x: auto; }
.steps th { padding-right: 8px; color: var(--text-muted); font-size: 12px; font-weight: 400; text-align: left; }
.steps td { padding: 3px 6px 3px 0; }
.steps .input { width: 92px; }
</style>
