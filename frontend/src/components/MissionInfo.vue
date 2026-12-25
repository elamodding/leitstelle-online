<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { PROTOCOL_FIELDS } from '@/lib/call'
import { formatDateTime, formatFactor, formatNumber } from '@/lib/format'
import type { Mission } from '@/lib/types'
import CallTranscript from './CallTranscript.vue'
import UiIcon from './UiIcon.vue'

/** `shareable`: Der Einsatz gehört dem Spieler und lässt sich noch freigeben. */
const props = defineProps<{ mission: Mission; full: boolean; shareable: boolean }>()
const emit = defineEmits<{ refresh: []; toggleFull: []; share: [] }>()
const game = useGame()
const open = ref(true)
const notes = computed(() => PROTOCOL_FIELDS.map((f) => ({ ...f, text: props.mission.protocol[f.key] })).filter((n) => n.text))

const pumping = computed(() => props.mission.requirements.some((r) => r.label.includes('Pumpenleistung')))

/** Anforderungen je Kategorie, jeweils mit dem Stand vor Ort und einschließlich Anfahrt. */
const groups = computed(() => {
  const result = new Map<string, { label: string; required: number; present: number; coming: number }[]>()
  props.mission.requirements.forEach((r, i) => {
    const list = result.get(r.category) ?? []
    list.push({ ...r, coming: props.mission.withEnroute[i]?.present ?? 0 })
    result.set(r.category, list)
  })
  return result
})
</script>

<template>
  <section class="info" :class="`org-${mission.org}`">
    <header>
      <h3>{{ game.simple ? 'Was ist los?' : mission.keyword }}</h3>
      <div v-if="!game.simple" class="tools">
        <button class="btn btn-small" :disabled="!shareable" aria-label="Für den Verbund freigeben" title="Für den Verbund freigeben" @click="emit('share')"><UiIcon name="share" /></button>
        <button class="btn btn-small" :aria-expanded="open" :aria-label="open ? 'Einklappen' : 'Ausklappen'" :title="open ? 'Einklappen' : 'Ausklappen'" @click="open = !open"><UiIcon :name="open ? 'up' : 'down'" /></button>
        <button class="btn btn-small" aria-label="Fahrzeiten aktualisieren" title="Fahrzeiten aktualisieren" @click="emit('refresh')"><UiIcon name="refresh" /></button>
        <button class="btn btn-small" :aria-pressed="full" aria-label="Vollbild" title="Vollbild" @click="emit('toggleFull')"><UiIcon name="fullscreen" /></button>
      </div>
    </header>
    <template v-if="open">
      <template v-if="mission.call">
        <p>Deine Einstufung nach dem Notruf. Was wirklich los ist, zeigt sich, sobald das erste Fahrzeug eintrifft.</p>
        <details><summary>Gespräch nachlesen</summary><CallTranscript :call="mission.call" /></details>
      </template>
      <p v-else>{{ mission.description }}</p>
      <details v-if="notes.length">
        <summary>Einsatzprotokoll</summary>
        <dl class="protocol"><template v-for="note in notes" :key="note.key"><dt>{{ note.label }}</dt><dd>{{ note.text }}</dd></template></dl>
      </details>
      <div class="groups">
        <div v-for="[category, items] in groups" :key="category">
          <h4>{{ category }}</h4>
          <ul>
            <li v-for="item in items" :key="item.label" :class="{ done: item.present >= item.required }">
              {{ formatNumber(item.required) }} {{ item.label }}
              <small>{{ formatNumber(item.present) }} vor Ort, {{ formatNumber(item.coming) }} mit Anfahrt</small>
            </li>
          </ul>
        </div>
      </div>
      <p v-if="pumping" class="split">Mehr Pumpenleistung vor Ort pumpt schneller ab, höchstens {{ formatFactor(game.limits.pumpMaxFactor) }}-mal so schnell.</p>
      <p class="reward">~{{ formatNumber(mission.credits) }} Credits</p>
      <p v-if="mission.global" class="split">Globale Großschadenslage: Alle Spieler arbeiten hier gemeinsam. Wer Fahrzeuge schickt, bekommt seinen Anteil der Credits.<template v-if="mission.expiresAt"> Sie endet spätestens {{ formatDateTime(mission.expiresAt) }}.</template></p>
      <p v-else-if="mission.major" class="split">Die Vergütung teilen sich alle Beteiligten nach eingesetzten Fahrzeugen.</p>
      <p v-else-if="mission.allianceId" class="split">{{ Math.round(game.limits.ownerShare * 100) }} % gehen an {{ mission.ownerName }}, der Rest an alle Beteiligten nach eingesetzten Fahrzeugen.</p>
    </template>
  </section>
</template>

<style scoped>
.info { overflow: hidden; margin-top: 12px; padding: 8px 12px; border-radius: var(--radius); background: var(--surface-2); color: var(--text); }
/* Der Kopf trägt die Farbe der Organisation. */
header { display: flex; align-items: center; gap: 8px; margin: -8px -12px 8px; padding: 6px 12px; background: color-mix(in srgb, var(--org) 70%, #000); color: #fff; }
h3 { font-size: 18px; min-width: 0; overflow-wrap: anywhere; }
h4 { margin: 6px 0 0; }
.tools { display: flex; gap: 4px; margin-left: auto; }
.groups { display: flex; flex-wrap: wrap; gap: 0 28px; }
ul { margin: 2px 0; padding-left: 18px; }
small { display: block; opacity: 0.8; }
.done { list-style: '✓ '; }
.split { margin-top: 6px; opacity: 0.85; }
details { margin: 6px 0; }
summary { cursor: pointer; }
.protocol { display: grid; grid-template-columns: max-content 1fr; gap: 3px 12px; }
.protocol dt { opacity: 0.8; }
.protocol dd { margin: 0; overflow-wrap: anywhere; }
details dl { margin-top: 6px; }
.reward { display: inline-block; margin-top: 6px; padding: 2px 8px; border-radius: var(--radius); background: rgb(0 0 0 / 40%); color: #8ce99a; font-weight: 600; }
</style>
