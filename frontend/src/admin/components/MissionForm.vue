<script setup lang="ts">
import { computed } from 'vue'
import type { Org } from '@/lib/types'
import { PLACE_GROUPS } from '@/lib/places'
import { WEATHER_LABEL } from '@/lib/weather'
import { ORG_LABEL } from '../content-labels'
import { useAdmin } from '../store'
import type { MissionContent } from '../types'
import KeyPicker from '../pages/content/KeyPicker.vue'
import CallForm from './CallForm.vue'
import PercentInput from './PercentInput.vue'
import PersonGroupForm from './PersonGroupForm.vue'
import RequirementsEditor from './RequirementsEditor.vue'

/**
 * Alle Felder einer Einsatzvorlage außer dem Schlüssel. Ändert das übergebene Objekt direkt.
 * `single`: einmaliger Einsatz aus dem Leitstand, ohne Angaben zur zufälligen Entstehung. `major` gilt nur dafür.
 */
const props = defineProps<{ single?: boolean; major?: boolean }>()
const model = defineModel<MissionContent>({ required: true })
const admin = useAdmin()
const orgs = Object.entries(ORG_LABEL) as [Org, string][]
/** Eine Großlage eskaliert nur zu einer Großlage und umgekehrt. */
const targets = computed(() => admin.choices?.templates.filter((t) =>
  t.key !== model.value.key && t.major === (props.single ? props.major : !!model.value.major)) ?? [])
const chosenPlaces = computed(() => PLACE_GROUPS.flatMap((g) => g.places).filter((p) => model.value.locationTypes?.includes(p.key))
  .map((p) => p.name).join(', ') || 'keiner gewählt')

function addEscalation() {
  (model.value.escalations ??= []).push({ template: targets.value[0]?.key ?? '', probability: 0.2, afterSeconds: 300 })
}
function addReinforcement() {
  (model.value.reinforcements ??= []).push({
    probability: 0.2, text: '', credits: 0,
    requirements: [{ type: 'vehicle', role: admin.choices?.roles[0]?.key ?? '', count: 1 }],
  })
}
const EXTRAS = [['TOW', 'Abschleppdienst'], ['PSNV', 'Krisenintervention'], ['CARE', 'Betreuungsdienst']] as const
const weathers = Object.entries(WEATHER_LABEL) as [keyof typeof WEATHER_LABEL, string][]
const extensions = computed(() => (admin.choices?.buildingTypes ?? []).flatMap((t) => t.extensions.map((e) => ({ value: e.key, label: `${t.name}: ${e.name}` }))))
function setUnlock(change: { buildings?: Record<string, number>; vehicles?: number; extensions?: string[] }) {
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
const numberOf = (event: Event) => (event.target as HTMLInputElement).valueAsNumber || 0
</script>

<template>
  <div class="mission">
    <div class="fields">
      <label class="field">Stichwort <input v-model.trim="model.keyword" class="input" maxlength="100" required /></label>
      <label class="field">Organisation <select v-model="model.org" class="input"><option v-for="[key, label] in orgs" :key="key" :value="key">{{ label }}</option></select></label>
      <label class="field">Credits <input v-model.number="model.credits" class="input" type="number" min="0" required /></label>
      <label class="field">Dauer in Sekunden <input v-model.number="model.durationSeconds" class="input" type="number" min="1" required /></label>
      <label class="field full">Lagebeschreibung <textarea v-model.trim="model.description" class="input" required /></label>
    </div>
    <RequirementsEditor v-model="model.requirements" />
    <PersonGroupForm v-model="model.patients" kind="patients" />
    <PersonGroupForm v-model="model.prisoners" kind="prisoners" />

    <fieldset>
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

    <CallForm v-if="!single && !model.major" v-model="model.call" :mission="model" />

    <fieldset>
      <legend>Eskalationen</legend>
      <div v-for="(item, i) in model.escalations" :key="i" class="fields entry">
        <label class="field">Wird zu <select v-model="item.template" class="input" required><option v-for="t in targets" :key="t.key" :value="t.key">{{ t.keyword }}</option></select></label>
        <PercentInput v-model="item.probability" label="Wahrscheinlichkeit" :min="1" />
        <label class="field">Nach Sekunden <input v-model.number="item.afterSeconds" class="input" type="number" min="60" required /></label>
        <button type="button" class="btn btn-small remove" @click="model.escalations?.splice(i, 1)">Entfernen</button>
      </div>
      <button type="button" class="btn btn-small" :disabled="!targets.length" @click="addEscalation">Eskalation hinzufügen</button>
    </fieldset>

    <fieldset>
      <legend>Nachforderungen</legend>
      <div v-for="(item, i) in model.reinforcements" :key="i" class="entry stack">
        <div class="fields">
          <label class="field full">Rückmeldung <input v-model.trim="item.text" class="input" required /></label>
          <PercentInput v-model="item.probability" label="Wahrscheinlichkeit" :min="1" />
          <label class="field">Zusätzliche Credits <input v-model.number="item.credits" class="input" type="number" min="0" required /></label>
        </div>
        <RequirementsEditor v-model="item.requirements" title="Zusätzliche Anforderungen" />
        <button type="button" class="btn btn-small remove" @click="model.reinforcements?.splice(i, 1)">Nachforderung entfernen</button>
      </div>
      <button type="button" class="btn btn-small" @click="addReinforcement">Nachforderung hinzufügen</button>
    </fieldset>

    <fieldset v-if="!single">
      <legend>Entstehung</legend>
      <div class="fields">
        <label class="field">Häufigkeit (Gewicht) <input v-model.number="model.weight" class="input" type="number" min="1" required /></label>
        <label class="field">Saison <input class="input" :value="model.season" placeholder="ganzjährig" @input="model.season = ($event.target as HTMLInputElement).value.trim() || undefined" /></label>
        <label class="check"><input type="checkbox" :checked="model.major" @change="model.major = ($event.target as HTMLInputElement).checked || undefined" /> Großlage für Verbünde</label>
        <label class="field">Ab Fahrzeugen <input class="input" type="number" min="0" :value="model.unlock?.vehicles ?? 0" @change="setUnlock({ vehicles: numberOf($event) || undefined })" /></label>
        <label v-for="type in admin.choices?.buildingTypes.filter((t) => t.baseSlots > 0)" :key="type.key" class="field">Ab Anzahl {{ type.name }}
          <input class="input" type="number" min="0" :value="model.unlock?.buildings?.[type.key] ?? 0" @change="setBuilding(type.key, numberOf($event))" />
        </label>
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
