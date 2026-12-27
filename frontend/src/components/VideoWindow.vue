<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useGame } from '@/game'
import { allowYoutube, fit, hideVideo, TEAM, videoPlace, YOUTUBE_BARS, youtubeAllowed, youtubeShape, type Shape, type VideoPlace } from '@/lib/videoWindow'
import UiIcon from './UiIcon.vue'

/** Ein Video in Endlosschleife, frei verschiebbar über allem außer den Dialogen. */
const game = useGame()
const video = useTemplateRef<HTMLVideoElement>('video')
const screen = ref({ width: innerWidth, height: innerHeight })
const source = computed(() => videoPlace.value.source)
const youtube = computed(() => (source.value.kind === 'YOUTUBE' ? source.value : undefined))
const address = computed(() => (source.value.kind === 'FILE' ? `/api/v1/my-videos/files/${source.value.id}` : `/api/v1/videos/${game.world.video}`))
/** Eigene Dateien behalten ihr Seitenverhältnis, das steht erst nach dem Laden fest. */
const natural = ref<number>()
const shape = computed<Shape>(() => {
  if (youtube.value) return youtubeShape(youtube.value.portrait)
  return source.value.kind === 'FILE' && natural.value ? { ...TEAM, ratio: natural.value } : TEAM
})
function loaded() {
  const { videoWidth, videoHeight } = video.value ?? {}
  if (videoWidth && videoHeight) natural.value = videoHeight / videoWidth
}
const broken = ref(false)
watch(address, () => (broken.value = false))

const player = computed(() => youtube.value && `https://www.youtube-nocookie.com/embed/${youtube.value.id}?${new URLSearchParams({ loop: '1', playlist: youtube.value.id, playsinline: '1', hl: 'de' })}`)

/** Auf dem gespeicherten Platz, nur in einem kleineren Fenster vorübergehend näher am Rand. */
const place = computed(() => fit(videoPlace.value, screen.value, shape.value))
const style = computed(() => ({ left: `${place.value.x}px`, top: `${place.value.y}px`, width: `${place.value.width}px`, height: `${place.value.width * shape.value.ratio + shape.value.bars}px` }))
const moving = ref(false)
/** Der Browser erlaubt den Ton noch nicht, obwohl er eingeschaltet ist. */
const held = ref(false)
const silent = computed(() => videoPlace.value.muted || held.value)

const measure = () => (screen.value = { width: innerWidth, height: innerHeight })
onMounted(() => addEventListener('resize', measure))
onBeforeUnmount(() => removeEventListener('resize', measure))

const change = (by: Partial<VideoPlace>) => (videoPlace.value = fit({ ...place.value, ...by }, screen.value, shape.value))

/** Nach dem Neuladen erlaubt der Browser Ton oft erst nach einem Klick. Dann läuft das Video stumm weiter. */
async function play() {
  const element = video.value
  if (!element) return
  held.value = false
  element.muted = videoPlace.value.muted
  try {
    await element.play()
  } catch {
    if (element.muted) return
    element.muted = true
    held.value = true
    element.play().catch(() => undefined)
  }
}
onMounted(play)
function sound() {
  if (held.value) void play()
  else videoPlace.value = { ...videoPlace.value, muted: !videoPlace.value.muted }
}
watch([() => videoPlace.value.muted, address], play, { flush: 'post' })

function drag(event: PointerEvent, apply: (from: VideoPlace, dx: number, dy: number) => Partial<VideoPlace>) {
  if (event.button !== 0) return
  const handle = event.currentTarget as HTMLElement
  handle.setPointerCapture(event.pointerId)
  const from = place.value
  const at = { x: event.clientX, y: event.clientY }
  moving.value = true
  const onMove = (e: PointerEvent) => change(apply(from, e.clientX - at.x, e.clientY - at.y))
  const end = () => {
    moving.value = false
    handle.removeEventListener('pointermove', onMove)
    handle.removeEventListener('lostpointercapture', end)
  }
  handle.addEventListener('pointermove', onMove)
  handle.addEventListener('lostpointercapture', end)
}
const move = (from: VideoPlace, dx: number, dy: number) => ({ x: from.x + dx, y: from.y + dy })
/** Die Seiten bleiben im Verhältnis, darum zählt die Richtung, in die weiter gezogen wurde. */
function size(from: VideoPlace, dx: number, dy: number) {
  const { ratio, bars } = shape.value
  return { width: Math.min(from.width + (Math.abs(dx) > Math.abs(dy / ratio) ? dx : dy / ratio), screen.value.width - from.x, (screen.value.height - from.y - bars) / ratio) }
}
const STEP = 20
function byKey(event: KeyboardEvent, apply: typeof move | typeof size) {
  const by = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[event.key]
  if (!by) return
  event.preventDefault()
  change(apply(place.value, by[0]! * STEP, by[1]! * STEP))
}
</script>

