<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { formatNumber, formatSpan } from '@/lib/format'
import { useSites } from '@/lists'
import { TERRAIN_HINTS } from '@/lib/orgs'
import { nameList } from '@/lib/shop'
import { startAreas, startEquipment, starterVehicles } from '@/lib/tutorial'
import type { BuildingType, ControlKind } from '@/lib/types'
import { professionalTurnout, staffingNames } from '@/lib/volunteers'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ type: BuildingType; alliance: boolean; position: { lat: number; lon: number }; site?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
/** Der vorgemerkte Bauplatz bringt seinen Namen mit und verschwindet, sobald gebaut wird. */
const sites = useSites()
const name = ref(sites.data?.find((s) => s.id === props.site)?.name ?? `${props.type.name} ${[...game.buildings.values()].filter((b) => b.typeId === props.type.id && !!b.allianceId === props.alliance).length + 1}`)
/** Ehrenamtlich oder hauptamtlich, nur bei Wachen mit dieser Auswahl. */
const choosable = computed(() => props.type.capacity.volunteerOption && !props.alliance)
/** Besondere Arten, z. B. Werkfeuerwehr. Sie kosten mehr und lassen sich später nicht mehr wählen. */
const kinds = computed(() => (props.alliance ? [] : props.type.extensions.filter((e) => e.atBuild)))
// Ohne Gehalt ist hauptamtlich der übliche Anfang.
const staffing = ref(props.type.capacity.volunteerOption && !props.type.capacity.freeStaff ? 'volunteer' : 'professional')
const kind = computed(() => kinds.value.find((k) => k.key === staffing.value))
const names = staffingNames(props.type.org)
const own = [...game.buildings.values()].filter((b) => !b.allianceId)
/** Das allererste Gebäude. Ohne Fahrzeug ginge es danach nicht weiter. */
const first = !props.alliance && !own.length
const areas = props.alliance ? [] : startAreas(props.type, game.vehicleTypes, !own.some((b) => b.typeId === props.type.id))
const areaKey = ref(areas[0]?.key)
const area = computed(() => areas.find((a) => a.key === areaKey.value))
const starters = computed(() => props.alliance ? [] : props.type.capacity.startAreas.length ? area.value?.vehicles ?? [] : starterVehicles(props.type, game.vehicleTypes))
/** Ein geschenkter Fachbereich gehört zu seinem Fahrzeug. */
const required = computed(() => first || !!area.value?.extension)
const vehicle = ref('')
/** Gehört nur zum allerersten Gebäude und wird mit ihm bezahlt. */
const extras = first ? startEquipment(props.type, game.equipmentTypes) : []
const extrasPrice = extras.reduce((sum, e) => sum + game.vehiclePrice(e), 0)
const total = computed(() => {
  const chosen = starters.value.find((t) => t.key === vehicle.value)
  return price.value + (chosen ? game.vehiclePrice(chosen) + extrasPrice : 0)
})
const equipment = computed(() => {
  const { beds, cells, departments, staff, classrooms, seats } = props.type.capacity
  return [
    props.type.baseSlots && `${props.type.baseSlots} ${props.type.baseSlots === 1 ? 'Stellplatz' : 'Stellplätze'}`,
    staff.length && `${staff.reduce((sum, s) => sum + s.count, 0)} Personen Grundpersonal`,
    classrooms && `${classrooms} Lehrsäle mit je ${seats} Plätzen`,
    props.type.capacity.controlCenter && `${game.limits.dispatchers} Arbeitsplätze für Disponenten`,
    beds && `${beds} Betten`,
    departments.length && `Fachabteilungen ${departments.join(' und ')}`,
    cells && `${cells} Zellen`,
  ].filter(Boolean).join(', ')
})
/** Verbundsgebäude zahlt die Kasse. */
const funds = computed(() => (props.alliance ? game.alliance?.treasury ?? 0 : game.funds))
const price = computed(() => game.buildingPrice(props.type, props.alliance) + (kind.value ? game.extensionPrice(kind.value) : 0))
const minutes = computed(() => Math.max(props.type.capacity.buildMinutes, kind.value?.minutes ?? 0))
const goods = (keys: string[]) => nameList(keys, [...game.vehicleTypes, ...game.equipmentTypes], 4)
const busy = ref(false)
const control = ref<ControlKind>('ILS')
/** Damit gibt es am Anfang die meisten Einsätze. */
const SUGGESTED = ['lf-20', 'bw-wolf']
// Reicht das Geld dafür nicht, bekommt die Feuerwehr das größte bezahlbare vorgeschlagen.
watch([starters, kind], ([offered]) => {
  const affordable = offered.filter((t) => price.value + game.vehiclePrice(t) + extrasPrice <= funds.value)
  vehicle.value = (affordable.find((t) => SUGGESTED.includes(t.key)) ?? (area.value ? affordable[0] : affordable.at(-1)) ?? (required.value ? offered[0] : undefined))?.key ?? ''
}, { immediate: true })

