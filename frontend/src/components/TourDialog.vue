<script setup lang="ts">
import { computed, ref, useTemplateRef } from 'vue'
import { useGame } from '@/game'
import { useGuide } from '@/guide'
import type { LessonKey } from '@/lib/guide'
import { tourChapters, type TourAction } from '@/lib/tour'
import BaseDialog from './BaseDialog.vue'
import GuidePicture from './GuidePicture.vue'

/** Lektionen mit Bildern, nach dem ersten Einsatz und jederzeit unter „Hilfe“. */
defineProps<{ finished?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const guide = useGuide()
const station = computed(() => [...game.buildings.values()].find((b) => !b.allianceId && b.slots > 0))
const chapters = computed(() => tourChapters(station.value && game.buildingType.get(station.value.typeId)?.org))
const index = ref(0)
const chapter = computed(() => chapters.value[index.value]!)
const last = computed(() => index.value === chapters.value.length - 1)
const page = useTemplateRef<HTMLElement>('page')

function go(to: number) {
  index.value = to
  page.value?.scrollIntoView({ block: 'nearest' })
}
/** Ohne eigene Wache gibt es dort noch nichts zu zeigen. */
const possible = (action: TourAction) => action !== 'station' || !!station.value

/** Schließt das Fenster und führt mit Rahmen und Pfeil durch das Spiel. */
function show(key: LessonKey) {
  emit('close')
  guide.start(key)
}
function open(action: TourAction) {
  emit('close')
  const id = station.value?.id ?? 0
  game.dialog = action === 'station' ? { kind: 'building', id } : { kind: action }
}
</script>

<template>
  <BaseDialog title="Lektionen" @close="emit('close')">
    <p v-if="finished && index === 0" class="done" role="status">Glückwunsch, dein erster Einsatz ist geschafft! Die Credits sind schon auf deinem Konto. Als Nächstes lernst du, wie deine Wache wächst.</p>
    <div class="tour">
      <nav aria-label="Kapitel">
        <button v-for="(c, i) in chapters" :key="c.key" :aria-current="i === index ? 'step' : undefined" @click="go(i)">{{ c.title }}<span v-if="c.lesson && guide.learned(c.lesson)" class="learned" aria-label="erledigt">✓</span></button>
      </nav>
      <section ref="page" :aria-label="chapter.title">
        <GuidePicture :key="chapter.key" :name="chapter.picture" />
        <h3>{{ chapter.title }}</h3>
        <p class="lead" aria-live="polite">{{ chapter.text }}</p>
        <ul><li v-for="point in chapter.points" :key="point">{{ point }}</li></ul>
        <p class="buttons">
        <button v-if="chapter.lesson && station" class="btn btn-primary glow" @click="show(chapter.lesson)">Zeig es mir im Spiel</button>
        <button v-if="chapter.action && possible(chapter.action.open)" class="btn" @click="open(chapter.action.open)">{{ chapter.action.label }}</button>
        </p>
      </section>
    </div>
    <template #footer>
      <span class="muted count">{{ index + 1 }} von {{ chapters.length }}</span>
      <button class="btn" :disabled="index === 0" @click="go(index - 1)">Zurück</button>
      <button v-if="!last" class="btn" @click="go(index + 1)">Weiter</button>
      <button v-else class="btn" @click="emit('close')">Los geht’s</button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.done { padding: 12px 16px; background: #1d4d29; color: #fff; font-weight: 600; }
.tour { display: grid; grid-template-columns: 200px 1fr; min-height: 390px; }
nav { display: grid; align-content: start; padding: 8px 0; background: var(--surface-2); border-right: 1px solid var(--line); }
nav button { padding: 7px 14px; background: none; border: 0; border-left: 3px solid transparent; color: var(--text-muted); text-align: left; }
nav button:hover { color: #fff; }
nav button[aria-current] { border-color: var(--brand-red); background: var(--surface-3); color: #fff; font-weight: 600; }
section { display: grid; align-content: start; justify-items: start; gap: 12px; padding: 22px 24px; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.learned { float: right; color: #69db7c; }
h3 { font-size: 21px; }
.lead { font-size: 15px; }
ul { display: grid; gap: 9px; margin: 0; padding-left: 18px; font-size: 14px; }
li::marker { color: var(--brand-red); }
.count { margin-right: auto; align-self: center; }
@media (max-width: 600px) { .tour { grid-template-columns: 1fr; min-height: 0; } nav { display: none; } }
</style>
