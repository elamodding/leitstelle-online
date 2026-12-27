<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatKm, formatNumber } from '@/lib/format'
import { pictureOf } from '@/lib/graphics'
import { contribution, needRows, suggest } from '@/lib/needs'
import { fitting } from '@/lib/plans'
import type { RequirementStatus, Vehicle } from '@/lib/types'
import { airlineMeters } from '@/lib/vehicles'
import FmsBadge from './FmsBadge.vue'
import VehicleDrawing from './VehicleDrawing.vue'

/** Teilt Fahrzeuge für eine Schicht ein und zeigt, was damit noch fehlt. */
const props = defineProps<{
  title: string
  needs: RequirementStatus[]
  pool: Vehicle[]
  place: { lat: number; lon: number }
  /** Warum ein Fahrzeug hier ungünstig ist. Auswählen lässt es sich trotzdem. */
  note?: (vehicle: Vehicle) => string | undefined
  /** Diese stehen schon woanders in derselben Planung. */
  taken?: readonly number[]
}>()
const chosen = defineModel<number[]>({ required: true })
const game = useGame()
const all = ref(false)
const text = ref('')
const SHOWN = 40

const stationOf = (v: Vehicle) => game.buildings.get(v.buildingId)
const free = computed(() => props.pool.filter((v) => !props.taken?.includes(v.id)))
const suitable = computed(() => fitting(props.needs, free.value, game, props.place, stationOf))
const picked = computed(() => props.pool.filter((v) => chosen.value.includes(v.id)))
const rows = computed(() => needRows({ requirements: props.needs, withEnroute: props.needs }, picked.value, game))
const missing = computed(() => rows.value.filter((r) => r.missing > 0))
const found = computed(() => {
  const query = text.value.trim().toLowerCase()
  const list = all.value || query ? [...suitable.value, ...free.value.filter((v) => !suitable.value.includes(v))] : suitable.value
  const hits = query ? list.filter((v) => `${v.callsign} ${game.typeOf(v)?.shortName} ${stationOf(v)?.name}`.toLowerCase().includes(query)) : list
  // Eingeteilte immer zeigen, auch wenn sie nicht zur Suche passen.
  return [...picked.value, ...hits.filter((v) => !chosen.value.includes(v.id))]
})
const helps = (v: Vehicle) => props.needs.filter((n) => contribution(n, v, game) > 0).map((n) => n.label).join(', ')
const away = (v: Vehicle) => {
  const at = stationOf(v)
  return at ? formatKm(airlineMeters(at, props.place)) : ''
}

function toggle(id: number) {
  chosen.value = chosen.value.includes(id) ? chosen.value.filter((c) => c !== id) : [...chosen.value, id]
}
function choose() {
  // Zuerst, was zu dieser Zeit wirklich frei ist.
  const pool = [...suitable.value].sort((a, b) => Number(!!props.note?.(a)) - Number(!!props.note?.(b)))
  const more = suggest({ requirements: props.needs, withEnroute: props.needs }, picked.value, pool, game)
  chosen.value = [...chosen.value, ...more.map((v) => v.id)]
}
</script>

<template>
  <section class="shift">
    <header>
      <h4>{{ title }}</h4>
      <button type="button" class="btn btn-small" :disabled="!missing.length" @click="choose">Passende auswählen</button>
      <button v-if="chosen.length" type="button" class="btn btn-small btn-quiet" @click="chosen = []">Leeren</button>
    </header>
    <p v-if="rows.length" class="state" role="status">
      <template v-if="missing.length">Es fehlt noch: <b>{{ missing.map((r) => `${formatNumber(r.missing)} ${r.label}`).join(', ') }}</b></template>
      <span v-else class="done">✓ Alles Nötige ist eingeteilt</span>
    </p>
    <ul>
      <li v-for="v in found.slice(0, Math.max(SHOWN, picked.length))" :key="v.id">
        <label :class="{ chosen: chosen.includes(v.id) }">
          <input type="checkbox" :checked="chosen.includes(v.id)" @change="toggle(v.id)" />
          <span class="look"><VehicleDrawing v-if="game.typeOf(v)" :type="game.typeOf(v)!" :max-water="0" :height="34" :picture="pictureOf(game.looks.vehicle(v.userId, v.buildingId, game.typeOf(v)?.key))" /></span>
          <span class="main">
            <span><FmsBadge :status="v.status" /> <b>{{ game.typeOf(v)?.shortName }}</b> {{ v.callsign }}</span>
            <small class="muted">{{ stationOf(v)?.name }}<template v-if="away(v)"> · {{ away(v) }}</template><template v-if="v.reserve"> · Reserve</template></small>
            <small v-if="helps(v)">bringt mit: {{ helps(v) }}</small>
            <small v-if="note?.(v)" class="warn">{{ note(v) }}</small>
          </span>
        </label>
      </li>
    </ul>
    <p v-if="!found.length" class="muted">{{ text ? 'Kein Fahrzeug passt zur Suche.' : 'Keines deiner Fahrzeuge bringt mit, was hier gebraucht wird.' }}</p>
    <p v-else-if="found.length > SHOWN" class="muted">{{ formatNumber(found.length - SHOWN) }} weitere. Mit der Suche findest du sie.</p>
    <div class="tools">
      <input v-model="text" class="input" type="search" placeholder="Funkrufname, Typ oder Wache" :aria-label="`${title}: Fahrzeuge suchen`" />
      <label><input v-model="all" type="checkbox" /> Auch nicht passende zeigen</label>
    </div>
  </section>
</template>

<style scoped>
.shift { display: grid; gap: 8px; align-content: start; min-width: 0; }
header { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
h4 { flex: 1 1 120px; margin: 0; font: 600 18px var(--font-head); }
p { margin: 0; }
.state { padding: 6px 10px; background: var(--surface-2); }
.state b { color: #ff9a9d; }
.done { color: #6fd487; }
ul { display: grid; gap: 3px; max-height: 330px; margin: 0; padding: 0; overflow-y: auto; list-style: none; }
li label { display: grid; grid-template-columns: 20px 74px minmax(0, 1fr); align-items: center; gap: 10px; padding: 6px 10px; background: var(--surface-2); cursor: pointer; }
li label:hover { background: var(--surface-3); }
.chosen { box-shadow: inset 3px 0 0 var(--brand-red); }
li input { width: 18px; height: 18px; margin: 0; }
.main { display: grid; min-width: 0; overflow-wrap: anywhere; }
.warn { color: #ffc46b; }
.tools { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 14px; }
.tools .input { flex: 1 1 180px; width: auto; }
</style>
