<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame } from '@/game'
import { packDrafts, useGraphics } from '@/graphics'
import { api } from '@/lib/api'
import { imageUrl, mergePacks, type PackState } from '@/lib/graphics'
import { ORG_NAMES } from '@/lib/orgs'
import type { EquipmentLook, ImageKind, OwnPack, SharedPack, PackContent, Picture, VehicleLook } from '@/lib/types'
import ImagePicker from './ImagePicker.vue'
import LightEditor from './LightEditor.vue'
import MapTrial from './MapTrial.vue'
import MotionEditor from './MotionEditor.vue'
import RigPreview from './RigPreview.vue'
import SeatControls from './SeatControls.vue'
import SeatEditor from './SeatEditor.vue'
import TuneEditor from './TuneEditor.vue'

/** Bearbeitet ein Grafikpack, das eigene oder das eines anderen, an dem man mitarbeitet: Fahrzeuge mit Blaulicht, Anhänger, Abrollbehälter, Symbole und Banner. */
const props = defineProps<{ pack: OwnPack | SharedPack }>()
const emit = defineEmits<{ back: [] }>()
const dirty = defineModel<boolean>('dirty', { required: true })
type Area = 'vehicles' | 'equipment' | 'icons' | 'banners'
type View = keyof VehicleLook
const AREAS: { key: Area; label: string }[] = [
  { key: 'vehicles', label: 'Fahrzeuge' }, { key: 'equipment', label: 'Anhänger und Abrollbehälter' }, { key: 'icons', label: 'Symbole auf der Karte' }, { key: 'banners', label: 'Banner der Wachen' },
]
const VIEWS: { key: View; label: string; hint: string }[] = [
  { key: 'side', label: 'Von der Seite', hint: 'Steht im Fahrzeugfenster und beim Kauf. Auf der Karte steht das Fahrzeug aufrecht und schaut in Fahrtrichtung.' },
  { key: 'top', label: 'Von oben', hint: 'Dreht sich auf der Karte mit der Straße. Die Front zeigt auf dem Bild nach oben.' },
]

const EQUIPMENT_HINTS: Record<View, Record<'TRAILER' | 'CONTAINER', string>> = {
  side: {
    TRAILER: 'Steht beim Kauf und in der Wache. Auf der Karte hängt er so hinter Fahrzeugen, die von der Seite zu sehen sind.',
    CONTAINER: 'Steht beim Kauf und in der Wache. Auf der Karte liegt er so auf Fahrzeugen, die von der Seite zu sehen sind.',
  },
  top: {
    TRAILER: 'Läuft auf der Karte hinter dem Zugfahrzeug her und schwenkt in Kurven aus. Die Deichsel zeigt auf dem Bild nach oben.',
    CONTAINER: 'Dreht sich auf der Karte mit dem Fahrzeug. Der Bügel für den Haken zeigt auf dem Bild nach oben.',
  },
}

