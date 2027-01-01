<script setup lang="ts">
import { LOOKS } from '@/lib/holidays'
import { computed } from 'vue'
import { useMissionChoices } from '@/lib/missionChoices'
import { formatDuration } from '@/lib/format'
import type { Org } from '@/lib/types'
import { PLACE_GROUPS } from '@/lib/places'
import { WEATHER_LABEL } from '@/lib/weather'
import { ORG_LABEL } from '../content-labels'
import type { MissionContent, MissionSection } from '../types'
import KeyPicker from '../pages/content/KeyPicker.vue'
import CallForm from './CallForm.vue'
import PercentInput from './PercentInput.vue'
import PersonGroupForm from './PersonGroupForm.vue'
import TemplatePicker from './TemplatePicker.vue'
import RequirementsEditor from './RequirementsEditor.vue'

/**
 * Alle Felder einer Einsatzvorlage außer dem Schlüssel. Ändert das übergebene Objekt direkt.
 * `single`: einmaliger Einsatz aus dem Leitstand, ohne Angaben zur zufälligen Entstehung. `major` gilt nur dafür.
 * `community`: von einem Spieler gebaut, ohne Großlagen und Saison. `section`: nur dieser Teil ist zu sehen.
 */
const props = defineProps<{ single?: boolean; major?: boolean; community?: boolean; section?: MissionSection }>()
const shows = (section: MissionSection) => !props.section || props.section === section
const model = defineModel<MissionContent>({ required: true })
const choices = useMissionChoices()
const orgs = Object.entries(ORG_LABEL) as [Org, string][]
/** Eine Großlage eskaliert nur zu einer Großlage und umgekehrt. */
const targets = computed(() => choices.value.templates.filter((t) =>
  t.key !== model.value.key && !!t.major === (props.single ? !!props.major : !!model.value.major)))
const chosenPlaces = computed(() => PLACE_GROUPS.flatMap((g) => g.places).filter((p) => model.value.locationTypes?.includes(p.key))
  .map((p) => p.name).join(', ') || 'keiner gewählt')

function addEscalation() {
  (model.value.escalations ??= []).push({ template: targets.value[0]?.key ?? '', probability: 0.2, afterSeconds: 300 })
}
function addReinforcement() {
  (model.value.reinforcements ??= []).push({
    probability: 0.2, text: '', credits: 0,
    requirements: [{ type: 'vehicle', role: choices.value.roles[0]?.key ?? '', count: 1 }],
  })
}
const EXTRAS = [['TOW', 'Abschleppdienst'], ['PSNV', 'Krisenintervention'], ['CARE', 'Betreuungsdienst'], ['BREATHING', 'Atemschutz-Nachschub']] as const
const weathers = Object.entries(WEATHER_LABEL) as [keyof typeof WEATHER_LABEL, string][]
const stations = computed(() => choices.value.buildings.filter((b) => b.baseSlots !== 0).map((b) => ({ value: b.key, label: b.name })))
const extensions = computed(() => choices.value.buildings.flatMap((t) => t.extensions.map((e) => ({ value: e.key, label: `${t.name}: ${e.name}` }))))
function setUnlock(change: { buildings?: Record<string, number>; anyBuildings?: string[]; vehicles?: number; extensions?: string[] }) {
  model.value.unlock = { ...model.value.unlock, ...change }
}
function setBuilding(key: string, count: number) {
  const buildings = { ...model.value.unlock?.buildings }
  if (count > 0) buildings[key] = count
  else delete buildings[key]
  setUnlock({ buildings })
}
function toggle<K extends 'extras' | 'weather'>(field: K, key: NonNullable<MissionContent[K]>[number]) {
  const before = (model.value[field] ?? []) as (typeof key)[]
  model.value[field] = (before.includes(key) ? before.filter((k) => k !== key) : [...before, key]) as MissionContent[K]
}
/** Bestehende Werte zwischen den Stufen bleiben sichtbar. */
const RATES = [[5, 'selten'], [15, 'normal'], [30, 'oft']] as const
const chosenBuildings = computed(() => Object.entries(model.value.unlock?.buildings ?? {})
  .map(([key, count]) => ({ key, count, name: choices.value.buildings.find((b) => b.key === key)?.name ?? key })))
const freeBuildings = computed(() => choices.value.buildings.filter((b) => b.baseSlots !== 0 && !model.value.unlock?.buildings?.[b.key]))
function addBuilding(event: Event) {
  const select = event.target as HTMLSelectElement
  if (select.value) setBuilding(select.value, 1)
  select.value = ''
}
const numberOf = (event: Event) => (event.target as HTMLInputElement).valueAsNumber || 0
</script>

