<script lang="ts">
import { ref as shared } from 'vue'

/** Offene Ebenen, die oberste zeigt den Hinweis: Ein Fenster verdeckt das Spiel, ein zweites Fenster das erste. */
const layers = shared<symbol[]>([])
</script>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useGuide } from '@/guide'
import { type Box, type Hint, hintKey, placeBubble, type Side } from '@/lib/guide'
import GuidePicture from './GuidePicture.vue'

/** Leuchtender Rahmen, Pfeil und Sprechblase am nächsten Knopf. Liegt einmal über dem Spiel und in jedem Fenster. */
const LOOK_MS = 120
/** So lange darf ein Ziel fehlen, bis die Lektion ohne Pfeil weitergeht. */
const PATIENCE_MS = 1500
const guide = useGuide()
const me = Symbol('layer')
const root = useTemplateRef<HTMLDivElement>('root')
const bubble = useTemplateRef<HTMLElement>('bubble')
const top = computed(() => layers.value.at(-1) === me)

const hint = ref<Hint>()
const box = ref<Box>()
const spot = ref<{ x: number; y: number; side: Side }>()
/** Das Ziel ist da, aber aus dem Bild gescrollt. */
const hidden = ref(false)
/** Wer im Ziel gerade etwas eintippt, braucht den Platz für die Vorschläge. */
const typing = ref(false)
let element: HTMLElement | undefined
let missing = 0
let timer: ReturnType<typeof setInterval> | undefined

const folded = computed(() => !!hint.value && guide.folded.has(hintKey(hint.value)))
const talking = computed(() => !!hint.value && !hint.value.ringOnly && !folded.value && !typing.value)
const button = computed(() => (guide.lesson ? (guide.last ? 'Fertig' : 'Weiter') : 'Verstanden'))

function find(target: string): HTMLElement | undefined {
  const scope = root.value?.closest('dialog') ?? document
  return [...scope.querySelectorAll<HTMLElement>(`[data-guide~="${target}"]`)].find((e) => e.getClientRects().length && !e.closest('[inert]'))
}
/** Was vom Ziel zu sehen ist, wenn es in einem Bereich mit Bildlauf steckt. */
function visible(target: HTMLElement): Box | undefined {
  const r = target.getBoundingClientRect()
  let [x1, y1, x2, y2] = [Math.max(0, r.left), Math.max(0, r.top), Math.min(innerWidth, r.right), Math.min(innerHeight, r.bottom)]
  for (let e = target.parentElement; e && e !== document.body; e = e.parentElement) {
    if (e instanceof HTMLDialogElement || getComputedStyle(e).overflow === 'visible') continue
    const c = e.getBoundingClientRect()
    ;[x1, y1, x2, y2] = [Math.max(x1, c.left), Math.max(y1, c.top), Math.min(x2, c.right), Math.min(y2, c.bottom)]
  }
  return x2 - x1 > 6 && y2 - y1 > 6 ? { x: x1, y: y1, width: x2 - x1, height: y2 - y1 } : undefined
}
function reveal(target: HTMLElement) {
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches
  target.scrollIntoView({ block: target.offsetHeight > innerHeight / 2 ? 'start' : 'center', inline: 'nearest', behavior: calm ? 'auto' : 'smooth' })
}

function clear() {
  hint.value = box.value = spot.value = element = undefined
  hidden.value = false
}
function look() {
  if (!top.value || document.hidden || !root.value) return
  let found: { hint: Hint; element: HTMLElement } | undefined
  for (const candidate of guide.hints) {
    const target = find(candidate.target)
    // Was gerade gesperrt ist, kann man nur erklären, nicht drücken.
    if (target && (candidate.info || !target.matches(':disabled'))) {
      found = { hint: candidate, element: target }
      break
    }
  }
  if (!found) {
    missing ||= Date.now()
    const first = guide.lesson ? guide.hints[0] : undefined
    if (!first || Date.now() - missing < PATIENCE_MS) return first ? undefined : clear()
    element = box.value = undefined
    hidden.value = false
    hint.value = { ...first, info: true }
  } else {
    missing = 0
    const fresh = element !== found.element || !hint.value || hintKey(hint.value) !== hintKey(found.hint)
    element = found.element
    hint.value = found.hint
    const seen = visible(element)
    const cut = seen && (seen.width < Math.min(element.offsetWidth, innerWidth / 2) - 2 || seen.height < Math.min(element.offsetHeight, innerHeight / 2) - 2)
    if (fresh && (!seen || cut)) reveal(element)
    hidden.value = !seen
    box.value = seen && { x: seen.x - 5, y: seen.y - 5, width: seen.width + 10, height: seen.height + 10 }
  }
  const active = document.activeElement
  typing.value = active instanceof HTMLInputElement && active.value !== '' && !!element?.contains(active)
  void nextTick(settle)
}
function settle() {
  const size = bubble.value && { width: bubble.value.offsetWidth, height: bubble.value.offsetHeight }
  if (!size) return
  const view = { width: innerWidth, height: innerHeight }
  spot.value = box.value ? placeBubble(box.value, size, view)
    : { x: (view.width - size.width) / 2, y: view.height - size.height - 16, side: 'inside' }
}