const game = useGame()
const { overview, busy, imagesFor, run } = useGraphics()
const shared = computed(() => 'authorId' in props.pack)
const copy = <T,>(value: T) => JSON.parse(JSON.stringify(value)) as T
const stand = (pack: OwnPack | SharedPack) => copy({ name: pack.name, description: pack.description, content: pack.content, updatedAt: pack.updatedAt })
const draft = packDrafts.get(props.pack.id)
/** Stand auf dem Server, auf dem die Änderungen hier beruhen. */
let base: PackState & { updatedAt: string } = draft?.base ?? stand(props.pack)
const name = ref(draft?.name ?? props.pack.name)
const description = ref(draft?.description ?? props.pack.description)
const content = ref<PackContent>(draft?.content ?? copy(props.pack.content))
const state = () => ({ name: name.value, description: description.value, content: content.value })
if (draft) dirty.value = true
watch([name, description, content], () => {
  dirty.value = true
  packDrafts.set(props.pack.id, { ...state(), base })
}, { deep: true, flush: 'sync' })
/** Frühere und zurückgenommene Stände. Jede Änderung ersetzt den Inhalt ganz, deshalb genügt es, ihn aufzuheben. */
const past = ref<PackContent[]>([])
const future = ref<PackContent[]>([])
const MAX_STEPS = 50
const EMPTY: PackState = { name: '', description: '', content: { vehicles: {}, equipment: {}, icons: {}, banners: {} } }
let changedAt = 0
let travelling = false
watch(content, (_, before) => {
  if (travelling) return
  // Ein Zug am Regler ist ein Schritt.
  if (Date.now() - changedAt > 700) past.value = [...past.value, before].slice(-MAX_STEPS)
  changedAt = Date.now()
  future.value = []
}, { flush: 'sync' })
function travel(from: typeof past, to: typeof past) {
  const next = from.value.at(-1)
  if (!next) return
  from.value = from.value.slice(0, -1)
  to.value = [...to.value, content.value]
  // Inzwischen gelöschte Bilder nähme der Server nicht mehr an.
  replace(mergePacks(EMPTY, { ...EMPTY, content: copy(next) }, EMPTY, usable()).content)
}
/** Bilder, die es für dieses Pack noch gibt. */
function usable() {
  const ids = new Set(imagesFor(props.pack.id).map((i) => i.id))
  return (image: string) => ids.has(image)
}
const undo = () => travel(past, future)
const redo = () => travel(future, past)
function replace(next: PackContent) {
  travelling = true
  content.value = next
  travelling = false
  changedAt = 0
}
const area = ref<Area>('vehicles')
const query = ref('')
const onlyDesigned = ref(false)
/** Gewählt in den Bereichen mit Bildern, jeder merkt sich seine Auswahl. */
const keys = ref({ vehicles: Object.keys(props.pack.content.vehicles)[0] ?? '', equipment: Object.keys(props.pack.content.equipment)[0] ?? '' })
/** Fahrzeuge oder Ausrüstung, je nach Bereich. */
const section = computed(() => (area.value === 'equipment' ? 'equipment' : 'vehicles'))
const chosen = computed(() => keys.value[section.value])
const view = ref<View>('side')
const picking = ref<{ kind: ImageKind; title: string; use: (id: string) => void }>()

const without = <T,>(entries: Record<string, T>, key: string) => Object.fromEntries(Object.entries(entries).filter(([k]) => k !== key)) as Record<string, T>
const matches = (text: string) => text.toLowerCase().includes(query.value.trim().toLowerCase())
const vehicles = computed(() => game.vehicleTypes.filter((t) => (t.active || content.value.vehicles[t.key])
  && matches(`${t.shortName} ${t.name}`) && (!onlyDesigned.value || content.value.vehicles[t.key])))
const equipment = computed(() => game.equipmentTypes.filter((t) => t.kind !== 'MODULE' && (t.active || content.value.equipment[t.key])
  && matches(`${t.shortName} ${t.name}`) && (!onlyDesigned.value || content.value.equipment[t.key])))
const groups = computed(() => (section.value === 'equipment'
  ? [{ label: 'Anhänger', types: equipment.value.filter((t) => t.kind === 'TRAILER') }, { label: 'Abrollbehälter', types: equipment.value.filter((t) => t.kind === 'CONTAINER') }]
  : Object.entries(ORG_NAMES).map(([org, label]) => ({ label, types: vehicles.value.filter((t) => t.org === org) }))).filter((g) => g.types.length))
const buildings = computed(() => game.buildingTypes.filter((t) => matches(t.name)))
const gear = computed(() => (section.value === 'equipment' ? game.equipmentTypes.find((t) => t.key === chosen.value) : undefined))
const gearKind = computed(() => (gear.value?.kind === 'CONTAINER' ? 'CONTAINER' : 'TRAILER'))
const selected = computed(() => gear.value ?? (section.value === 'vehicles' ? game.vehicleTypes.find((t) => t.key === chosen.value) : undefined))
/** Hubschrauber bewegen sich im Flug. */
const aircraft = computed(() => (section.value === 'vehicles' ? game.vehicleTypes.find((t) => t.key === chosen.value && t.capabilities.air) : undefined))
const look = computed<VehicleLook & Partial<EquipmentLook>>(() => content.value[section.value][chosen.value] ?? {})
const gearLook = computed(() => (gear.value ? content.value.equipment[gear.value.key] : undefined))
/** Für die Probefahrt, was im Pack gestaltet ist zuerst. */
const carriers = computed(() => game.vehicleTypes.filter((t) => t.active && gear.value?.carriers.includes(t.key))
  .map((type) => ({ type, look: content.value.vehicles[type.key] })).sort((a, b) => Number(!!b.look) - Number(!!a.look)))
