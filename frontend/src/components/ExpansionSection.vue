<script setup lang="ts">
import { clinicGains } from '@/lib/clinic'
import { controlGains } from '@/lib/dispatchers'
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { blocked, blocks, isUnfinished, missionRadius, offered, PARALLEL_WORKS, progress, remaining, together, type ExtensionBlock, type ExtensionState as State } from '@/lib/construction'
import { formatDuration, formatNumber, formatSpan } from '@/lib/format'
import { nameList } from '@/lib/shop'
import { trainingName } from '@/lib/staff'
import type { Building, BuildingExtension, BuildingType } from '@/lib/types'
import ExpansionStages from './ExpansionStages.vue'
import UiIcon from './UiIcon.vue'

/** Ausbaustufen und Erweiterungen eines Gebäudes. */
const props = defineProps<{ building: Building; type: BuildingType; editable: boolean }>()
const game = useGame()
const busy = ref(false)
const removable = computed(() => props.editable && !props.building.allianceId)
const funds = computed(() => (props.building.allianceId ? game.alliance?.treasury ?? 0 : game.funds))
const waiting = computed(() => isUnfinished(props.building) || props.building.constructions.length >= PARALLEL_WORKS)
const levels = computed(() => props.type.capacity.levels)
const next = computed(() => props.building.level + 1)
const raising = computed(() => props.building.constructions.some((c) => c.kind === 'LEVEL'))
const inProgress = (extension: BuildingExtension) => props.building.constructions.some((c) => c.key === extension.key)
const names = (keys: string[], limit = 4) => nameList(keys, [...game.vehicleTypes, ...game.equipmentTypes], limit)
const nameOf = (key?: string) => game.buildingTypes.find((t) => t.key === key)?.name
const count = (n: number, one: string, many: string) => `+${formatNumber(n)} ${n === 1 ? one : many}`
/** Was eine Erweiterung an Zahlen bringt, als kurze Schilder. */
const gains = (e: BuildingExtension) => [
  e.slots && count(e.slots, 'Stellplatz', 'Stellplätze'), e.slots && e.flexible && 'auch für Anhänger und Abrollbehälter',
  ...e.bays.map((b) => `+${b.count} ${b.count === 1 ? 'Platz' : 'Plätze'} für ${names(b.types, 3)}`),
  e.storage && count(e.storage, 'Lagerplatz', 'Lagerplätze'), e.beds && count(e.beds, 'Bett', 'Betten'), e.cells && count(e.cells, 'Zelle', 'Zellen'),
  e.personnel && count(e.personnel, 'Personalplatz', 'Personalplätze'), e.staff && `${e.staff} ${e.staff === 1 ? 'Kraft fängt' : 'Kräfte fangen'} gleich an`,
  ...e.trained.map((n) => `${n.count} × ${trainingName(n.key, game.trainings)}`),
  e.classrooms && count(e.classrooms, 'Lehrsaal', 'Lehrsäle'), e.extraRadius && `+${formatNumber(e.extraRadius / 1000)} km Einsatzradius`,
  e.extraMissions && count(e.extraMissions, 'Einsatz zugleich', 'Einsätze zugleich'), e.bonus && `+${e.bonus} % Vergütung für ihre Patienten`,
  ...clinicGains(e.clinic), ...controlGains(e.control),
].filter(Boolean) as string[]
/** Was sie außerdem kann, in ganzen Sätzen. */
const abilities = (e: BuildingExtension) => [
  e.departments.length && `Behandelt Fälle für: ${e.departments.join(', ')}.`,
  e.unlocks.length && `Schaltet frei: ${names(e.unlocks, opened.value.has(e.key) ? 99 : 6)}`,
  e.countsAs && `Bringt Einsätze wie bei: ${nameOf(e.countsAs)}.`,
  e.teaches && `Bietet auch alle Lehrgänge von: ${nameOf(e.teaches)}.`,
  e.helipad && 'Rettungshubschrauber können Patienten hierher bringen. Ohne Landeplatz kommen sie nur mit dem RTW.',
  e.controlCenter && `Leitstelle direkt in der Wache: ${game.limits.dispatchers} Arbeitsplätze für Disponenten, und sie nimmt einen Teil der Lagemeldungen am Funk an.`,
  e.refitPlaces && `Rüstet ${e.refitPlaces === 1 ? 'ein Fahrzeug' : `${e.refitPlaces} Fahrzeuge zugleich`} der Feuerwehr um: mehr Tank, Pumpe, Ladefläche oder Tempo. Das geht für alle deine Feuerwachen.`,
  e.care === 'HOSES' && 'Gepflegte Schläuche: Deine Feuerwehreinsätze in der Umgebung gehen schneller.',
  e.care === 'BREATHING' && 'Gewartete Atemschutzgeräte: Deine Feuerwehreinsätze in der Umgebung bringen mehr Credits.',
  e.atBuild && 'Gehört zur Art dieser Wache und bleibt.',
  e.specialization && 'Auf Wunsch bekommt die Wache nur noch diese Einsätze.',
].filter(Boolean) as string[]
const opened = ref(new Set<string>())
const toggle = (key: string) => (opened.value.has(key) ? opened.value.delete(key) : opened.value.add(key))

