<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { PROTOCOL_FIELDS } from '@/lib/call'
import { formatDateTime, formatFactor, formatNumber } from '@/lib/format'
import { isLed } from '@/lib/staff'
import type { Mission } from '@/lib/types'
import CallTranscript from './CallTranscript.vue'
import UiIcon from './UiIcon.vue'

/** `shareable`: Der Einsatz gehört dem Spieler und lässt sich noch freigeben. */
const props = defineProps<{ mission: Mission; full: boolean; shareable: boolean }>()
const emit = defineEmits<{ refresh: []; toggleFull: []; share: [] }>()
const game = useGame()
const open = ref(true)
const notes = computed(() => PROTOCOL_FIELDS.map((f) => ({ ...f, text: props.mission.protocol[f.key] })).filter((n) => n.text))

/** Zugführer: ab so vielen Fahrzeugen vor Ort gibt es dafür mehr Credits. */
const onSite = computed(() => game.vehiclesAt(props.mission).filter((v) => v.status === 4 || v.status === 5))
const led = computed(() => onSite.value.length >= game.limits.leaderVehicles && onSite.value.some((v) => isLed(v, game.vehicleType.get(v.typeId))))
const large = computed(() => !props.mission.global && game.limits.leaderBonus > 0 && props.mission.vehiclesOnSite + props.mission.vehiclesEnroute >= game.limits.leaderVehicles)
const pumping = computed(() => props.mission.requirements.some((r) => r.label.includes('Pumpenleistung')))
</script>

<template>
  <section class="info">
    <header>
      <h3>{{ game.simple ? 'Was ist los?' : 'Lage' }}</h3>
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
      <p v-if="pumping" class="split">Mehr Pumpenleistung vor Ort pumpt schneller ab, höchstens {{ formatFactor(game.limits.pumpMaxFactor) }}-mal so schnell.</p>
      <p class="reward">~{{ formatNumber(mission.credits) }} Credits</p>
      <p v-if="large && led" class="split">Ein Zugführer führt vom Einsatzleitwagen aus. Dafür gibt es {{ Math.round(game.limits.leaderBonus * 100) }} % mehr Credits.</p>
      <p v-else-if="large" class="split">Steht hier am Ende ein Einsatzleitwagen der Feuerwehr mit Zugführer, gibt es {{ Math.round(game.limits.leaderBonus * 100) }} % mehr Credits, ab {{ game.limits.leaderVehicles }} Fahrzeugen vor Ort.</p>
      <p v-if="mission.global" class="split">Globale Großschadenslage: Alle Spieler arbeiten hier gemeinsam. Wer Fahrzeuge schickt, bekommt seinen Anteil der Credits.<template v-if="mission.expiresAt"> Sie endet spätestens {{ formatDateTime(mission.expiresAt) }}.</template></p>
      <p v-else-if="mission.major" class="split">Die Vergütung teilen sich alle Beteiligten nach eingesetzten Fahrzeugen.</p>
      <p v-else-if="mission.allianceId" class="split">{{ Math.round(game.limits.ownerShare * 100) }} % gehen an {{ mission.ownerName }}, der Rest an alle Beteiligten nach eingesetzten Fahrzeugen.</p>
    </template>
  </section>
</template>

<style scoped>
header { display: flex; align-items: center; gap: 8px; min-height: 30px; margin-bottom: 6px; }
h3 { font-size: 20px; }
.tools { display: flex; gap: 4px; margin-left: auto; }
.split { margin-top: 6px; opacity: 0.85; }
details { margin: 6px 0; }
summary { cursor: pointer; }
.protocol { display: grid; grid-template-columns: max-content 1fr; gap: 3px 12px; }
.protocol dt { opacity: 0.8; }
.protocol dd { margin: 0; overflow-wrap: anywhere; }
details dl { margin-top: 6px; }
.reward { margin-top: 8px; color: #8ce99a; font: 700 22px/1.2 var(--font-head); font-variant-numeric: tabular-nums; }
</style>