const hint = computed(() => (gear.value ? EQUIPMENT_HINTS[view.value][gearKind.value] : VIEWS.find((v) => v.key === view.value)!.hint))
const picture = computed(() => look.value[view.value])
/** Andere Bilder derselben Ansicht, deren Einstellungen sich übernehmen lassen. */
const others = computed(() => Object.entries(content.value[section.value] as Record<string, VehicleLook>).flatMap(([key, l]) => {
  const other = l[view.value]
  return key !== chosen.value && other ? [{ name: [...game.vehicleTypes, ...game.equipmentTypes].find((t) => t.key === key)?.shortName ?? key, picture: other }] : []
}))

function setPicture(next: Picture | undefined) {
  const entries = content.value[section.value] as Record<string, VehicleLook>
  const rest = without(entries, chosen.value)
  const changed = { ...(gear.value ? { shift: 0, sideShift: 0, lift: 0, aside: 0 } : {}), ...look.value, [view.value]: next }
  content.value = { ...content.value, [section.value]: changed.side || changed.top ? { ...rest, [chosen.value]: changed } : rest }
}
function move(part: Partial<EquipmentLook>) {
  if (gear.value && gearLook.value) content.value = { ...content.value, equipment: { ...content.value.equipment, [gear.value.key]: { ...gearLook.value, ...part } } }
}
const onMap = ref(false)
/** Was das gewählte Fahrzeug ziehen oder tragen kann, Gestaltetes zuerst. */
const loads = computed(() => (gear.value ? [{ type: gear.value, look: gearLook.value }] : game.equipmentTypes.filter((t) => t.active && t.kind !== 'MODULE' && t.carriers.includes(chosen.value))
  .map((type) => ({ type, look: content.value.equipment[type.key] })).sort((a, b) => Number(!!b.look) - Number(!!a.look))))
const drivers = computed(() => {
  const own = game.vehicleTypes.find((t) => t.key === chosen.value)
  return gear.value ? carriers.value : own ? [{ type: own, look: content.value.vehicles[own.key] }] : []
})
function pickVehicle() {
  picking.value = {
    kind: 'VEHICLE', title: `${selected.value?.shortName}: ${view.value === 'side' ? 'von der Seite' : 'von oben'}`,
    use: (id) => {
      const image = imagesFor(props.pack.id).find((i) => i.id === id)
      const ratio = image ? Math.round((image.height / image.width) * 10_000) / 10_000 : 0.5
      setPicture({ right: false, size: 1, cycle: 1200, lights: [], ...picture.value, image: id, ratio })
    },
  }
}
function setSymbol(kind: 'icons' | 'banners', key: string, id: string | undefined) {
  const rest = without(content.value[kind], key)
  content.value = { ...content.value, [kind]: id ? { ...rest, [key]: id } : rest }
}
const pickSymbol = (kind: 'icons' | 'banners', key: string, title: string) =>
  (picking.value = { kind: kind === 'icons' ? 'ICON' : 'BANNER', title, use: (id) => setSymbol(kind, key, id) })
function picked(id: string) {
  picking.value?.use(id)
  picking.value = undefined
}
const latest = () => [...overview.value?.packs ?? [], ...overview.value?.shared ?? []].find((p) => p.id === props.pack.id)
function adopt(next: PackState, server: OwnPack | SharedPack) {
  base = stand(server)
  name.value = next.name
  description.value = next.description
  replace(copy(next.content))
}
/** Hat inzwischen jemand anderes gespeichert, kommen dessen Änderungen dazu. */
async function refresh() {
  if (!await run(api.graphics)) return false
  const newest = latest()
  if (!newest) {
    game.toast('Dieses Pack gibt es nicht mehr, oder du arbeitest nicht mehr daran mit.', 'error')
    return false
  }
  if (newest.updatedAt !== base.updatedAt) {
    adopt(mergePacks(base, copy(state()), newest, usable()), newest)
    // Der Inhalt enthält jetzt auch Änderungen anderer, ein Schritt zurück nähme sie mit weg.
    past.value = future.value = []
  }
  return true
}
async function save() {
  if (!await refresh()) return
  const sent = copy(state())
  if (!await run(() => api.savePack(props.pack.id, { name: name.value.trim(), description: description.value.trim(), content: content.value, base: base.updatedAt }))) return
  // Was während des Speicherns dazukam, bleibt offen.
  const done = JSON.stringify(state()) === JSON.stringify(sent)
  const saved = latest()
  // Der Server rundet Werte. Ohne seine Fassung sähe später alles nach einer eigenen Änderung aus.
  if (saved) adopt(mergePacks(sent, copy(state()), saved), saved)
  if (done) {
    dirty.value = false
    packDrafts.delete(props.pack.id)
  } else {
    packDrafts.set(props.pack.id, { ...state(), base })
  }
  game.toast('Grafikpack gespeichert', 'success')
}
</script>

