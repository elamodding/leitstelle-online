<script setup lang="ts">
import { computed, ref } from 'vue'
import { formatNumber } from '@/lib/format'
import ConfirmButton from '../../components/ConfirmButton.vue'
import { heapGb, regionLabel, REGIONS } from '../../server'
import type { ServerFacts } from '../../types'

/** Arbeitsspeicher der Dienste und Gebiet der Straßendaten. */
const props = defineProps<{ facts: ServerFacts; busy: boolean }>()
const emit = defineEmits<{ memory: [app: number, routing: number]; region: [url: string] }>()
const app = ref(heapGb(props.facts.appHeap))
const routing = ref(heapGb(props.facts.routingHeap))
const fits = computed(() => app.value >= 1 && routing.value >= 1 && app.value + routing.value < props.facts.ramGb)

const OTHER = 'andere'
const known = REGIONS.some((r) => r.url === props.facts.osmUrl)
const choice = ref(known ? props.facts.osmUrl : OTHER)
const typed = ref(known ? '' : props.facts.osmUrl)
const url = computed(() => (choice.value === OTHER ? typed.value.trim() : choice.value))
const usable = computed(() => /^https:\/\/download\.geofabrik\.de\/[a-z0-9/-]{1,150}-latest\.osm\.pbf$/.test(url.value))
</script>

<template>
  <div class="boxes">
    <section class="box">
      <h2>Arbeitsspeicher</h2>
      <p class="muted">Der Server hat {{ formatNumber(facts.ramGb) }} GB. Datenbank und System brauchen auch etwas, lass einige GB frei.</p>
      <div class="fields">
        <label class="field">Spiel (GB) <input v-model.number="app" class="input" type="number" min="1" :max="facts.ramGb" /></label>
        <label class="field">Routing (GB) <input v-model.number="routing" class="input" type="number" min="1" :max="facts.ramGb" /></label>
      </div>
      <p v-if="!fits" role="status">Zusammen muss das weniger als {{ formatNumber(facts.ramGb) }} GB sein.</p>
      <div class="actions">
        <ConfirmButton title="Speicher ändern" text="Das Spiel startet dafür neu. Startet es mit den neuen Werten nicht, stellt der Server die alten wieder her." :disabled="busy || !fits" @confirm="emit('memory', app, routing)">Übernehmen</ConfirmButton>
      </div>
    </section>
    <section class="box">
      <h2>Gebiet der Straßendaten</h2>
      <p>Zurzeit: {{ regionLabel(facts.osmUrl) }}</p>
      <label class="field">Gebiet
        <select v-model="choice" class="input">
          <option v-for="r in REGIONS" :key="r.url" :value="r.url">{{ r.label }}</option>
          <option :value="OTHER">Anderer Ausschnitt …</option>
        </select>
      </label>
      <label v-if="choice === OTHER" class="field">Adresse von download.geofabrik.de <input v-model="typed" class="input" placeholder="https://download.geofabrik.de/europe/austria-latest.osm.pbf" autocomplete="off" /></label>
      <p class="muted">Außerhalb des Gebiets fahren keine Fahrzeuge. Dort schon gebaute Wachen bleiben stehen, sind dann aber nutzlos.</p>
      <div class="actions">
        <ConfirmButton
          title="Neu importieren" word="STRASSENDATEN" :disabled="busy || !usable"
          :text="`Der Server lädt „${regionLabel(url)}“ und berechnet das Straßennetz. Für ein Bundesland dauert das einige Minuten, für ganz Deutschland bis zu zwei Stunden. Solange ist auch diese Seite nicht erreichbar.`"
          @confirm="emit('region', url)"
        >
          {{ url === facts.osmUrl ? 'Aktualisieren' : 'Gebiet wechseln' }}
        </ConfirmButton>
      </div>
    </section>
  </div>
</template>
