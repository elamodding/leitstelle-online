<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { formatDuration } from '@/lib/format'
import { isUnfinished } from '@/lib/construction'
import { REFIT_NAMES, refittable } from '@/lib/refit'
import type { Building, BuildingType, RefitKind, Vehicle } from '@/lib/types'
import FmsBadge from './FmsBadge.vue'

/** Werkstatt eines Feuerwehrtechnischen Zentrums: alle Fahrzeuge, die sich umrüsten lassen. */
const props = defineProps<{ building: Building; type: BuildingType }>()
const game = useGame()
const placesOf = (b: Building, t?: BuildingType) => (isUnfinished(b) ? 0 : t?.extensions.filter((e) => b.extensions.includes(e.key)).reduce((sum, e) => sum + (e.refitPlaces ?? 0), 0) ?? 0)
const here = computed(() => placesOf(props.building, props.type))
const places = computed(() => [...game.buildings.values()].filter((b) => b.userId === game.me?.id && !b.allianceId)
  .reduce((sum, b) => sum + placesOf(b, game.buildingType.get(b.typeId)), 0))
const own = computed(() => [...game.vehicles.values()].filter((v) => v.userId === game.me?.id && refittable(game.vehicleType.get(v.typeId))))
const busy = computed(() => own.value.filter((v) => v.refitUntil).sort((a, b) => a.refitUntil!.localeCompare(b.refitUntil!)))
const groups = computed(() => {
  const result = new Map<number, Vehicle[]>()
  own.value.filter((v) => !v.refitUntil).forEach((v) => result.set(v.buildingId, [...(result.get(v.buildingId) ?? []), v]))
  return [...result].map(([id, list]) => ({ id, name: game.buildings.get(id)?.name ?? 'Wache', list: list.sort((a, b) => a.callsign.localeCompare(b.callsign, 'de', { numeric: true })) }))
    .sort((a, b) => a.name.localeCompare(b.name, 'de'))
})
const done = (v: Vehicle) => (Object.keys(v.refits ?? {}) as RefitKind[]).map((k) => `${REFIT_NAMES[k]} ${v.refits![k]}`).join(', ')
const open = (id: number) => (game.dialog = { kind: 'vehicle', id, from: props.building.id })
</script>

<template>
  <section>
    <h3>Fahrzeugwerkstatt <span v-if="here" class="muted">{{ busy.length }} von {{ places }} {{ places === 1 ? 'Arbeitsplatz' : 'Arbeitsplätzen' }} belegt</span></h3>
    <p v-if="!here" class="muted">Baue unter „Ausbau“ die Fahrzeugwerkstatt. Dann rüstest du hier alle deine Feuerwehrfahrzeuge um: mehr Löschwasser, stärkere Pumpe, größere Ladefläche oder mehr Tempo.</p>
    <template v-else>
      <ul v-if="busy.length">
        <li v-for="v in busy" :key="v.id"><FmsBadge :status="game.statusOf(v)" /> <span>{{ v.callsign }} <span class="muted">noch {{ formatDuration(Math.max(0, (Date.parse(v.refitUntil!) - game.now) / 1000)) }}</span></span>
          <button class="btn btn-small" :aria-label="`${v.callsign}: Umrüstung ansehen`" @click="open(v.id)">Ansehen</button></li>
      </ul>
      <p v-if="!own.length" class="muted">Du hast noch kein Feuerwehrfahrzeug.</p>
      <details v-for="g in groups" :key="g.id">
        <summary>{{ g.name }} <span class="muted">{{ g.list.length }} {{ g.list.length === 1 ? 'Fahrzeug' : 'Fahrzeuge' }}</span></summary>
        <ul>
          <li v-for="v in g.list" :key="v.id"><FmsBadge :status="game.statusOf(v)" /> <span>{{ v.callsign }} <span class="muted">{{ game.vehicleType.get(v.typeId)?.shortName }}<template v-if="done(v)"> · {{ done(v) }}</template></span></span>
            <button class="btn btn-small" :aria-label="`${v.callsign} umrüsten`" @click="open(v.id)">Umrüsten</button></li>
        </ul>
      </details>
    </template>
  </section>
</template>

<style scoped>
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
ul { margin: 0 0 6px; padding: 0; list-style: none; }
li { display: grid; grid-template-columns: auto 1fr auto; align-items: center; gap: 10px; padding: 5px 0; }
li + li { border-top: 1px solid var(--line); }
summary { padding: 6px 0; cursor: pointer; }
</style>