<template>
  <div class="editor">
    <form class="head" @submit.prevent="save">
      <button type="button" class="btn" @click="emit('back')">Zurück</button>
      <label>Name <input v-model="name" class="input" maxlength="40" required /></label>
      <label class="long">Beschreibung <input v-model="description" class="input" maxlength="300" placeholder="Steht in der Galerie, falls du das Pack teilst" /></label>
      <button type="button" class="btn" :disabled="!past.length" @click="undo">Rückgängig</button>
      <button type="button" class="btn" :disabled="!future.length" @click="redo">Wiederholen</button>
      <button class="btn btn-primary" :disabled="busy || !dirty || !name.trim()">Speichern</button>
    </form>
    <nav class="tabs" aria-label="Bereiche des Packs">
      <button v-for="a in AREAS" :key="a.key" :aria-current="area === a.key" @click="area = a.key">{{ a.label }} ({{ Object.keys(content[a.key]).length }})</button>
    </nav>

    <div v-if="area === 'vehicles' || area === 'equipment'" class="vehicles">
      <aside>
        <input v-model="query" class="input" type="search" :placeholder="area === 'equipment' ? 'Anhänger oder Behälter suchen' : 'Fahrzeug suchen'" aria-label="Liste durchsuchen" />
        <label class="check"><input v-model="onlyDesigned" type="checkbox" /> nur gestaltete</label>
        <div class="list">
          <template v-for="g in groups" :key="g.label">
            <h4>{{ g.label }}</h4>
            <button v-for="t in g.types" :key="t.key" :aria-current="t.key === chosen" :title="t.name" @click="keys[section] = t.key">
              {{ t.shortName }}<span v-if="content[section][t.key]" class="mark">gestaltet</span>
            </button>
          </template>
          <p v-if="!groups.length" class="empty">Nichts gefunden.</p>
        </div>
      </aside>
      <section v-if="selected">
        <h3>{{ selected.shortName }} <span class="muted">{{ selected.name }}</span></h3>
        <div class="views" role="group" aria-label="Ansicht">
          <button v-for="v in VIEWS" :key="v.key" class="btn" :class="{ 'btn-primary': view === v.key }" :aria-pressed="view === v.key" @click="view = v.key">{{ v.label }}{{ look[v.key] ? '' : ' (leer)' }}</button>
          <template v-if="picture">
            <button class="btn" @click="pickVehicle">Bild tauschen</button>
            <button class="btn" @click="setPicture(undefined)">Ansicht entfernen</button>
          </template>
          <button v-if="(look.side || look.top) && drivers.length" class="btn" @click="onMap = true">Auf der Karte ansehen</button>
        </div>
        <p class="muted">{{ hint }}</p>
        <template v-if="gear">
          <h4>Probefahrt</h4>
          <RigPreview :type="gear" :look="gearLook" :carriers="carriers" />
          <template v-if="gearLook && picture">
            <h4>Größe und Sitz</h4>
            <SeatEditor :key="chosen + view" :type="gear" :look="gearLook" :view="view" :carriers="carriers" @change="move" />
          </template>
        </template>
        <template v-if="picture">
          <h4>Form und Farben</h4>
          <TuneEditor :key="section + chosen + view" :model-value="picture" :view="view" :others="others" :equipment="gear && gearKind" @update:model-value="setPicture" />
          <h4>Leuchten</h4>
          <LightEditor :key="section + chosen + view" :model-value="picture" :view="view" :others="others" :equipment="gear && gearKind" @update:model-value="setPicture" />
          <MotionEditor v-if="aircraft" :key="chosen + view" :model-value="picture" :type="aircraft" :view="view" :others="others" @update:model-value="setPicture" @pick="(title, use) => (picking = { kind: 'VEHICLE', title, use })" />
        </template>
        <div v-else class="blank"><button class="btn btn-primary" @click="pickVehicle">Bild auswählen</button></div>
      </section>
      <p v-else class="empty">Wähle links aus, was du gestalten möchtest.</p>
    </div>
    <div v-else class="symbols">
      <input v-model="query" class="input" type="search" placeholder="Gebäude suchen" aria-label="Gebäude suchen" />
      <p class="muted">{{ area === 'icons' ? 'Gilt für alle deine Gebäude dieser Art. Ein Symbol für eine einzelne Wache stellst du in ihrem Fenster unter „Gestaltung“ ein.' : 'Das Banner steht oben im Fenster aller Gebäude dieser Art. Einzelne Wachen bekommen ihr eigenes unter „Gestaltung“.' }}</p>
      <ul :class="area">
        <li v-for="t in buildings" :key="t.key">
          <strong>{{ t.name }}</strong>
          <img v-if="content[area][t.key]" :src="imageUrl(content[area][t.key]!)" alt="" />
          <span v-else class="muted none">wie mitgeliefert</span>
          <div class="views">
            <button class="btn btn-small" @click="pickSymbol(area, t.key, t.name)">Auswählen</button>
            <button v-if="content[area][t.key]" class="btn btn-small" @click="setSymbol(area, t.key, undefined)">Entfernen</button>
          </div>
        </li>
      </ul>
    </div>
    <MapTrial v-if="onMap && selected" :key="section + chosen" :title="`${selected.shortName} auf der Karte`" :vehicles="drivers" :gears="loads" :bare="!gear" @close="onMap = false">
      <SeatControls v-if="gear && gearLook && picture" :look="gearLook" :view="view" :trailer="gearKind === 'TRAILER'" @change="move" />
    </MapTrial>
    <ImagePicker v-if="picking" :kind="picking.kind" :title="picking.title" :pack="pack.id" :shared="shared" @close="picking = undefined" @pick="picked" />
  </div>
