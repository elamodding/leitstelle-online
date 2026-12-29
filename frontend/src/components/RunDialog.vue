<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef } from 'vue'
import { isStill } from '@/lib/motion'
import { advance, bestRun, HEIGHT, meters, newRun, saveRun, type Controls, type Run } from '@/lib/runGame'
import { paint } from '@/lib/runScene'
import BaseDialog from './BaseDialog.vue'

/** Einsatzlauf: springen, ducken, möglichst weit kommen. Die Einsätze auf der Karte laufen währenddessen weiter. */
const emit = defineEmits<{ close: [] }>()
const canvas = useTemplateRef<HTMLCanvasElement>('canvas')
const state = ref<'ready' | 'running' | 'paused' | 'over'>('ready')
const way = ref(0)
const best = ref(bestRun())
const record = ref(false)
const text = computed(() => ({
  ready: 'Springen startet den Lauf',
  running: '',
  paused: 'Pause. Springen geht weiter',
  over: record.value ? `${way.value} Meter, neue Bestweite!` : `Gestolpert nach ${way.value} Metern`,
}[state.value]))

let run: Run = newRun()
const controls: Controls = { jump: false, duck: false }
let width = 640
let scale = 1
let frame = 0
let last = 0
/** Wer im letzten Augenblick noch springt, soll nicht aus Versehen gleich neu anfangen. */
const PAUSE = 450
let ended = 0

function draw() {
  const g = canvas.value?.getContext('2d')
  if (!g) return
  g.setTransform(scale, 0, 0, scale, 0, 0)
  paint(g, run, width, isStill())
}
/** Schmale Bildschirme zeigen weniger Strecke, aber genug zum Reagieren. */
const NARROWEST = 460
function measure() {
  const element = canvas.value
  if (!element?.clientWidth) return
  width = Math.max(NARROWEST, element.clientWidth)
  scale = (element.clientWidth * Math.min(3, devicePixelRatio || 1)) / width
  element.width = Math.round(width * scale)
  element.height = Math.round(HEIGHT * scale)
  draw()
}
function tick(now: number) {
  if (state.value !== 'running') return
  advance(run, controls, (now - last) / 1000, width)
  last = now
  way.value = meters(run)
  draw()
  if (run.over) {
    state.value = 'over'
    ended = now
    record.value = saveRun(way.value)
    best.value = Math.max(best.value, way.value)
  } else frame = requestAnimationFrame(tick)
}
function go() {
  if (state.value === 'running' || (state.value === 'over' && performance.now() - ended < PAUSE)) return
  if (state.value !== 'paused') {
    run = newRun()
    record.value = false
  }
  state.value = 'running'
  last = performance.now()
  frame = requestAnimationFrame(tick)
}
function pause() {
  release()
  if (state.value === 'running') state.value = 'paused'
}
function release() {
  controls.jump = controls.duck = false
}
function jump() {
  go()
  controls.jump = true
}

const JUMP_KEYS = [' ', 'ArrowUp', 'w', 'W']
const DUCK_KEYS = ['ArrowDown', 's', 'S']
function key(event: KeyboardEvent) {
  if (event.ctrlKey || event.metaKey || event.altKey) return
  const down = event.type === 'keydown'
  const jumps = JUMP_KEYS.includes(event.key)
  if (!jumps && !DUCK_KEYS.includes(event.key)) return
  // Mit der Leertaste lässt sich „Schließen“ weiter auslösen.
  if (event.key === ' ' && (event.target as Element).closest('button')) return
  event.preventDefault()
  event.stopPropagation()
  if (event.repeat) return
  if (!jumps) controls.duck = down
  else if (down) jump()
  else controls.jump = false
}

let watcher: ResizeObserver | undefined
onMounted(() => {
  watcher = new ResizeObserver(measure)
  watcher.observe(canvas.value!)
  measure()
  addEventListener('keydown', key, true)
  addEventListener('keyup', key, true)
  addEventListener('blur', pause)
  document.addEventListener('visibilitychange', pause)
})
onBeforeUnmount(() => {
  watcher?.disconnect()
  cancelAnimationFrame(frame)
  removeEventListener('keydown', key, true)
  removeEventListener('keyup', key, true)
  removeEventListener('blur', pause)
  document.removeEventListener('visibilitychange', pause)
})
</script>

<template>
  <BaseDialog title="Einsatzlauf" @close="emit('close')">
    <div class="run">
      <p class="score"><span><b>{{ way }}</b> m</span><span class="muted">Bestweite <b>{{ best }}</b> m</span></p>
      <div class="stage">
        <canvas
          ref="canvas" role="img" aria-label="Laufspiel: Eine Feuerwehrkraft läuft und weicht Hindernissen aus"
          @pointerdown.prevent="jump" @pointerup="controls.jump = false" @pointercancel="controls.jump = false" @pointerleave="controls.jump = false" @contextmenu.prevent
        />
        <p v-if="text" class="note" role="status">{{ text }}</p>
      </div>
      <div class="keys">
        <button type="button" class="btn key" @pointerdown.prevent="controls.duck = true" @pointerup="controls.duck = false" @pointercancel="controls.duck = false" @pointerleave="controls.duck = false" @contextmenu.prevent>Ducken</button>
        <button type="button" class="btn btn-primary key" @pointerdown.prevent="jump" @pointerup="controls.jump = false" @pointercancel="controls.jump = false" @pointerleave="controls.jump = false" @contextmenu.prevent>{{ state === 'over' ? 'Nochmal' : state === 'ready' ? 'Los' : 'Springen' }}</button>
      </div>
      <p class="muted hint">Springen mit Leertaste oder Pfeil nach oben, ducken mit Pfeil nach unten. Kurz drücken springt niedriger. Einsätze auf der Karte gehen weiter.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.run { display: grid; gap: 12px; padding: 14px; }
p { margin: 0; }
.score { display: flex; align-items: baseline; justify-content: space-between; font-variant-numeric: tabular-nums; }
.score span:first-child b { font-family: var(--font-heading, inherit); font-size: 28px; line-height: 1; }
.stage { position: relative; }
canvas { display: block; width: 100%; aspect-ratio: 640 / 220; border-radius: var(--radius); cursor: pointer; touch-action: none; user-select: none; -webkit-user-select: none; }
.note { position: absolute; top: 14%; left: 50%; max-width: 92%; padding: 6px 14px; background: rgb(0 0 0 / 72%); border-radius: var(--radius); color: #fff; font-weight: 600; text-align: center; transform: translateX(-50%); pointer-events: none; }
.keys { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.key { min-height: 52px; font-size: 16px; touch-action: none; user-select: none; -webkit-user-select: none; }
.hint { font-size: 13px; }
</style>