const icon = (e: BuildingExtension) => (e.flexible ? 'stations' : e.helipad ? 'target' : e.controlCenter || e.control ? 'radio' : e.departments.length || e.beds || e.clinic ? 'person' : e.classrooms || e.teaches ? 'school'
  : e.extraRadius ? 'target' : e.refitPlaces ? 'wrench' : e.specialization ? 'filter' : e.cells ? 'shield' : e.countsAs ? 'missions' : e.unlocks.length ? 'bolt' : e.slots || e.bays.length || e.storage ? 'stations' : 'people')

const stateOf = (e: BuildingExtension): State => (props.building.extensions.includes(e.key) ? 'built' : inProgress(e) ? 'building' : reason(e) ? 'locked' : 'open')
const GROUPS: { key: State; title: string; text: string }[] = [
  { key: 'building', title: 'Im Bau', text: 'Wird gerade gebaut' },
  { key: 'open', title: 'Verfügbar', text: 'Kannst du jetzt bauen' },
  { key: 'locked', title: 'Noch gesperrt', text: 'Dafür fehlt noch etwas' },
  { key: 'built', title: 'Gebaut', text: 'Schon fertig' },
]
/** Alles, was in dieser Wache gebaut ist oder gebaut werden kann. */
const extensions = computed(() => offered(props.building, props.type))
const cards = computed(() => blocks(extensions.value, stateOf))
const groups = computed(() => GROUPS.map((g) => ({ ...g, items: cards.value.filter((b) => b.state === g.key) })).filter((g) => g.items.length))
/** Was die gebauten Stufen eines Blocks zusammen bringen und was am Ende möglich ist. */
const sofar = (b: ExtensionBlock) => { const all = together(b.stages.filter((s) => s.state === 'built').map((s) => s.extension)); return all ? gains(all) : [] }
const atLast = (b: ExtensionBlock) => gains(together(b.stages.map((s) => s.extension))!)
const isSeries = (b: ExtensionBlock) => b.stages.length > 1
const stage = (b: ExtensionBlock, e: BuildingExtension) => b.stages.findIndex((s) => s.extension.key === e.key) + 1
const only = ref<State | undefined>()
/** Ab so vielen Karten hilft ein Suchfeld. */
const MANY = 12
const search = ref('')
const matches = (b: ExtensionBlock, words: string[]) => {
  const text = [b.title, ...b.stages.flatMap((s) => [s.extension.name, ...s.extension.departments, ...gains(s.extension)]), ...names(b.stages.flatMap((s) => s.extension.unlocks), 99)].join(' ').toLowerCase()
  return words.every((w) => text.includes(w))
}
const shown = computed(() => {
  const chosen = groups.value.filter((g) => g.key === only.value)
  const words = cards.value.length > MANY ? search.value.toLowerCase().split(/\s+/).filter(Boolean) : []
  return (chosen.length ? chosen : groups.value).map((g) => ({ ...g, items: words.length ? g.items.filter((b) => matches(b, words)) : g.items })).filter((g) => g.items.length)
})
const work = (e: BuildingExtension) => props.building.constructions.find((c) => c.key === e.key)
const inWork = (b: ExtensionBlock) => b.stages.map((s) => s.extension).filter(work)
const missing = (price: number) => Math.max(0, price - funds.value)
const price = computed(() => (levels.value ? game.levelPrice(levels.value, next.value) : 0))

async function run(action: () => Promise<Building>) {
  busy.value = true
  const result = await game.attempt(action)
  if (result) game.apply({ type: 'building.updated', at: '', data: result })
  busy.value = false
}
const reason = (e: BuildingExtension) => blocked(e, props.building, props.type, game.buildings.values())
const extend = (e: BuildingExtension) =>
  run(() => (props.building.allianceId ? api.extendAllianceBuilding(props.building.id, e.key) : api.extendBuilding(props.building.id, e.key)))
