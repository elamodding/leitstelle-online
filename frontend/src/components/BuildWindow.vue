<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { blockedBy, matchOf, vehiclesFor, type BuildGroup, type BuildSection } from '@/lib/build'
import { isUnfinished } from '@/lib/construction'
import { formatNumber } from '@/lib/format'
import { buildingIcon } from '@/lib/icons'
import { ORG_NAMES } from '@/lib/orgs'
import type { BuildingType, Org } from '@/lib/types'
import { takeover, totalOf } from '@/lib/takeover'
import { useBlueprints, useSites } from '@/lists'
import BaseDialog from './BaseDialog.vue'
import OrgIcon from './OrgIcon.vue'
import UiIcon from './UiIcon.vue'

/** Alles, was man bauen kann: nach Organisation geordnet, durchsuchbar, mit Preis und Voraussetzung. */
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const text = ref('')
const section = ref<BuildSection>()
const possible = ref(false)
const planning = defineModel<boolean>('planning', { default: false })

const groups = computed<BuildGroup[]>(() => [
  ...(Object.keys(ORG_NAMES) as Org[]).map((org): BuildGroup => (
    { key: org, title: ORG_NAMES[org], alliance: false, types: game.buildingTypes.filter((t) => t.active && t.org === org && t.capacity.owner !== 'ALLIANCE' && !t.capacity.controlCenter) })),
  { key: 'control', title: 'Leitstelle', alliance: false, types: game.buildingTypes.filter((t) => t.active && t.capacity.controlCenter) } as BuildGroup,
  { key: 'alliance', title: 'Für den Verbund', alliance: true, types: game.has('allianceBuildings') ? game.buildingTypes.filter((t) => t.active && t.capacity.owner !== 'PLAYER' && game.canBuild(t)) : [] } as BuildGroup,
].filter((g) => g.types.length))

const own = computed(() => [...game.buildings.values()].filter((b) => !b.allianceId && b.userId === game.me?.id).map((b) => ({ typeId: b.typeId, finished: !isUnfinished(b) })))
const counts = computed(() => {
  const result = new Map<number, number>()
  own.value.forEach((b) => result.set(b.typeId, (result.get(b.typeId) ?? 0) + 1))
  return result
})
const blocked = (type: BuildingType, alliance: boolean) => (alliance ? '' : blockedBy(type, own.value, game.buildingTypes))
const price = (type: BuildingType, alliance: boolean) => game.buildingPrice(type, alliance)
const tooDear = (type: BuildingType, alliance: boolean) => !alliance && price(type, alliance) > game.funds

/** Was es kann, in wenigen Worten. */
function facts(type: BuildingType): string[] {
  const c = type.capacity
  const lessons = c.classrooms ? game.trainings.filter((t) => t.school === type.key || t.alsoAt.includes(type.key)).length : 0
  return [
    type.baseSlots && (type.baseSlots === 1 ? '1 Stellplatz' : `${type.baseSlots} Stellplätze`),
    c.beds && `${c.beds} Betten`,
    c.cells && (c.cells === 1 ? '1 Zelle' : `${c.cells} Zellen`),
    c.classrooms && `${lessons} Lehrgänge`,
    c.controlCenter && `${game.limits.dispatchers} Plätze für Disponenten`,
    type.extensions.length && (type.extensions.length === 1 ? '1 Erweiterung' : `${type.extensions.length} Erweiterungen`),
  ].filter((x): x is string => !!x)
}
const vehicles = (type: BuildingType) => {
  const all = vehiclesFor(type, game.vehicleTypes)
  const names = all.slice(0, 4).map((v) => v.shortName).join(', ')
  return all.length > 4 ? `${names} und ${all.length - 4} weitere` : names
}

/** Beim Suchen zählen alle Organisationen, sonst fände man das Gesuchte in der falschen Gruppe nicht. */
const shown = computed(() => groups.value.filter((g) => text.value.trim() || !section.value || g.key === section.value).map((g) => ({
  ...g,
  cards: g.types.map((type) => ({ type, hit: matchOf(type, g.title, text.value, game.vehicleTypes, game.equipmentTypes) }))
    .filter((c) => c.hit !== undefined && (!possible.value || (!blocked(c.type, g.alliance) && !tooDear(c.type, g.alliance)))),
})).filter((g) => g.cards.length))
function pick(key?: BuildSection) {
  section.value = key
  text.value = ''
}

function choose(type: BuildingType, alliance: boolean) {
  emit('close')
  game.placing = { kind: 'building', name: type.name, type, alliance, plan: planning.value && !alliance }
}