<template>
  <aside v-if="youtube" class="video youtube" :class="{ moving }" :style="style" aria-label="Video von YouTube">
    <header :style="{ height: `${YOUTUBE_BARS.top}px` }">
      <div class="handle" role="button" tabindex="0" aria-label="Video verschieben, durch Ziehen oder mit den Pfeiltasten" @pointerdown.prevent="drag($event, move)" @keydown="byKey($event, move)">{{ youtube.name }}</div>
      <button type="button" aria-label="Video ausblenden" title="Ausblenden" @click="hideVideo"><UiIcon name="close" :size="16" /></button>
    </header>
    <!-- Der Browser muss YouTube nennen, von welcher Seite das Video abgerufen wird, sonst spielt es nicht. -->
    <iframe v-if="youtubeAllowed" :src="player" :title="youtube.name" allow="encrypted-media; picture-in-picture; fullscreen" allowfullscreen referrerpolicy="strict-origin-when-cross-origin" />
    <div v-else class="ask">
      <p>Das Video kommt direkt von YouTube. Dabei erfährt Google unter anderem deine IP-Adresse. Es gelten die <a href="https://policies.google.com/privacy?hl=de" target="_blank" rel="noopener noreferrer">Datenschutzregeln von Google</a>.</p>
      <button type="button" class="btn btn-primary" @click="allowYoutube(true)">Von YouTube laden</button>
    </div>
    <footer :style="{ height: `${YOUTUBE_BARS.bottom}px` }"><i class="corner" role="button" tabindex="0" aria-label="Größe ändern, durch Ziehen oder mit den Pfeiltasten" @pointerdown.prevent="drag($event, size)" @keydown="byKey($event, size)" /></footer>
  </aside>
  <aside v-else class="video" :class="{ moving }" :style="style" aria-label="Video">
    <video ref="video" :src="address" loop playsinline disablepictureinpicture tabindex="-1" @loadedmetadata="loaded" @error="broken = true" />
    <p v-if="broken" class="ask" role="alert">Dieses Video lässt sich hier nicht abspielen. Vielleicht wurde es gelöscht, oder dein Browser kennt das Format nicht.</p>
    <div class="grip" role="button" tabindex="0" aria-label="Video verschieben, durch Ziehen oder mit den Pfeiltasten" @pointerdown.prevent="drag($event, move)" @keydown="byKey($event, move)" />
    <div class="tools" :class="{ stay: broken }">
      <button type="button" :aria-label="silent ? 'Ton einschalten' : 'Ton ausschalten'" :title="silent ? 'Ton einschalten' : 'Ton ausschalten'" @click="sound"><UiIcon :name="silent ? 'mute' : 'sound'" :size="16" /></button>
      <button type="button" aria-label="Video ausblenden" title="Ausblenden, zurück holst du es unter „Einstellungen“" @click="hideVideo"><UiIcon name="close" :size="16" /></button>
    </div>
    <i class="corner" role="button" tabindex="0" aria-label="Größe ändern, durch Ziehen oder mit den Pfeiltasten" @pointerdown.prevent="drag($event, size)" @keydown="byKey($event, size)" />
  </aside>
</template>

<style scoped>
/* Über den schwebenden Fenstern und ihren offenen Menüs. */
.video { position: fixed; z-index: 1210; overflow: hidden; background: #000; border: 1px solid var(--border); border-radius: var(--radius); box-shadow: 0 10px 24px rgb(0 0 0 / 50%); }
.moving { box-shadow: 0 18px 36px rgb(0 0 0 / 70%); }
video { display: block; width: 100%; height: 100%; object-fit: cover; }
.grip { position: absolute; inset: 0; cursor: move; touch-action: none; }
.tools { position: absolute; top: 6px; right: 6px; display: flex; gap: 6px; opacity: 0; transition: opacity var(--quick); }
.video:hover .tools, .video:focus-within .tools, .tools.stay { opacity: 1; }
.tools button { display: grid; place-items: center; width: 30px; height: 30px; padding: 0; background: rgb(0 0 0 / 65%); border: 0; border-radius: var(--radius); color: #fff; }
.tools button:hover { background: var(--brand-red); }
.corner { position: absolute; right: 0; bottom: 0; width: 28px; height: 28px; cursor: nwse-resize; touch-action: none; }
.corner::after { content: ''; position: absolute; right: 6px; bottom: 6px; width: 10px; height: 10px; border: solid #fff; border-width: 0 3px 3px 0; filter: drop-shadow(0 0 2px #000); }
.grip:focus-visible, .corner:focus-visible { outline: 2px solid #fff; outline-offset: -3px; }
.ask { display: grid; place-content: center; gap: 12px; margin: 0; padding: 14px; color: #fff; font-size: 14px; text-align: center; }
.ask p { margin: 0; }
.ask a { color: inherit; }
.ask .btn { justify-self: center; }
p.ask { position: absolute; inset: 0; background: #000; }
/* Der Rand liegt außen, sonst wäre das Bild kleiner, als YouTube erlaubt. */
.youtube { display: flex; flex-direction: column; background: var(--surface-2); border: 0; outline: 1px solid var(--border); }
.youtube > iframe, .youtube > .ask { flex: 1; width: 100%; min-height: 0; border: 0; overflow: auto; background: #000; }
/* Sonst schluckt das fremde Fenster die Bewegung beim Ziehen. */
.moving iframe { pointer-events: none; }
.youtube header { display: flex; flex: none; align-items: center; }
.youtube header button { display: grid; flex: none; place-items: center; width: 34px; height: 100%; padding: 0; background: none; border: 0; color: #fff; }
.youtube header button:hover { background: var(--brand-red); }
.handle { flex: 1; min-width: 0; padding: 0 10px; overflow: hidden; font-size: 14px; font-weight: 600; line-height: 34px; text-overflow: ellipsis; white-space: nowrap; cursor: move; touch-action: none; }
.handle:focus-visible { outline: 2px solid #fff; outline-offset: -3px; }
.youtube footer { position: relative; flex: none; }
.youtube .corner { width: 40px; height: 100%; }
@media (hover: none) { .tools { opacity: 1; } .tools button { width: 36px; height: 36px; } .corner { width: 40px; height: 40px; } }
</style>
