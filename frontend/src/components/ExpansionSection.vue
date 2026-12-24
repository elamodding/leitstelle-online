<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { blocked, isUnfinished, PARALLEL_WORKS } from '@/lib/construction'
import { formatNumber, formatSpan } from '@/lib/format'
import { nameList } from '@/lib/shop'
import type { Building, BuildingExtension, BuildingType } from '@/lib/types'

/** Ausbaustufen und Erweiterungen eines Gebäudes. */
const props = defineProps<{ building: Building; type: BuildingType; editable: boolean }>()
const game = useGame()
const busy = ref(false)
const funds = computed(() => (props.building.allianceId ? game.alliance?.treasury : game.me?.credits) ?? 0)
const waiting = computed(() => isUnfinished(props.building) || props.building.constructions.length >= PARALLEL_WORKS)
const levels = computed(() => props.type.capacity.levels)
const next = computed(() => props.building.level + 1)
const raising = computed(() => props.building.constructions.some((c) => c.kind === 'LEVEL'))
const inProgress = (extension: BuildingExtension) => props.building.constructions.some((c) => c.key === extension.key)
const names = (keys: string[], limit = 4) => nameList(keys, [...game.vehicleTypes, ...game.equipmentTypes], limit)
const benefit = (e: BuildingExtension) => [
  e.slots && `+${e.slots} ${e.slots === 1 ? 'Stellplatz' : 'Stellplätze'}`, e.beds && `+${e.beds} Betten`, e.cells && `+${e.cells} Zellen`,
  e.personnel && `+${e.personnel} Personal`, e.classrooms && `+${e.classrooms} Lehrsaal`, e.departments.join(', '),
  e.storage && `+${e.storage} Lagerplätze`,
  e.bays.length && `Eigene Plätze: ${e.bays.map((b) => `${b.count}× ${names(b.types)}`).join(', ')}`,
  e.unlocks.length && `Schaltet frei: ${names(e.unlocks, 40)}`,
  e.countsAs && `Bringt Einsätze wie eine ${game.buildingTypes.find((t) => t.key === e.countsAs)?.name}`,
  e.specialization && 'Die Wache bekommt auf Wunsch nur noch diese Einsätze',
  e.bonus && `+${e.bonus} % Vergütung für ihre Patienten`,
].filter(Boolean).join('. ')

async function run(action: () => Promise<Building>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
const reason = (e: BuildingExtension) => blocked(e, props.building, props.type, game.buildings.values())
/** Premiumwährung gehört dem Spieler, nicht dem Verbund. */
const premium = (e: BuildingExtension) => (!props.building.allianceId && game.has('premium') ? e.premium : 0)
const extend = (e: BuildingExtension, withPremium = false) =>
  run(() => (props.building.allianceId ? api.extendAllianceBuilding(props.building.id, e.key) : api.extendBuilding(props.building.id, e.key, withPremium)))
const specialize = (e: BuildingExtension) =>
  run(() => api.specialize(props.building.id, props.building.specialization === e.key ? undefined : e.key))
</script>

<template>
  <div class="expansion">
    <p class="muted">
      {{ building.allianceId ? 'Verbundskasse' : 'Guthaben' }}: {{ formatNumber(funds) }} Credits. Höchstens {{ PARALLEL_WORKS }} Bauarbeiten laufen gleichzeitig.
    </p>
    <section v-if="levels" class="level">
      <div>
        <h3>Ausbaustufe {{ building.level }} <span class="muted">von {{ levels.max }}</span></h3>
        <p v-if="next <= levels.max">Stufe {{ next }}: +1 Stellplatz<template v-if="levels.personnel">, +{{ levels.personnel }} Personalplätze</template>, Bauzeit {{ formatSpan(game.buildSeconds(levels.minutes * next)) }}</p>
        <p v-else>Die höchste Stufe ist erreicht.</p>
      </div>
      <span v-if="raising" class="muted">im Bau</span>
      <button
        v-else-if="editable && next <= levels.max" class="btn btn-primary" :disabled="busy || waiting || funds < game.levelPrice(levels, next)"
        @click="run(() => api.raiseBuilding(building))"
      >
        Auf Stufe {{ next }} ausbauen, {{ formatNumber(game.levelPrice(levels, next)) }} Credits
      </button>
    </section>
    <template v-if="type.extensions.length">
      <h3>Erweiterungen</h3>
      <table class="table cards">
        <thead><tr><th>Erweiterung</th><th>Ausstattung</th><th class="num">Bauzeit</th><th class="num">Preis</th><th /></tr></thead>
        <tbody>
          <tr v-for="extension in type.extensions" :key="extension.key">
            <td class="main"><strong>{{ extension.name }}</strong>
              <small v-if="!building.extensions.includes(extension.key) && !inProgress(extension) && reason(extension)" class="reason">{{ reason(extension) }}</small></td>
            <td class="main">{{ benefit(extension) }}</td>
            <td class="num" data-label="Bauzeit">{{ formatSpan(game.buildSeconds(extension.minutes)) }}</td>
            <td class="num" data-label="Preis">{{ formatNumber(game.extensionPrice(extension)) }}<small v-if="premium(extension)" class="premium">oder {{ formatNumber(extension.premium) }} Premium</small></td>
            <td class="num">
              <button
                v-if="extension.specialization && building.extensions.includes(extension.key)" class="btn btn-small" :disabled="busy"
                :aria-pressed="building.specialization === extension.key" @click="specialize(extension)"
              >
                {{ building.specialization === extension.key ? 'Aufheben' : 'Aktivieren' }}
              </button>
              <span v-else-if="building.extensions.includes(extension.key)" class="muted">✓ gebaut</span>
              <span v-else-if="inProgress(extension)" class="muted">im Bau</span>
              <span v-else-if="editable" class="buy">
                <button
                  class="btn btn-small btn-primary" :disabled="busy || waiting || !!reason(extension) || funds < game.extensionPrice(extension)"
                  :aria-label="`${extension.name} bauen`" @click="extend(extension)"
                >
                  Bauen
                </button>
                <button
                  v-if="premium(extension) && (game.me?.premiumCurrency ?? 0) >= extension.premium" class="btn btn-small" :disabled="busy || waiting || !!reason(extension)"
                  :aria-label="`${extension.name} mit ${extension.premium} Premium bauen`" @click="extend(extension, true)"
                >
                  Mit Premium
                </button>
              </span>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
  </div>
</template>

<style scoped>
.expansion { display: grid; gap: 12px; }
.level { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px 20px; padding: 12px; border: 1px solid var(--line); border-radius: 6px; background: var(--surface-2); }
h3 { font-size: 15px; }
h3 .muted { font: 400 13px var(--font-body); }
.reason { display: block; color: var(--fms-3); }
.premium { display: block; color: var(--text-muted); }
.buy { display: inline-flex; flex-wrap: wrap; justify-content: flex-end; gap: 6px; }
</style>