/** Nur vormerken: Dafür muss weder Geld noch eine Voraussetzung da sein. */
const sites = useSites()
const settled = computed(() => game.buildings.size > 0 && !game.me?.practice)
const planned = computed(() => (sites.data ?? []).flatMap((s) => {
  const type = game.buildingType.get(s.typeId)
  return type ? [{ ...s, type, price: game.buildingPrice(type, false) }] : []
}))
function showSite(id: number, lat: number, lon: number) {
  emit('close')
  game.focusOn(lat, lon, 14)
  game.dialog = { kind: 'site', id }
}
/** Echte Wachen aus einer Fahrzeugliste, und Baupläne, die gerade laufen. */
const blueprints = useBlueprints()
const running = computed(() => (blueprints.data ?? []).flatMap((p) => {
  const building = game.buildings.get(p.buildingId)
  return building ? [{ ...p, building, org: game.buildingType.get(building.typeId)?.org ?? 'fire' }] : []
}))
function takeOver() {
  // Die Liste einer vorgeplanten Wache gehört nur zu ihr.
  if (takeover.value?.site) takeover.value = undefined
  emit('close')
  game.dialog = { kind: 'takeover' }
}
function showStation(id: number) {
  emit('close')
  game.dialog = { kind: 'building', id }
}
/** So viele eigene Räume gibt es schon. */
const areas = computed(() => [...game.stagingAreas.values()].filter((a) => a.userId && !a.coversId).length)
function chooseArea() {
  emit('close')
  game.placing = { kind: 'staging', name: 'Bereitstellungsraum' }
}
</script>

<template>
  <BaseDialog title="Bauen" wide @close="emit('close')">
    <div class="tools">
      <input v-model="text" class="input" type="search" placeholder="Gebäude, Fahrzeug oder Erweiterung suchen" aria-label="Gebäude suchen" />
      <label><input v-model="possible" type="checkbox" /> Nur was ich jetzt bauen kann</label>
      <label v-if="sites.available && settled" title="Merkt den Bauplatz auf deiner Karte vor und kostet nichts"><input v-model="planning" type="checkbox" :disabled="planned.length >= game.limits.plannedSites" /> Nur vorplanen, kostenlos</label>
    </div>
    <div class="layout">
      <nav aria-label="Organisation">
        <button :aria-pressed="!section && !text.trim()" @click="pick()"><span class="all"><UiIcon name="filter" :size="16" /></span><span>Alle</span></button>
        <button v-for="g in groups" :key="g.key" :aria-pressed="section === g.key && !text.trim()" @click="pick(g.key)">
          <OrgIcon v-if="g.key !== 'control' && g.key !== 'alliance'" :org="g.key" :size="16" />
          <span v-else class="all"><UiIcon :name="g.key === 'control' ? 'radio' : 'people'" :size="16" /></span>
          <span>{{ g.title }}</span><small>{{ g.types.length }}</small>
        </button>
      </nav>
      <div class="groups">
        <section v-if="blueprints.available && settled && !section && !text.trim()">
          <h3>Echte Wache übernehmen</h3>
          <div class="real">
            <p>Du kennst eine Wache und ihre Fahrzeuge? Füge die Fahrzeugliste ein. Das Spiel sucht die passenden Fahrzeuge und Ausbauten heraus, du vergleichst und bestätigst, und die Wache wird nach und nach vollständig ausgebaut.</p>
            <button v-if="game.has('blueprints')" class="btn btn-primary" @click="takeOver">Fahrzeugliste einfügen</button>
          </div>
          <ul v-if="running.length" class="sites"><li v-for="p in running" :key="p.id"><button class="btn" @click="showStation(p.buildingId)"><OrgIcon :org="p.org" :size="14" /> {{ p.building.name }} <small>{{ p.paused ? 'angehalten' : p.note ? 'wartet' : 'wird ausgebaut' }}</small></button></li></ul>
        </section>
        <section v-if="planned.length && !section && !text.trim()">
          <h3>Vorgeplant <small>zusammen {{ formatNumber(planned.reduce((sum, s) => sum + s.price, 0)) }} Credits</small></h3>
          <ul class="sites"><li v-for="s in planned" :key="s.id"><button class="btn" @click="showSite(s.id, s.lat, s.lon)"><OrgIcon :org="s.type.org" :size="14" /> {{ s.name }} <small>{{ s.wish ? `echte Wache, ${totalOf(s.wish.plan)} Fahrzeuge und Geräte, ` : '' }}{{ formatNumber(s.price) }}</small></button></li></ul>
        </section>
        <section v-for="g in shown" :key="g.key">
          <h3>{{ g.title }}</h3>
          <ul class="cards">
            <li v-for="{ type, hit } in g.cards" :key="type.id">
              <button class="card" :disabled="!!blocked(type, g.alliance) && !(planning && !g.alliance)" @click="choose(type, g.alliance)">
                <!-- eslint-disable-next-line vue/no-v-html -- feste, eigene SVG-Pfade oder ein vom Team hochgeladenes Symbol -->
                <span class="sign" :class="`org-${type.org}`" v-html="buildingIcon(type.icon, type.org)" />
                <span class="name"><strong>{{ type.name }}</strong><small v-if="!g.alliance && counts.get(type.id)">{{ counts.get(type.id) }} vorhanden</small></span>
                <span class="facts">{{ facts(type).join(' · ') }}</span>
                <span v-if="hit" class="hit">Passt wegen: {{ hit }}</span>
                <span v-else-if="vehicles(type)" class="facts">{{ vehicles(type) }}</span>
                <span class="price"><b :class="{ dear: tooDear(type, g.alliance) }">{{ price(type, g.alliance) ? `${formatNumber(price(type, g.alliance))} Credits` : 'Kostenlos' }}</b><small v-if="blocked(type, g.alliance)">{{ blocked(type, g.alliance) }}</small></span>
              </button>
            </li>
          </ul>
        </section>
        <section v-if="game.has('staging') && settled && !section && !text.trim()">
          <h3>Für Fahrzeuge</h3>
          <ul class="cards"><li>
            <button class="card" :disabled="areas >= game.limits.stagingAreas" @click="chooseArea">
              <!-- eslint-disable-next-line vue/no-v-html -- feste, eigene SVG-Pfade -->
              <span class="sign plain" v-html="buildingIcon('staging', 'fire')" />
              <span class="name"><strong>Bereitstellungsraum</strong><small v-if="areas">{{ areas }} vorhanden</small></span>
              <span class="facts">Hier sammelst du Fahrzeuge auf der Karte und alarmierst sie direkt von dort.</span>
              <span class="price"><b>Kostenlos</b><small v-if="areas >= game.limits.stagingAreas">Mehr als {{ game.limits.stagingAreas }} gehen nicht</small></span>
            </button>
          </li></ul>
        </section>
        <p v-if="!shown.length" class="empty" role="status">{{ text.trim() ? `Nichts gefunden zu „${text.trim()}“.` : 'Hier kannst du gerade nichts bauen.' }} <button v-if="possible" class="btn btn-small" @click="possible = false">Alle Gebäude zeigen</button></p>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.tools { position: sticky; top: 0; z-index: 2; display: flex; flex-wrap: wrap; align-items: center; gap: 8px 20px; padding: 10px 14px; background: var(--surface-1); border-bottom: 1px solid var(--line); }
