<script setup lang="ts">
import { onBeforeUnmount, onMounted, useTemplateRef } from 'vue'
import { createFlake, fall, flakeCount, type Flake } from '@/lib/season'

/** Schneeflocken über der ganzen Seite. Sie fangen keine Klicks ab und ruhen, wenn die Seite nicht zu sehen ist. */
const canvas = useTemplateRef<HTMLCanvasElement>('canvas')
const FRAME = 1000 / 30
let flakes: Flake[] = []
let frame = 0
let last = 0
let [width, height] = [0, 0]

function resize() {
  const el = canvas.value
  if (!el) return
  // Doppelte Auflösung reicht, mehr kostet auf Tablets nur Leistung.
  const scale = Math.min(2, window.devicePixelRatio || 1);
  [width, height] = [window.innerWidth, window.innerHeight]
  el.width = width * scale
  el.height = height * scale
  el.getContext('2d')?.setTransform(scale, 0, 0, scale, 0, 0)
  flakes = Array.from({ length: flakeCount(width, height) }, () => createFlake(width, height))
}
function draw(time: number) {
  frame = requestAnimationFrame(draw)
  if (time - last < FRAME) return
  const seconds = Math.min(0.1, (time - last) / 1000)
  last = time
  const context = canvas.value?.getContext('2d')
  if (!context) return
  context.clearRect(0, 0, width, height)
  // Der dunkle Rand hält die Flocken auch auf der hellen Karte sichtbar.
  context.fillStyle = '#ffffffe0'
  context.strokeStyle = '#5c636b70'
  context.lineWidth = 0.7
  for (const flake of flakes) {
    fall(flake, seconds, width, height)
    context.beginPath()
    context.arc(flake.x, flake.y, flake.size, 0, Math.PI * 2)
    context.fill()
    context.stroke()
  }
}
onMounted(() => {
  resize()
  window.addEventListener('resize', resize)
  frame = requestAnimationFrame(draw)
})
onBeforeUnmount(() => {
  cancelAnimationFrame(frame)
  window.removeEventListener('resize', resize)
})
</script>

<template><canvas ref="canvas" class="snow" aria-hidden="true" /></template>

<style scoped>
.snow { position: fixed; inset: 0; z-index: 1950; width: 100%; height: 100%; pointer-events: none; }
</style>
