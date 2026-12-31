<script setup lang="ts">
import { onBeforeUnmount, onMounted, useTemplateRef, watch } from 'vue'
import { mapBusy } from '@/lib/mapBusy'
import { LOOKS } from '@/lib/holidays'
import { burst, createFlake, fall, flakeCount, glow, launch, rise, type Flake, type Rocket, type Spark } from '@/lib/season'
import type { HolidayKey } from '@/lib/types'

/**
 * Schnee, Feuerwerk, Blüten und Ähnliches über der ganzen Seite. Es fängt keine Klicks ab und ruht, wenn die Seite nicht zu sehen ist
 * oder jemand die Karte bewegt: Sonst legte der Browser in jedem Bild eine zweite Fläche so groß wie das Fenster darüber.
 */
const { holiday } = defineProps<{ holiday: HolidayKey }>()
const canvas = useTemplateRef<HTMLCanvasElement>('canvas')
const FRAME = 1000 / 30
const MOST_PIXELS = 1_300_000
/** Umrisse für eine Größe von 1, die Mitte liegt bei 0. */
const SHAPES = {
  hearts: new Path2D('M0 1.500C-2.800-.2-1.800-2 0-.7 1.800-2 2.800-.2 0 1.500z'),
  petals: new Path2D('M0-1.700C1.400-.6 1 1.300 0 1.600-1 1.300-1.400-.6 0-1.700z'),
  confetti: new Path2D('M-.9-1.500H.9V1.500H-.9z'),
  leaves: new Path2D('M0-2.100L.7-.9 1.900-1 1.300.2 2 1 .4.9 0 2.100-.4.9-2 1-1.300.2-1.900-1-.7-.9z'),
}
let flakes: Flake[] = []
let rockets: Rocket[] = []
let sparks: Spark[] = []
let pause = 0.5
let frame = 0
let last = 0
let [width, height] = [0, 0]

function resize() {
  const el = canvas.value
  if (!el) return
  // Doppelte Auflösung reicht, mehr kostet auf Tablets nur Leistung. Auf großen Bildschirmen genügen etwas weniger Bildpunkte.
  const scale = Math.min(2, window.devicePixelRatio || 1, Math.sqrt(MOST_PIXELS / (window.innerWidth * window.innerHeight)));
  [width, height] = [window.innerWidth, window.innerHeight]
  el.width = width * scale
  el.height = height * scale
  el.getContext('2d')?.setTransform(scale, 0, 0, scale, 0, 0)
  fill()
}
function fill() {
  const { falling } = LOOKS[holiday]
  // Bunte Formen sind größer als Flocken, davon genügen weniger.
  const count = falling === 'fireworks' ? 0 : Math.round(flakeCount(width, height) * (falling === 'snow' ? 1 : 0.6))
  flakes = Array.from({ length: count }, () => createFlake(width, height))
  rockets = []
  sparks = []
}
function snow(context: CanvasRenderingContext2D, seconds: number) {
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
function shapes(context: CanvasRenderingContext2D, seconds: number, shape: Path2D, colors: string[]) {
  context.strokeStyle = '#00000050'
  context.lineWidth = 0.25
  flakes.forEach((flake, i) => {
    fall(flake, seconds, width, height)
    const size = 1.5 + flake.size
    context.save()
    context.translate(flake.x, flake.y)
    context.rotate(Math.sin(flake.phase) * 1.2 + i)
    context.scale(size, size)
    context.fillStyle = colors[i % colors.length]!
    context.fill(shape)
    context.stroke(shape)
    context.restore()
  })
}
function fireworks(context: CanvasRenderingContext2D, seconds: number, colors: string[]) {
  pause -= seconds
  if (pause <= 0) {
    rockets.push(launch(width, height, colors))
    pause = 0.7 + Math.random() * 1.6
  }
  rockets = rockets.filter((rocket) => {
    if (!rise(rocket, seconds)) {
      sparks.push(...burst(rocket))
      return false
    }
    context.strokeStyle = '#ffd8a8'
    context.lineWidth = 3
    context.beginPath()
    context.moveTo(rocket.x, rocket.y)
    context.lineTo(rocket.x - rocket.drift * 0.1, rocket.y + 28)
    context.stroke()
    return true
  })
  sparks = sparks.filter((spark) => {
    if (!glow(spark, seconds)) return false
    context.globalAlpha = Math.min(1, spark.life * 1.6)
    // Ein dunkler Saum, damit die Funken auch vor der hellen Karte leuchten.
    context.strokeStyle = '#00000060'
    context.lineWidth = 5
    context.beginPath()
    context.moveTo(spark.x, spark.y)
    context.lineTo(spark.x - spark.vx * 0.09, spark.y - spark.vy * 0.09)
    context.stroke()
    context.strokeStyle = spark.color
    context.lineWidth = 3
    context.stroke()
    return true
  })
  context.globalAlpha = 1
}
function draw(time: number) {
  frame = requestAnimationFrame(draw)
  if (time - last < FRAME) return
  const seconds = Math.min(0.1, (time - last) / 1000)
  last = time
  const context = canvas.value?.getContext('2d')
  if (!context || !canvas.value) return
  // Zwischen zwei Raketen ist nichts zu sehen, dann bleibt die Fläche ganz weg.
  const empty = mapBusy.value || (LOOKS[holiday].falling === 'fireworks' && !rockets.length && !sparks.length)
  canvas.value.style.display = empty ? 'none' : ''
  if (mapBusy.value) return
  context.clearRect(0, 0, width, height)
  const { falling, colors } = LOOKS[holiday]
  if (falling === 'snow') snow(context, seconds)
  else if (falling === 'fireworks') fireworks(context, seconds, colors)
  else shapes(context, seconds, SHAPES[falling], colors)
}
watch(() => holiday, fill)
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

<template><canvas ref="canvas" class="fall" aria-hidden="true" /></template>

<style scoped>
.fall { position: fixed; inset: 0; z-index: 1950; width: 100%; height: 100%; pointer-events: none; }
</style>