</template>

<style scoped>
.editor { display: flex; flex-direction: column; height: 100%; }
.head { display: flex; flex-wrap: wrap; align-items: end; gap: 10px; padding: 12px 14px; }
.head label { display: grid; gap: 3px; }
.head .long { flex: 1 1 220px; }
.tabs { display: flex; padding: 0 14px; overflow-x: auto; border-bottom: 1px solid var(--line); }
.tabs button { flex: none; padding: 9px 12px; background: none; border: 0; border-bottom: 3px solid transparent; color: var(--text-muted); }
.tabs button[aria-current='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.vehicles { flex: 1; min-height: 0; display: grid; grid-template-columns: 230px minmax(0, 1fr); }
aside { display: flex; flex-direction: column; gap: 8px; min-height: 0; padding: 12px; border-right: 1px solid var(--line); }
.list { flex: 1; min-height: 0; overflow: auto; }
.list button { display: flex; justify-content: space-between; gap: 6px; width: 100%; padding: 6px 8px; background: none; border: 0; border-radius: var(--radius); text-align: left; }
.list button:hover { background: var(--surface-3); }
.list button[aria-current='true'] { background: var(--surface-3); color: #fff; font-weight: 600; }
h4 { margin: 10px 0 4px; color: var(--text-muted); }
.mark { color: #69db7c; font-size: 11px; font-weight: 400; }
.check { display: flex; align-items: center; gap: 6px; }
section { display: grid; gap: 10px; align-content: start; padding: 14px; overflow: auto; }
h3 .muted { font: 400 13px var(--font-body); margin-left: 6px; }
.views { display: flex; flex-wrap: wrap; gap: 6px; }
.blank { display: grid; place-items: center; min-height: 220px; border: 2px dashed var(--line); border-radius: var(--radius); }
.symbols { display: grid; gap: 12px; padding: 14px; overflow: auto; }
.symbols > .input { max-width: 320px; }
ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); gap: 10px; margin: 0; padding: 0; list-style: none; }
ul.banners { grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); }
li { display: grid; gap: 8px; align-content: space-between; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); }
li img, .none { height: 56px; }
li img { max-width: 100%; object-fit: contain; }
.banners li img { width: 100%; object-fit: cover; }
@media (max-width: 900px) {
  .editor { height: auto; }
  .vehicles { grid-template-columns: minmax(0, 1fr); }
  aside { border: 0; border-bottom: 1px solid var(--line); }
  .list { max-height: 30vh; }
}
</style>