async function build() {
  busy.value = true
  const building = await game.attempt(() =>
    props.alliance ? api.buildForAlliance(props.type.key, name.value, props.position.lat, props.position.lon)
      : api.build(props.type.key, name.value, props.position.lat, props.position.lon, choosable.value && staffing.value === 'volunteer', vehicle.value || undefined, vehicle.value ? area.value?.key : undefined, props.type.capacity.controlCenter ? control.value : undefined, kind.value?.key),
  )
  busy.value = false
  if (building) {
    const site = props.site
    if (site) void sites.change(() => api.removeSite(site))
    game.apply({ type: 'building.updated', at: '', data: building })
    game.placing = null
    game.focusOn(building.lat, building.lon, 13)
    game.dialog = { kind: 'building', id: building.id }
    emit('close')
  }
}
</script>

<template>
  <BaseDialog :title="`${type.name} ${alliance ? 'für den Verbund ' : ''}bauen`" @close="emit('close')">
    <form id="build" class="form" @submit.prevent="build">
      <label>Name des Gebäudes <input v-model="name" class="input" maxlength="60" required /></label>
      <p data-guide="build-cost">
        Kosten: <strong>{{ formatNumber(price) }} Credits</strong>, {{ equipment }}.
        Bauzeit: <strong>{{ formatSpan(game.buildSeconds(minutes, alliance)) }}</strong>{{ first ? ', dein erstes Gebäude darfst du kostenlos sofort fertigstellen.' : '' }}
        {{ alliance ? 'Verbundskasse' : 'Dein Guthaben' }}: {{ formatNumber(funds) }} Credits.
      </p>
      <template v-if="choosable || kinds.length">
        <fieldset data-guide="build-staffing">
          <legend>{{ kinds.length ? 'Was für eine Wache ist es?' : 'Wer besetzt die Wache?' }}</legend>
          <label v-if="choosable" class="option"><input v-model="staffing" type="radio" name="staffing" value="volunteer" />
            <span>{{ names.volunteer }}<small class="muted">{{ type.capacity.freeStaff ? '' : 'Kein Gehalt. ' }}Nach dem Alarm fahren die Leute erst zur Wache, ausgerückt wird nach etwa {{ game.limits.turnoutMin }} bis {{ game.limits.turnoutMax }} Sekunden. Neue Mitglieder gewinnst du mit Öffentlichkeitsarbeit.</small></span></label>
          <label class="option"><input v-model="staffing" type="radio" name="staffing" value="professional" />
            <span>{{ names.professional }}<small class="muted">{{ professionalTurnout(type.org, game.limits) }}{{ type.capacity.freeStaff ? '. Gehalt fällt hier nicht an.' : `, kostet aber alle ${game.limits.salaryHours} Stunden ${formatNumber(game.limits.salary)} Credits Gehalt je Person, auch wenn du nicht spielst.` }} Neues Personal bringt bezahlte Werbung.</small></span></label>
          <label v-for="k in kinds" :key="k.key" class="option"><input v-model="staffing" type="radio" name="staffing" :value="k.key" />
            <span>{{ k.name }}<small class="muted">Kostet {{ formatNumber(game.extensionPrice(k)) }} Credits mehr. {{ professionalTurnout(type.org, game.limits) }}{{ type.capacity.freeStaff ? '' : `, Gehalt wie bei: ${names.professional}` }}. Bekommt eigene Einsätze, zusätzlich zu allen anderen{{ k.unlocks.length ? `, und schaltet frei: ${goods(k.unlocks)}` : '' }}. Das geht nur jetzt, nicht später im Ausbau.</small></span></label>
        </fieldset>
      </template>
      <p v-else-if="!alliance && type.capacity.personnel && !type.capacity.freeStaff" class="muted">Das Personal arbeitet hauptamtlich: {{ formatNumber(game.limits.salary) }} Credits Gehalt je Person alle {{ game.limits.salaryHours }} Stunden, auch wenn du nicht spielst.</p>
      <template v-if="type.capacity.controlCenter">
        <fieldset>
          <legend>Was für eine Leitstelle ist es?</legend>
          <label class="option"><input v-model="control" type="radio" name="control" value="ILS" /><span>ILS<small class="muted">Integrierte Leitstelle</small></span></label>
          <label class="option"><input v-model="control" type="radio" name="control" value="IRLS" /><span>IRLS<small class="muted">Integrierte Regionalleitstelle</small></span></label>
        </fieldset>
        <p class="muted">Beide können dasselbe, die Bezeichnung lässt sich später ändern. Hier bildest du bis zu {{ game.limits.dispatchers }} Disponenten aus. Sie übernehmen Einsätze, während du nicht im Spiel bist.</p>
      </template>
      <fieldset v-if="areas.length > 1">
        <legend>Mit welchem Fachbereich beginnst du?</legend>
        <label v-for="a in areas" :key="a.key" class="option"><input v-model="areaKey" type="radio" name="area" :value="a.key" />
          <span>{{ a.name }}<small class="muted">{{ a.text }}</small></span></label>
        <p class="muted">Dieser Fachbereich ist im Preis enthalten. Weitere baust du später als Erweiterung.</p>
      </fieldset>
      <label v-if="starters.length > 1" data-guide="build-vehicle">Erstes Fahrzeug
        <select v-model="vehicle" class="input">
          <option v-if="!required" value="">Später kaufen</option>
          <option v-for="t in starters" :key="t.key" :value="t.key">{{ t.shortName }}, {{ t.minCrew }} bis {{ t.maxCrew }} Kräfte, {{ formatNumber(game.vehiclePrice(t)) }} Credits</option>
        </select>
      </label>
      <template v-for="t in starters.length === 1 ? starters : []" :key="t.key">
        <p v-if="required" data-guide="build-vehicle">Erstes Fahrzeug: <strong>{{ t.name }} ({{ t.shortName }})</strong> für {{ formatNumber(game.vehiclePrice(t)) }} Credits.</p>
        <label v-else class="check"><input type="checkbox" :checked="!!vehicle" @change="vehicle = vehicle ? '' : t.key" /> {{ t.name }} ({{ t.shortName }}) gleich mitkaufen, {{ formatNumber(game.vehiclePrice(t)) }} Credits</label>
      </template>
      <p v-for="e in extras" :key="e.key">Dazu: <strong>{{ e.name }} ({{ e.shortName }})</strong> für {{ formatNumber(game.vehiclePrice(e)) }} Credits. Dein erstes Fahrzeug hängt es selbst an.</p>
      <p v-if="type.capacity.terrain">Standort: {{ TERRAIN_HINTS[type.capacity.terrain] }}.</p>
    </form>
    <template #footer>
      <button class="btn btn-primary" data-guide="build-submit" form="build" :disabled="busy || funds < total">
        {{ total ? `Für ${formatNumber(total)} Credits bauen` : 'Kostenlos bauen' }}
      </button>
    </template>
  </BaseDialog>
</template>

<style scoped>
.form { display: grid; gap: 14px; padding: 16px; }
label { display: grid; gap: 5px; font-weight: 600; }
fieldset { display: grid; gap: 6px; margin: 0; padding: 0; border: 0; }
legend { margin-bottom: 6px; padding: 0; font-weight: 600; }
.option { display: flex; gap: 10px; align-items: flex-start; padding: 8px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
.option:has(:checked) { border-color: var(--accent); }
.option input { margin-top: 3px; }
small { display: block; font-weight: 400; }
.input { font-weight: 400; }
.check { display: flex; align-items: center; gap: 8px; }
</style>