<template>
  <div class="mission">
    <div v-show="shows('SITUATION')" class="fields">
      <label class="field">Stichwort <input v-model.trim="model.keyword" class="input" maxlength="100" required /></label>
      <label class="field">Organisation <select v-model="model.org" class="input"><option v-for="[key, label] in orgs" :key="key" :value="key">{{ label }}</option></select></label>
      <label v-if="!choices.player" class="field">Credits <input v-model.number="model.credits" class="input" type="number" min="0" required /></label>
      <label class="field">Dauer in Sekunden <input v-model.number="model.durationSeconds" class="input" type="number" min="1" required /><small>{{ formatDuration(model.durationSeconds || 0) }} Arbeit am Einsatzort</small></label>
      <label class="field full">Lagebeschreibung <textarea v-model.trim="model.description" class="input" required /></label>
    </div>
    <RequirementsEditor v-show="shows('NEEDS')" v-model="model.requirements" />
    <PersonGroupForm v-show="shows('PERSONS')" v-model="model.patients" kind="patients" />
    <PersonGroupForm v-show="shows('PERSONS')" v-model="model.prisoners" kind="prisoners" />

    <fieldset v-show="shows('COURSE')">
      <legend>Ablauf</legend>
      <div class="fields">
        <label class="field">Besonderer Ablauf
          <select class="input" :value="model.procedure ?? ''" @change="model.procedure = (($event.target as HTMLSelectElement).value || undefined) as MissionContent['procedure']">
            <option value="">nichts Besonderes</option><option value="CLOSURE">Bahnstrecke sperren</option><option value="SEARCH">Suche</option><option value="BOMB">Sperrkreis, Evakuierung, Entschärfung</option><option value="CHASE">Verfolgung eines flüchtenden Wagens</option><option value="GUARD">Absicherung, bindet Fahrzeuge oft für Stunden</option>
          </select>
        </label>
      </div>
      <p>Willkommene Hilfe, sie bringt zusätzliche Credits:</p>
      <div class="group"><label v-for="[key, label] in EXTRAS" :key="key" class="check"><input type="checkbox" :checked="model.extras?.includes(key)" @change="toggle('extras', key)" /> {{ label }}</label></div>
    </fieldset>

    <CallForm v-if="!single && !model.major" v-show="shows('CALL')" v-model="model.call" :mission="model" />

    <fieldset v-show="shows('COURSE')">
      <legend>Eskalationen</legend>
      <p v-if="choices.player" class="muted">Bleibt Hilfe zu lange aus, wird daraus ein anderer Einsatz.</p>
      <div v-for="(item, i) in model.escalations" :key="i" class="fields entry">
        <TemplatePicker v-model="item.template" class="full" :templates="targets" label="Wird zu" />
        <PercentInput v-model="item.probability" label="Wahrscheinlichkeit" :min="1" />
        <label class="field">Nach Sekunden <input v-model.number="item.afterSeconds" class="input" type="number" min="60" required /></label>
        <button type="button" class="btn btn-small remove" @click="model.escalations?.splice(i, 1)">Entfernen</button>
      </div>
      <button type="button" class="btn btn-small" :disabled="!targets.length" @click="addEscalation">Eskalation hinzufügen</button>
    </fieldset>

    <fieldset v-show="shows('COURSE')">
      <legend>Nachforderungen</legend>
      <p v-if="choices.player" class="muted">Sind alle da, melden sich deine Leute und brauchen noch mehr.</p>
      <div v-for="(item, i) in model.reinforcements" :key="i" class="entry stack">
        <div class="fields">
          <label class="field full">Rückmeldung <input v-model.trim="item.text" class="input" required /></label>
          <PercentInput v-model="item.probability" label="Wahrscheinlichkeit" :min="1" />
          <label v-if="!choices.player" class="field">Zusätzliche Credits <input v-model.number="item.credits" class="input" type="number" min="0" required /></label>
        </div>
        <RequirementsEditor v-model="item.requirements" title="Zusätzliche Anforderungen" />
        <button type="button" class="btn btn-small remove" @click="model.reinforcements?.splice(i, 1)">Nachforderung entfernen</button>
      </div>
      <button type="button" class="btn btn-small" @click="addReinforcement">Nachforderung hinzufügen</button>
    </fieldset>

    <fieldset v-if="!single" v-show="shows('ORIGIN')">
      <legend>Entstehung</legend>
      <div class="fields">
        <label v-if="community" class="field">Häufigkeit
          <select v-model="model.weight" class="input"><option v-for="[value, label] in RATES" :key="value" :value="value">{{ label }}</option><option v-if="!RATES.some(([v]) => v === model.weight)" :value="model.weight">eigener Wert ({{ model.weight }})</option></select>
        </label>
        <template v-else>
          <label class="field">Häufigkeit (Gewicht) <input v-model.number="model.weight" class="input" type="number" min="1" required /></label>
          <label class="field">Saison <input class="input" :value="model.season" placeholder="ganzjährig" list="mission-seasons" @input="model.season = ($event.target as HTMLInputElement).value.trim() || undefined" /></label>
          <datalist id="mission-seasons"><option v-for="look in Object.values(LOOKS).filter((l) => l !== LOOKS.WINTER)" :key="look.name" :value="look.name" /></datalist>
          <p class="muted full">Mit einer Saison entsteht der Einsatz nur, solange ein Event ihn nennt. Heißt sie wie ein Feiertag, zum Beispiel „Silvester“, entsteht er auch an diesem Feiertag.</p>
          <label class="check"><input type="checkbox" :checked="model.major" @change="model.major = ($event.target as HTMLInputElement).checked || undefined" /> Großlage für Verbünde</label>
          <div v-if="model.major" class="field full">
            <label class="check"><input type="checkbox" :checked="!!model.site" @change="model.site = ($event.target as HTMLInputElement).checked ? { name: '', lat: 51.5, lon: 10, km: 5 } : undefined" /> Immer im selben Gebiet</label>
            <div v-if="model.site" class="fields">
              <label class="field">Name des Gebiets <input v-model.trim="model.site.name" class="input" minlength="2" maxlength="60" placeholder="z. B. Chemiepark Marl" required /></label>
              <label class="field">Breite der Mitte <input v-model.number="model.site.lat" class="input" type="number" min="47" max="55.2" step="any" required /></label>
              <label class="field">Länge der Mitte <input v-model.number="model.site.lon" class="input" type="number" min="5.8" max="15.1" step="any" required /></label>
              <label class="field">Umkreis in km <input v-model.number="model.site.km" class="input" type="number" min="1" max="50" step="any" required /></label>
            </div>
            <p class="muted">Die Großlage liegt dann immer in diesem Umkreis, möglichst an einem der gewählten Orte. Ohne Haken wählt der Verbund die Stelle auf der Karte.</p>
          </div>
        </template>
        <label class="field">Ab Fahrzeugen <input class="input" type="number" min="0" :value="model.unlock?.vehicles ?? 0" @change="setUnlock({ vehicles: numberOf($event) || undefined })" /></label>
        <div v-if="community" class="field full">Diese Gebäude muss man haben. Der Einsatz entsteht in ihrer Nähe.
          <div v-for="b in chosenBuildings" :key="b.key" class="building">
            <input class="input" type="number" min="1" max="50" :value="b.count" :aria-label="`Anzahl ${b.name}`" @change="setBuilding(b.key, Math.max(1, numberOf($event)))" />
            <span>{{ b.name }}</span>
            <button type="button" class="btn btn-small" :aria-label="`${b.name} entfernen`" @click="setBuilding(b.key, 0)">✕</button>
          </div>
          <select class="input" aria-label="Gebäude hinzufügen" @change="addBuilding"><option value="">Gebäude hinzufügen …</option><option v-for="b in freeBuildings" :key="b.key" :value="b.key">{{ b.name }}</option></select>
        </div>
        <template v-else>
          <label v-for="type in choices.buildings.filter((b) => b.baseSlots !== 0)" :key="type.key" class="field">Ab Anzahl {{ type.name }}
            <input class="input" type="number" min="0" :value="model.unlock?.buildings?.[type.key] ?? 0" @change="setBuilding(type.key, numberOf($event))" />
          </label>
        </template>
        <KeyPicker class="full" legend="Von diesen Gebäuden genügt eines" :options="stations" :model-value="model.unlock?.anyBuildings" @update:model-value="setUnlock({ anyBuildings: $event })" />
        <KeyPicker class="full" legend="Nur an Wachen mit einer dieser Erweiterungen" :options="extensions" :model-value="model.unlock?.extensions" @update:model-value="setUnlock({ extensions: $event })" />
      </div>
      <div class="group">
        <strong>Nur bei diesem Wetter, ohne Auswahl immer</strong>
        <label v-for="[key, label] in weathers" :key="key" class="check"><input type="checkbox" :checked="model.weather?.includes(key)" @change="toggle('weather', key)" /> {{ label }}</label>
      </div>
      <details class="places">
        <summary>Orte: {{ chosenPlaces }}</summary>
        <div v-for="group in PLACE_GROUPS" :key="group.name" class="group">
          <strong>{{ group.name }}</strong>
          <label v-for="place in group.places" :key="place.key" class="check"><input v-model="model.locationTypes" type="checkbox" :value="place.key" /> {{ place.name }}</label>
        </div>
      </details>
    </fieldset>
  </div>
</template>

<style scoped>
.building { display: flex; align-items: center; gap: 8px; color: var(--text); }
.building input { width: 76px; }
.building span { flex: 1; }
.mission { display: grid; gap: 12px; }
fieldset { min-width: 0; margin: 0; padding: 8px 10px 10px; border: 1px solid var(--line); border-radius: var(--radius); }
legend { padding: 0 5px; font-weight: 600; }
.entry { margin-bottom: 10px; padding-bottom: 10px; border-bottom: 1px solid var(--line); }
.stack { display: grid; gap: 8px; }
.places { margin-top: 10px; }
.places summary { cursor: pointer; font-weight: 600; }
.group { display: flex; flex-wrap: wrap; gap: 4px 14px; margin-top: 10px; }
.group strong { flex-basis: 100%; }
.remove { align-self: end; justify-self: start; }
</style>