.tools .input { flex: 1 1 260px; }
.tools label { display: flex; align-items: center; gap: 8px; }
.layout { display: grid; grid-template-columns: 215px minmax(0, 1fr); align-items: start; gap: 18px; padding: 14px; }
nav { position: sticky; top: 66px; display: grid; gap: 2px; max-height: calc(94vh - 160px); overflow-y: auto; }
@supports (height: 100dvh) { nav { max-height: calc(94dvh - 160px); } }
nav button { display: flex; align-items: center; gap: 10px; width: 100%; padding: 6px 8px; background: none; border: 0; border-radius: var(--radius); text-align: left; }
nav button:hover { background: var(--surface-2); }
nav [aria-pressed='true'], nav [aria-pressed='true']:hover { background: var(--surface-3); font-weight: 600; }
nav small { margin-left: auto; color: var(--text-muted); font-weight: 400; font-variant-numeric: tabular-nums; }
.all { display: inline-grid; place-items: center; flex: none; padding: 3px; border-radius: var(--radius); background: var(--surface-3); }
.groups { display: grid; gap: 22px; }
h3 { margin: 0 0 8px; font-size: 17px; }
h3 small { color: var(--text-muted); font: 400 13px var(--font-body); }
/* Zählt als Angebot, nicht als Gebäude. */
.real { display: flex; flex-wrap: wrap; align-items: center; gap: 10px 18px; margin-bottom: 8px; padding: 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
.real p { flex: 1 1 320px; margin: 0; }
.sites { display: flex; flex-wrap: wrap; gap: 6px; margin: 0; padding: 0; list-style: none; }
.sites .btn { display: flex; align-items: center; gap: 8px; }
.sites small { color: var(--text-muted); }
.cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
.cards li { display: grid; }
.card { display: grid; grid-template-columns: auto minmax(0, 1fr); grid-template-rows: auto auto auto 1fr; gap: 4px 12px; padding: 12px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); text-align: left; }
.card:hover:not(:disabled) { border-color: var(--text-muted); background: var(--surface-3); }
.card > * { grid-column: 2; }
.sign { grid-column: 1; grid-row: 1 / 3; display: grid; place-items: center; align-self: start; width: 38px; height: 38px; border-radius: var(--radius); background: var(--org); color: #fff; }
.sign.plain { background: var(--surface-3); }
.name { display: flex; flex-wrap: wrap; align-items: baseline; gap: 0 8px; }
.name strong { font-size: 15px; overflow-wrap: anywhere; }
.name small, .facts { color: var(--text-muted); font-size: 12.5px; }
.hit { font-size: 12.5px; }
.price { align-self: end; display: grid; padding-top: 4px; }
.price small { color: var(--fms-3); }
.dear { color: var(--text-muted); }
.card:disabled { cursor: not-allowed; opacity: 1; }
.card:disabled .sign, .card:disabled strong { opacity: .55; }
@media (max-width: 800px) {
  .layout { grid-template-columns: minmax(0, 1fr); gap: 12px; padding: 10px; }
  .tools { position: static; }
  nav { position: static; display: flex; gap: 6px; overflow-x: auto; padding-bottom: 4px; }
  nav button { width: auto; flex: none; min-height: 40px; background: var(--surface-2); }
  .cards { grid-template-columns: minmax(0, 1fr); }
}
</style>
