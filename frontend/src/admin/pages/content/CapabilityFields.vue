<script setup lang="ts">
import { computed, ref } from 'vue'
import { useAdmin } from '../../store'
import type { Capabilities } from '@/lib/types'
import { CALLSIGN_GROUPS } from '../../content-labels'
import NumberField from './NumberField.vue'

/** Fähigkeiten außer den Funktionen: Name und Zahl, z. B. water 2000. */
const FIXED = new Set(['roles', 'untrainedRoles', 'air', 'speedKmh', 'callsign', 'starter', 'horn', 'category'])
/** Fähigkeiten mit fester Bedeutung im Spiel. */
const NAMES: Record<string, string> = { water: 'Wassertank in Litern (water)', pump: 'Pumpenleistung in l/min (pump)',
  foam: 'Schaummittel in Litern (foam)', powder: 'Löschpulver in Kilogramm (powder)', co2: 'Kohlendioxid in Kilogramm (co2)',
  search: 'Suchleistung (search)', tow: 'Plätze zum Abschleppen (tow)', care: 'Betreuungsplätze (care)', evac: 'Plätze zur Evakuierung (evac)', meals: 'Warme Mahlzeiten (meals)', drinkwater: 'Trinkwasser in Litern (drinkwater)',
  fuel: 'Kraftstoff in Litern (fuel)', bridge: 'Brücke in Metern (bridge)', checkpoint: 'Kann eine Kontrollstelle einrichten (checkpoint)', waterBonus: 'Mehr Löschwasser in Prozent (waterBonus)', load: 'Ladefläche für Rollcontainer (load)',
  topSpeed: 'Höchsttempo mit Sonderrechten in km/h, sonst gilt das der Größenklasse (topSpeed)',
  refitTank: 'Umrüsten: Löschwasser höchstens so viel Prozent mehr (refitTank)', refitPump: 'Umrüsten: Pumpenleistung höchstens so viel Prozent mehr (refitPump)',
  refitLoad: 'Umrüsten: Ladefläche höchstens so viel Prozent mehr (refitLoad)', refitSpeed: 'Umrüsten: Tempo höchstens so viel Prozent mehr (refitSpeed)',
  treatmentPlaces: 'Plätze auf dem Behandlungsplatz, den es aufbauen kann (treatmentPlaces)',
  persons: 'Patienten oder Gefangene gleichzeitig (persons)', droneSeats: 'Plätze neben der Drohne, dann ist sie beim Alarmieren abwählbar (droneSeats)', order: 'Platz in der Kaufübersicht (order), kleine Zahlen zuerst' }
/** `equipment`: ohne Angaben, die es nur bei Fahrzeugen gibt. */
defineProps<{ equipment?: boolean }>()
const data = defineModel<Capabilities>({ required: true })
const admin = useAdmin()
const name = ref('')
const keys = computed(() => Object.keys(data.value).filter((k) => !FIXED.has(k)))
const all = computed(() => [...(admin.choices?.vehicleTypes ?? []), ...(admin.choices?.equipmentTypes ?? [])])
const known = computed(() => [...new Set([...Object.keys(NAMES), ...all.value.flatMap((t) => Object.keys(t.capabilities))])].filter((k) => !FIXED.has(k)))
const categories = computed(() => [...new Set(all.value.map((t) => t.capabilities.category).filter((c) => !!c))])

function setAirborne(airborne: boolean) {
  if (airborne) Object.assign(data.value, { air: true, speedKmh: 220 })
  else {
    delete data.value.air
    delete data.value.speedKmh
  }
}

function setStarter(on: boolean) {
  if (on) data.value.starter = true
  else delete data.value.starter
}

const amount = (key: string) => data.value[key] as number | undefined

function setText(key: 'callsign' | 'horn' | 'category', value: string) {
  if (value) data.value[key] = value
  else delete data.value[key]
}

function add() {
  const key = name.value.trim()
  if (!key || FIXED.has(key) || key in data.value) return
  data.value[key] = 1
  name.value = ''
}
</script>

<template>
  <h3>Fähigkeiten</h3>
  <div class="actions">
    <label v-if="!equipment" class="check"><input type="checkbox" :checked="data.air === true" @change="setAirborne(($event.target as HTMLInputElement).checked)" /> Luftfahrzeug, fliegt in gerader Linie</label>
    <label v-if="!equipment" class="check"><input type="checkbox" :checked="data.starter === true" @change="setStarter(($event.target as HTMLInputElement).checked)" /> Als erstes Fahrzeug beim Bau wählbar</label>
    <NumberField v-if="data.air" :model-value="amount('speedKmh')" label="Fluggeschwindigkeit in km/h" :min="50" @update:model-value="data.speedKmh = $event" />
    <label class="field">Kategorie in der Kaufübersicht
      <input class="input" list="vehicle-categories" maxlength="60" :value="data.category ?? ''" @change="setText('category', ($event.target as HTMLInputElement).value.trim())" />
    </label>
    <datalist id="vehicle-categories"><option v-for="c in categories" :key="c" :value="c" /></datalist>
    <label v-if="!equipment" class="field">Funkrufname nach Muster für
      <select class="input" :value="data.callsign ?? ''" @change="setText('callsign', ($event.target as HTMLSelectElement).value)">
        <option value="">die Organisation</option>
        <option v-for="(label, key) in CALLSIGN_GROUPS" :key="key" :value="key">{{ label }}</option>
      </select>
    </label>
    <label v-if="!equipment" class="field">Horn auf der Karte
      <select class="input" :value="data.horn ?? ''" @change="setText('horn', ($event.target as HTMLSelectElement).value)">
        <option value="">Automatisch</option>
        <option value="air">Presslufthorn</option>
        <option value="electric">E-Horn</option>
        <option value="mixed">E-Horn, an Kreuzungen Presslufthorn</option>
      </select>
    </label>
  </div>
  <div v-for="key in keys" :key="key" class="actions">
    <NumberField :model-value="amount(key)" :label="NAMES[key] ?? key" step="any" @update:model-value="data[key] = $event" />
    <button type="button" class="btn btn-small" :aria-label="`${key} entfernen`" @click="delete data[key]">Entfernen</button>
  </div>
  <div class="actions">
    <label class="field">Neue Fähigkeit
      <input v-model="name" class="input" list="capability-keys" @keydown.enter.prevent="add" />
    </label>
    <datalist id="capability-keys"><option v-for="key in known" :key="key" :value="key" /></datalist>
    <button type="button" class="btn btn-small" :disabled="!name.trim()" @click="add">Hinzufügen</button>
  </div>
</template>
