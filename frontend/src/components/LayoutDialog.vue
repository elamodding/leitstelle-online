<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { useLayout } from '@/layout'
import { arrange, move, normalize, type Place, PRESETS, WINDOWS, ZONES, zoneOf } from '@/lib/layout'
import type { WindowKey } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import UiIcon from './UiIcon.vue'

/** Alle Fenster ohne Ziehen anordnen, auch mit der Tastatur. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const store = useLayout()
const label = (key: WindowKey) => WINDOWS.find((w) => w.key === key)!.label

/** Verkleinerte Zeichnung der fertigen Anordnung. */
const SKETCH = { width: 1240, height: 640 }
const sketches = PRESETS.map((preset) => ({ ...preset, ...arrange(preset.layout, SKETCH.width, SKETCH.height) }))
const active = computed(() => PRESETS.find((p) => JSON.stringify(normalize({ ...p.layout, menu: store.layout.menu })) === JSON.stringify(store.layout))?.key)

const rows = computed(() => WINDOWS.map(({ key }) => {
  const zone = zoneOf(store.layout, key)
  const slots = zone && zone !== 'floating' ? store.layout[zone] : []
  const index = slots.findIndex((s) => s.key === key)
  return { key, zone, index, count: slots.length }
}))
function place(key: WindowKey, event: Event) {
  const zone = (event.target as HTMLSelectElement).value as Place | ''
  if (zone === 'floating') store.release(key)
  else store.change(move(store.layout, key, zone || undefined))
}
function shift(key: WindowKey, zone: Place | undefined, index: number) {
  if (zone && zone !== 'floating') store.change(move(store.layout, key, zone, index))
}
</script>

<template>
  <BaseDialog title="Fenster anordnen" @close="emit('close')">
    <div class="content">
      <p>Ziehe ein Fenster an seiner Titelzeile dorthin, wo du es haben willst. Über der Karte bleibt es frei liegen, am linken, rechten oder unteren Rand rastet es ein. Freie Fenster ziehst du an jeder Kante größer oder kleiner. Deine Anordnung wird im Konto gespeichert.</p>
      <section>
        <h3>Vorlagen</h3>
        <div class="presets">
          <button v-for="s in sketches" :key="s.key" :aria-pressed="active === s.key" @click="store.change(normalize({ ...s.layout, menu: store.layout.menu }))">
            <svg :viewBox="`0 0 ${SKETCH.width} ${SKETCH.height}`" aria-hidden="true">
              <rect class="map" v-bind="s.map" rx="20" />
              <template v-for="(rect, key) in s.windows" :key="key">
                <rect v-bind="rect" rx="20" />
                <text :x="rect!.x + 22" :y="rect!.y + (rect!.height < 60 ? 35 : 60)" :class="{ small: rect!.height < 60 }">{{ label(key) }}</text>
              </template>
            </svg>
            <strong>{{ s.label }}</strong>
            <span class="muted">{{ s.text }}</span>
          </button>
        </div>
      </section>
      <section>
        <h3>Einzelne Fenster</h3>
        <ul>
          <li v-for="r in rows" :key="r.key">
            <strong>{{ label(r.key) }}</strong>
            <select class="input" :value="r.zone ?? ''" :aria-label="`Platz für ${label(r.key)}`" @change="place(r.key, $event)">
              <option v-for="z in ZONES" :key="z.key" :value="z.key">{{ z.label }}</option>
              <option value="floating">Frei beweglich</option>
              <option value="">Ausgeblendet</option>
            </select>
            <button class="btn" :disabled="r.index <= 0" :aria-label="`${label(r.key)} weiter nach vorn`" title="Weiter nach vorn" @click="shift(r.key, r.zone, r.index - 1)"><UiIcon :name="r.zone === 'bottom' ? 'left' : 'up'" /></button>
            <button class="btn" :disabled="r.index < 0 || r.index === r.count - 1" :aria-label="`${label(r.key)} weiter nach hinten`" title="Weiter nach hinten" @click="shift(r.key, r.zone, r.index + 1)"><UiIcon :name="r.zone === 'bottom' ? 'right' : 'down'" /></button>
          </li>
          <li>
            <strong>Hauptmenü</strong>
            <select class="input" :value="store.layout.menu" aria-label="Seite des Hauptmenüs" @change="store.change({ ...store.layout, menu: ($event.target as HTMLSelectElement).value === 'right' ? 'right' : 'left' })">
              <option value="left">Links</option>
              <option value="right">Rechts</option>
            </select>
          </li>
        </ul>
      </section>
      <p v-if="game.simple" class="muted">In der einfachen Ansicht erscheint der Funk mit der ersten Meldung und der Chat, sobald du in einem Verbund bist. Die volle Ansicht schaltest du in den Einstellungen ein.</p>
      <p v-if="store.guided" class="muted">Während der Einführung bleiben Einsätze, Wachen und Funk offen und an ihrem Platz, damit die Hinweise passen.</p>
    </div>
  </BaseDialog>
</template>

<style scoped>
.content { display: grid; gap: 20px; padding: 18px; }
section { display: grid; gap: 10px; }
.presets { display: grid; grid-template-columns: repeat(auto-fit, minmax(230px, 1fr)); gap: 10px; }
.presets button { display: grid; gap: 4px; align-content: start; padding: 10px; background: var(--surface-2); border: 2px solid var(--line); border-radius: var(--radius); text-align: left; transition: border-color var(--quick); }
.presets button:hover { border-color: var(--border); }
.presets button[aria-pressed='true'] { border-color: var(--accent); }
.presets strong { color: #fff; }
.presets .muted { font-size: 12px; }
svg { width: 100%; }
rect { fill: var(--surface-3); stroke: var(--border); stroke-width: 6; }
.map { fill: #3f5f56; }
text { fill: var(--text); font-size: 46px; }
.small { font-size: 34px; }
ul { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: 1fr 160px auto auto; align-items: center; gap: 8px; }
</style>