/** Rückbau oder Abbruch: Was es zurückgibt, nennt der Server. */
const removing = ref<{ key: string; refund: number; running: boolean }>()
async function askRemoval(e: BuildingExtension) {
  const offer = await game.attempt(() => api.extensionRemoval(props.building.id, e.key))
  removing.value = offer && { ...offer, key: e.key }
}
async function removeExtension() {
  const offer = removing.value
  if (!offer) return
  await run(() => api.removeExtension(props.building.id, offer.key, offer.refund))
  removing.value = undefined
}
const specialize = (e: BuildingExtension) =>
  run(() => api.specialize(props.building.id, props.building.specialization === e.key ? undefined : e.key))
</script>

<template>
  <div class="expansion">
    <dl class="head" data-guide="expansion-funds">
      <div><dt>{{ building.allianceId ? 'Verbundskasse' : 'Guthaben' }}</dt><dd>{{ formatNumber(funds) }} Credits</dd></div>
      <div><dt>Baustellen</dt><dd :class="{ full: waiting }">{{ building.constructions.length }} von {{ PARALLEL_WORKS }} belegt</dd></div>
      <div v-if="extensions.length"><dt>Erweiterungen</dt><dd>{{ building.extensions.length }} von {{ extensions.length }} gebaut</dd></div>
      <div v-if="type.extensions.some((e) => e.extraRadius)"><dt>Einsatzgebiet</dt><dd>bis {{ formatNumber(missionRadius(type, building, game.limits) / 1000) }} km</dd></div>
    </dl>
    <p v-if="editable && waiting" class="hint">Beide Baustellen sind belegt. Sobald eine Arbeit fertig ist, kannst du die nächste beginnen.</p>

    <section v-if="levels" class="level" data-guide="expansion-level">
      <div class="level-text">
        <h3>Ausbaustufe {{ building.level }} <span class="muted">von {{ levels.max }}</span></h3>
        <p class="steps" aria-hidden="true"><i v-for="n in levels.max" :key="n" :class="{ done: n <= building.level, now: raising && n === next }" /></p>
        <ul v-if="next <= levels.max" class="gains"><li>+1 Stellplatz</li><li v-if="levels.personnel">{{ count(levels.personnel, 'Personalplatz', 'Personalplätze') }}</li></ul>
        <p v-else class="muted">Die höchste Stufe ist erreicht.</p>
      </div>
      <div v-if="next <= levels.max" class="deal">
        <span class="price">{{ formatNumber(price) }} Credits</span>
        <span class="muted">{{ formatSpan(game.buildSeconds(levels.minutes * next, !!building.allianceId)) }} Bauzeit</span>
        <span v-if="raising" class="state">Stufe {{ next }} ist im Bau</span>
        <button v-else-if="editable" class="btn btn-primary" :disabled="busy || waiting || !!missing(price)" @click="run(() => api.raiseBuilding(building))">Auf Stufe {{ next }} ausbauen</button>
        <small v-if="editable && !raising && missing(price)" class="short">Dir fehlen {{ formatNumber(missing(price)) }} Credits</small>
      </div>
    </section>

    <div v-if="extensions.length" data-guide="expansion-list" class="lists">
      <div v-if="groups.length > 1" class="filter" role="group" aria-label="Erweiterungen filtern">
        <button :aria-pressed="!only || !groups.some((g) => g.key === only)" @click="only = undefined">Alle <b>{{ cards.length }}</b></button>
        <button v-for="g in groups" :key="g.key" :aria-pressed="only === g.key" @click="only = g.key">{{ g.title }} <b>{{ g.items.length }}</b></button>
      </div>
      <label v-if="cards.length > MANY" class="field">Erweiterung suchen <input v-model="search" type="search" class="input" placeholder="zum Beispiel Reha, OP oder Betten" /></label>
      <p v-if="!shown.length" class="muted">Dazu gibt es keine Erweiterung.</p>
      <section v-for="g in shown" :key="g.key" :class="g.key">
        <h3>{{ g.title }} <span class="muted">{{ g.text }}</span></h3>
        <ul class="cards-grid">
          <li v-for="{ block, e } in g.items.map((b) => ({ block: b, e: b.current }))" :key="block.key" class="ext" :class="{ series: isSeries(block) }">
            <div class="title"><span class="sign"><UiIcon :name="icon(e)" :size="18" /></span><strong>{{ block.title }}</strong></div>
            <template v-if="isSeries(block)">
              <ExpansionStages :block="block" :progress="work(e) && progress(work(e)!, game.now)" />
              <dl class="sum">
                <div v-if="sofar(block).length"><dt>Bisher</dt><dd>{{ sofar(block).join(', ') }}</dd></div>
                <div v-if="block.state !== 'built' && atLast(block).length"><dt>Voll ausgebaut</dt><dd>{{ atLast(block).join(', ') }}</dd></div>
              </dl>
              <p v-if="block.state !== 'built'" class="stage-name"><strong>{{ block.state === 'building' ? 'Im Bau' : 'Nächste Stufe' }}:</strong> {{ e.name }}</p>
            </template>
            <template v-if="!isSeries(block) || block.state !== 'built'">
              <ul v-if="gains(e).length" class="gains"><li v-for="gain in gains(e)" :key="gain">{{ gain }}</li></ul>
              <p v-for="text in abilities(e)" :key="text">{{ text }}</p>
              <button v-if="e.unlocks.length > 6" class="more" :aria-expanded="opened.has(e.key)" @click="toggle(e.key)">{{ opened.has(e.key) ? 'Weniger anzeigen' : `Alle ${e.unlocks.length} anzeigen` }}</button>
            </template>
            <p v-if="g.key === 'locked'" class="why">{{ reason(e) }}</p>
            <!-- Zwei Stufen können zugleich im Bau sein. -->
            <div v-for="w in inWork(block)" :key="w.key" class="work">
              <p v-if="inWork(block).length > 1"><strong>{{ w.name }}</strong></p>
              <progress :value="progress(work(w)!, game.now)" max="1" :aria-label="`Fortschritt: ${w.name}`" />
              <p class="muted">{{ remaining(work(w)!, game.now) ? `fertig in ${formatDuration(remaining(work(w)!, game.now))}` : 'gleich fertig' }}</p>
              <button v-if="removable && removing?.key !== w.key" class="more" :disabled="busy" :aria-label="`Bau abbrechen: ${w.name}`" @click="askRemoval(w)">Bau abbrechen</button>
            </div>
            <div v-if="g.key === 'built'" class="foot">
              <span class="state">✓ {{ isSeries(block) ? 'voll ausgebaut' : 'gebaut' }}</span>
              <button v-if="e.specialization" class="btn btn-small" :disabled="busy" :aria-pressed="building.specialization === e.key" @click="specialize(e)">
                {{ building.specialization === e.key ? 'Aufheben' : 'Aktivieren' }}
              </button>
              <button v-if="removable && !e.atBuild && !isSeries(block) && removing?.key !== e.key" class="more" :disabled="busy" :aria-label="`${e.name} zurückbauen`" @click="askRemoval(e)">Zurückbauen</button>
            </div>
            <!-- Im selben Block kann eine zweite Stufe schon mitgebaut werden. -->
            <div v-if="g.key === 'open' || g.key === 'locked' || block.next" class="foot">
              <span><span class="price">{{ formatNumber(game.extensionPrice(block.next ?? e)) }} Credits</span><br><span class="muted">{{ formatSpan(game.buildSeconds((block.next ?? e).minutes, !!building.allianceId)) }} Bauzeit</span></span>
              <button v-if="editable && block.next" class="btn btn-small btn-primary" :disabled="busy || waiting || !!missing(game.extensionPrice(block.next))" :aria-label="`${block.next.name} bauen`" @click="extend(block.next)">{{ isSeries(block) ? `Stufe ${stage(block, block.next)} bauen` : 'Bauen' }}</button>
              <small v-if="editable && block.next && missing(game.extensionPrice(block.next))" class="short">Dir fehlen {{ formatNumber(missing(game.extensionPrice(block.next))) }} Credits</small>
            </div>
            <button v-if="removable && isSeries(block) && block.last && removing?.key !== block.last.key" class="more" :disabled="busy" @click="askRemoval(block.last)">{{ block.last.name }} zurückbauen</button>
            <div v-if="removing && block.stages.some((s) => s.extension.key === removing!.key)" class="removal" role="alert">
              <p>{{ removing.running ? 'Den Bau abbrechen?' : `„${block.stages.find((s) => s.extension.key === removing!.key)!.extension.name}“ zurückbauen?` }} Du bekommst <strong>{{ formatNumber(removing.refund) }} Credits</strong> zurück{{ removing.running ? ', also alles' : '' }}.</p>
              <button class="btn btn-small btn-primary" :disabled="busy" @click="removeExtension">{{ removing.running ? 'Bau abbrechen' : 'Ja, zurückbauen' }}</button>
              <button class="btn btn-small" :disabled="busy" @click="removing = undefined">Behalten</button>
            </div>
          </li>
        </ul>
      </section>
    </div>
  </div>