let frame = 0
function moved() {
  cancelAnimationFrame(frame)
  frame = requestAnimationFrame(look)
}
watch([() => guide.hints, top], () => {
  if (!top.value || !guide.hints.length) clear()
  void nextTick(look)
})
onMounted(() => {
  layers.value.push(me)
  timer = setInterval(look, LOOK_MS)
  addEventListener('scroll', moved, { capture: true, passive: true })
  addEventListener('resize', moved)
})
onBeforeUnmount(() => {
  layers.value = layers.value.filter((l) => l !== me)
  clearInterval(timer)
  cancelAnimationFrame(frame)
  removeEventListener('scroll', moved, { capture: true })
  removeEventListener('resize', moved)
})

const px = (n: number) => `${Math.round(n)}px`
const ring = computed(() => box.value && { left: px(box.value.x), top: px(box.value.y), width: px(box.value.width), height: px(box.value.height) })
const TURN: Record<Side, number> = { above: 0, below: 180, left: 270, right: 90, inside: 0 }
/** Der Pfeil steht zwischen Sprechblase und Ziel, bei zugeklappter Blase über dem Ziel. */
const arrow = computed(() => {
  const b = box.value
  if (!b) return undefined
  const side = talking.value ? spot.value?.side : b.y > 50 ? 'above' : 'below'
  if (!side || side === 'inside' || (hint.value?.ringOnly)) return undefined
  const x = side === 'left' ? b.x - 22 : side === 'right' ? b.x + b.width + 22 : b.x + b.width / 2
  const y = side === 'above' ? b.y - 22 : side === 'below' ? b.y + b.height + 22 : b.y + b.height / 2
  return { left: px(x - 18), top: px(y - 20), transform: `rotate(${TURN[side]}deg)` }
})
</script>

<template>
  <div ref="root" class="guide-layer">
    <template v-if="top && hint">
      <div v-if="ring" class="ring" :class="{ dim: hint.info && talking }" :style="ring" />
      <div v-if="arrow" class="arrow" :style="arrow" aria-hidden="true">
        <svg viewBox="0 0 36 40" width="36" height="40"><path d="M18 38 3 20h9V2h12v18h9z" /></svg>
      </div>
      <aside v-if="talking" ref="bubble" class="bubble" :class="{ ready: spot }" :style="spot && { left: px(spot.x), top: px(spot.y) }" aria-label="Einführung">
        <button class="fold" :aria-label="guide.lesson ? 'Lektion beenden' : 'Hinweis zuklappen'" @click="guide.lesson ? guide.finish() : guide.fold(hint)">×</button>
        <GuidePicture v-if="hint.picture" :name="hint.picture" class="scene" />
        <div role="status">
          <strong>{{ hint.title }}</strong>
          <p>{{ hint.text }}</p>
        </div>
        <footer v-if="hint.info || hidden || guide.lesson">
          <span v-if="guide.lesson" class="count">Schritt {{ guide.index + 1 }} von {{ guide.lesson.steps.length }}</span>
          <button v-if="hidden && element" class="btn btn-small" @click="reveal(element)">Zeigen</button>
          <button v-if="hint.info" class="btn btn-small go" @click="guide.advance(hint)">{{ button }}</button>
        </footer>
      </aside>
    </template>
  </div>
</template>

<style scoped>
.guide-layer { display: contents; }
.ring, .arrow, .bubble { position: fixed; z-index: 1900; }
.ring { border: 3px solid var(--guide); border-radius: var(--radius); pointer-events: none; animation: glow 1.3s ease-in-out infinite; }
.ring.dim { box-shadow: 0 0 0 200vmax rgb(0 0 0 / 55%); animation: edge 1.3s ease-in-out infinite; }
.arrow { pointer-events: none; }
.arrow svg { display: block; animation: bob 0.7s ease-in-out infinite alternate; filter: drop-shadow(0 2px 4px rgb(0 0 0 / 70%)); }
.arrow path { fill: var(--guide); stroke: #000; stroke-width: 1.5; stroke-linejoin: round; }
.bubble { display: grid; gap: 8px; width: min(330px, calc(100vw - 20px)); max-height: calc(100vh - 20px); overflow: auto; padding: 14px; visibility: hidden; border-radius: var(--radius); background: #fff; color: #1a1a1a; font-size: 15px; box-shadow: 0 8px 30px rgb(0 0 0 / 65%); }
.bubble.ready { visibility: visible; }
.bubble strong { display: block; margin-bottom: 3px; padding-right: 26px; font-size: 16px; color: #000; }
.scene { order: -1; }
.fold { position: absolute; z-index: 1; right: 6px; top: 6px; width: 30px; height: 30px; border: 0; border-radius: 50%; background: #e9e9e9; color: #111; font-size: 18px; line-height: 1; }
footer { display: flex; align-items: center; justify-content: flex-end; gap: 8px; }
.count { margin-right: auto; color: #555; font-size: 12px; }
.go { min-height: 32px; padding-inline: 16px; background: var(--guide); border-color: #a87c00; color: #111; font-weight: 700; }
.go:hover { background: #ffd978; }
@keyframes glow { 0% { box-shadow: 0 0 0 0 rgb(255 197 49 / 80%); } 80%, 100% { box-shadow: 0 0 0 14px rgb(255 197 49 / 0%); } }
@keyframes edge { 50% { border-color: #fff2c9; } }
@keyframes bob { to { transform: translateY(-8px); } }
@media (prefers-reduced-motion: reduce) { .ring, .ring.dim, .arrow svg { animation: none; } .ring:not(.dim) { box-shadow: 0 0 0 3px rgb(255 197 49 / 60%); } }
@media (max-width: 600px) { .bubble { padding: 12px; font-size: 13px; } .scene { max-width: 230px; justify-self: center; } }
@media (max-height: 620px) { .scene { display: none; } }
</style>