</template>

<style scoped>
.expansion, .lists { display: grid; gap: 16px; }
ul { margin: 0; padding: 0; list-style: none; }
p { margin: 0; }
h3 { font-size: 16px; }
h3 .muted { margin-left: 6px; font: 400 13px var(--font-body); }
.head { display: flex; flex-wrap: wrap; gap: 8px 28px; margin: 0; }
dt { color: var(--text-muted); font-size: 12px; }
dd { margin: 0; font-weight: 600; }
.full, .hint, .why, .short { color: var(--fms-3); }
.level { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px 24px; padding: 14px; border: 1px solid var(--line); border-left: 3px solid var(--accent); border-radius: var(--radius); background: var(--surface-2); }
.level-text { display: grid; gap: 8px; flex: 1 1 240px; }
.steps { display: flex; gap: 4px; max-width: 340px; }
/* Je Stufe ein Tor der Fahrzeughalle. */
.steps i { flex: 1; height: 24px; border: 1px solid var(--line); border-radius: 3px 3px 0 0; background: repeating-linear-gradient(var(--surface-3) 0 5px, transparent 5px 6px); }
.steps .done { border-color: var(--accent); background: repeating-linear-gradient(var(--accent) 0 5px, var(--surface-2) 5px 6px); }
.steps .now { border-color: #e0a526; background: repeating-linear-gradient(#e0a526 0 5px, var(--surface-2) 5px 6px); }
.deal { display: grid; gap: 4px; justify-items: end; text-align: right; }
.deal .btn { margin-top: 4px; }
.price { font-weight: 600; font-variant-numeric: tabular-nums; }
.gains { display: flex; flex-wrap: wrap; gap: 5px; }
.gains li { padding: 2px 8px; border-radius: var(--radius); background: var(--surface-3); font-size: 13px; font-weight: 600; }
.filter { display: flex; flex-wrap: wrap; gap: 6px; }
.filter button { padding: 6px 12px; border: 1px solid var(--line); border-radius: var(--radius); background: none; color: var(--text-muted); cursor: pointer; }
.filter [aria-pressed='true'] { border-color: var(--accent); background: var(--surface-3); color: #fff; }
.filter b { margin-left: 4px; }
.lists section { display: grid; gap: 8px; }
.cards-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 270px), 1fr)); gap: 10px; }
.ext { display: flex; flex-direction: column; gap: 8px; padding: 12px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface-2); font-size: 14px; }
.ext > p { color: var(--text-muted); }
.ext > .why { color: var(--fms-3); }
.sum { display: grid; gap: 4px; margin: 0; }
.sum div { display: grid; grid-template-columns: 7.5em 1fr; gap: 8px; align-items: baseline; }
.sum dd { font-size: 13px; }
.ext > .stage-name { color: var(--text); }
.title { display: flex; align-items: center; gap: 10px; font-size: 15px; line-height: 1.25; }
.sign { display: grid; flex: none; place-items: center; width: 34px; height: 34px; border-radius: var(--radius); background: var(--surface-3); }
.open .sign { background: var(--accent); color: #fff; }
.built .sign, .state { color: var(--fms-2); }
.locked .ext { background: none; border-style: dashed; }
.more { align-self: start; padding: 0; border: 0; background: none; color: inherit; text-decoration: underline; cursor: pointer; }
.foot { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 10px; margin-top: auto; padding-top: 10px; border-top: 1px solid var(--line); }
.work { display: grid; gap: 4px; }
.removal { display: flex; flex-wrap: wrap; gap: 8px; padding: 10px; border: 1px solid var(--brand-red); border-radius: var(--radius); }
.removal p { flex-basis: 100%; }
.short { flex-basis: 100%; }
progress { width: 100%; height: 8px; accent-color: #e0a526; }
@media (max-width: 560px) { .deal { justify-items: start; width: 100%; text-align: left; } .deal .btn { width: 100%; } }
</style>
