<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '../../api'
import SaveBar from '../../components/SaveBar.vue'
import RightBox from '../../components/RightBox.vue'
import { changedCodes, example, groupOf, preview } from '../../callsigns'
import type { VehicleData } from '../../content'
import { CALLSIGN_GROUPS, ORG_LABEL } from '../../content-labels'
import { useAdmin } from '../../store'
import type { CallsignScheme, CallsignWord } from '../../types'
import { useUnsaved } from '../../unsaved'

/** Neben den Organisationen haben manche Einheiten und die Hubschrauber eigene Muster. */
const GROUPS = { ...ORG_LABEL, ...CALLSIGN_GROUPS }
type Group = keyof typeof GROUPS

const admin = useAdmin()
const schemes = ref<CallsignScheme[]>([])
const standards = ref<CallsignScheme[]>([])
const types = ref<VehicleData[]>([])
const key = ref('')
const draft = ref<Partial<Record<Group, string>>>({})
const draftCodes = ref<Record<string, string>>({})
const draftWords = ref<CallsignScheme['words']>({})
const group = ref<Group>('fire')
const search = ref('')
const busy = ref(false)
const scheme = computed(() => schemes.value.find((s) => s.key === key.value))
const standard = computed(() => standards.value.find((s) => s.key === key.value))
const patterns = computed(() => ({ ...scheme.value?.patterns, ...draft.value }) as CallsignScheme['patterns'])
const codes = computed(() => ({ ...scheme.value?.codes, ...draftCodes.value }))
const changed = computed(() => Object.entries(draft.value).some(([org, p]) => p !== scheme.value?.patterns[org as Group])
  || changedCodes(scheme.value?.codes ?? {}, codes.value).length > 0
  || Object.entries(draftWords.value).some(([org, list]) => JSON.stringify(list) !== JSON.stringify(scheme.value?.words[org as Group] ?? [])))
const words = computed(() => ({ ...scheme.value?.words, ...draftWords.value }))
const wordList = computed(() => words.value[group.value] ?? [])
const shown = computed(() => {
  const words = search.value.toLowerCase().split(/\s+/).filter(Boolean)
  return types.value.filter((t) => (words.length ? words.every((w) => `${t.name} ${t.shortName}`.toLowerCase().includes(w)) : groupOf(t) === group.value))
    .sort((a, b) => codeOf(a).localeCompare(codeOf(b), 'de', { numeric: true }) || a.name.localeCompare(b.name, 'de'))
})
const codeOf = (type: VehicleData) => scheme.value?.codes[type.key] || type.radioCode
useUnsaved(() => changed.value)

onMounted(async () => {
  const [found, vehicles] = await Promise.all([admin.attempt(adminApi.callsigns), admin.attempt(() => adminApi.content('vehicle-types'))])
  schemes.value = found?.schemes ?? []
  standards.value = found?.standards ?? []
  types.value = (vehicles ?? []).map((v) => v.data as VehicleData)
  key.value = schemes.value[0]?.key ?? ''
})
function discard() {
  draft.value = {}
  draftCodes.value = {}
  draftWords.value = {}
}
/** Übernimmt die Vorlage in die Felder, gespeichert wird erst mit „Speichern“. */
function toStandard() {
  if (!standard.value || !scheme.value) return
  draft.value = { ...standard.value.patterns }
  draftCodes.value = { ...Object.fromEntries(Object.keys(scheme.value.codes).map((k) => [k, ''])), ...standard.value.codes }
  draftWords.value = { ...Object.fromEntries(Object.keys(scheme.value.words).map((k) => [k, []])), ...standard.value.words }
}
function changeWords(list: CallsignWord[]) {
  draftWords.value = { ...draftWords.value, [group.value]: list }
}
/** Ein anderer Ort liegt woanders, der Server sucht ihn beim Speichern neu. */
const setPlace = (i: number, place: string) => changeWords(wordList.value.map((w, k) => (k === i ? { place, word: w.word } : w)))
const setWord = (i: number, word: string) => changeWords(wordList.value.map((w, k) => (k === i ? { ...w, word } : w)))
async function save() {
  busy.value = true
  const result = await admin.attempt(() => adminApi.saveCallsigns(key.value, patterns.value, codes.value, words.value))
  busy.value = false
  if (!result) return
  schemes.value = result.schemes
  discard()
  admin.notify('Funkrufnamen gespeichert')
}
async function renumber() {
  if (!confirm('Die Funkrufnamen aller Spieler nach den gespeicherten Regeln neu vergeben? Namen, die Spieler selbst geschrieben haben, bleiben.')) return
  busy.value = true
  const result = await admin.attempt(adminApi.renumberCallsigns)
  busy.value = false
  if (result) admin.notify(result.changed === 1 ? '1 Fahrzeug heißt jetzt anders' : `${result.changed} Fahrzeuge heißen jetzt anders`)
}
</script>

<template>
  <form v-if="scheme" class="stack" @submit.prevent="save">
    <section class="box">
      <label class="field">Bundesland
        <select v-model="key" class="input" :disabled="changed" @change="discard"><option v-for="s in schemes" :key="s.key" :value="s.key">{{ s.name }}</option></select>
        <small v-if="changed">Speichere oder verwirf unten zuerst deine Änderungen.</small>
      </label>
      <RightBox right="CONTENT_TEXTS">
      <div class="actions">
        <button type="button" class="btn" :disabled="busy" @click="toStandard">Vorlage dieses Landes einsetzen</button>
        <button type="button" class="btn" :disabled="busy || changed" @click="renumber">Für alle Spieler neu vergeben</button>
      </div>
      </RightBox>
      <p class="muted">Änderungen gelten für neue Fahrzeuge. „Für alle Spieler neu vergeben“ benennt auch die vorhandenen um, außer den Namen, die Spieler selbst geschrieben haben. Beim THW ändert sich dabei nichts.</p>
    </section>

    <section class="box">
      <h2>Kennung je Fahrzeugtyp</h2>
      <p class="muted">Diese Zahl steht im Funkrufnamen für <code>{kennung}</code>. Länder ohne Kennzahlen sagen den Fahrzeugtyp an, dort ersetzt der Eintrag <code>{typ}</code>. Ist ein Feld leer, gilt die allgemeine Funkkennung aus „Inhalte“ → „Fahrzeuge“.</p>
      <div class="filters">
        <select v-model="group" class="input" aria-label="Bereich" :disabled="!!search"><option v-for="(label, org) in GROUPS" :key="org" :value="org">{{ label }}</option></select>
        <input v-model="search" class="input" type="search" placeholder="Fahrzeug, zum Beispiel „HLF 20“" aria-label="Fahrzeug suchen" />
      </div>
      <div class="scroll">
        <table class="table">
          <thead><tr><th>Fahrzeug</th><th>Kennung</th><th>So klingt es</th></tr></thead>
          <tbody>
            <tr v-for="t in shown" :key="t.key">
              <td>{{ t.shortName }} <small class="muted">{{ t.name }}</small></td>
              <td><input class="input code" :disabled="!admin.can('CONTENT_TEXTS')" :value="codes[t.key] ?? ''" :placeholder="t.radioCode" maxlength="20" :aria-label="`Kennung ${t.shortName}`" @input="draftCodes = { ...draftCodes, [t.key]: ($event.target as HTMLInputElement).value }" /></td>
              <td>{{ preview({ patterns, codes, words }, t) }}</td>
            </tr>
          </tbody>
        </table>
        <p v-if="!shown.length" class="muted">Dazu gibt es keine Fahrzeuge.</p>
      </div>
    </section>

    <section class="box">
      <h2>Kennwörter nach Ort</h2>
      <p class="muted">Steht im Aufbau <code>{kennwort}</code>, nimmt jede Wache das Kennwort des nächsten Orts aus dieser Liste, zum Beispiel „Hanno“ für die Polizei in Hannover. Ein Hubschrauber nimmt es nur bis 25 km Entfernung. Ohne Eintrag stehen dort wie bisher Organisation und Ort. Die Autobahnpolizei nutzt ohne eigene Liste die der Polizei.</p>
      <div class="filters">
        <select v-model="group" class="input" aria-label="Bereich der Kennwörter"><option v-for="(label, org) in GROUPS" :key="org" :value="org">{{ label }} ({{ words[org]?.length ?? 0 }})</option></select>
        <button v-if="admin.can('CONTENT_TEXTS')" type="button" class="btn" @click="changeWords([{ place: '', word: '' }, ...wordList])">Ort hinzufügen</button>
      </div>
      <div v-if="wordList.length" class="scroll">
        <table class="table">
          <thead><tr><th>Ort</th><th>Kennwort</th><th></th></tr></thead>
          <tbody>
            <tr v-for="(w, i) in wordList" :key="i">
              <td><input class="input" :disabled="!admin.can('CONTENT_TEXTS')" :value="w.place" maxlength="80" required :aria-label="`Ort ${i + 1}`" @input="setPlace(i, ($event.target as HTMLInputElement).value)" /></td>
              <td><input class="input" :disabled="!admin.can('CONTENT_TEXTS')" :value="w.word" maxlength="30" required :aria-label="`Kennwort für ${w.place || 'den neuen Ort'}`" @input="setWord(i, ($event.target as HTMLInputElement).value)" /></td>
              <td><button v-if="admin.can('CONTENT_TEXTS')" type="button" class="btn" :aria-label="`${w.place || 'Neuen Ort'} entfernen`" @click="changeWords(wordList.filter((_, k) => k !== i))">Entfernen</button></td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else class="muted">Für „{{ GROUPS[group] }}“ gibt es in diesem Land noch keine Kennwörter.</p>
    </section>

    <section class="box">
      <h2>Aufbau je Organisation</h2>
      <p class="muted">Platzhalter: <code>{ort}</code> Ort der Wache, <code>{wache}</code> Nummer der Wache an diesem Ort, <code>{kennung}</code> Kennung des Fahrzeugtyps, <code>{typ}</code> Kurzname, <code>{nr}</code> laufende Nummer, <code>{kennwort}</code> Kennwort nach Ort, <code>{folge}</code> Nummer erst ab dem zweiten Fahrzeug. <code>{nr:2}</code> füllt auf zwei Stellen auf. Beim THW steht <code>{ov}</code> für den Ortsverband samt Nummer: Damit ist jeder Funkrufname im ganzen Spiel einmalig, eine laufende Nummer braucht es dann nicht.</p>
      <label v-for="(label, org) in GROUPS" :key="org" class="field">{{ label }}
        <input class="input" :disabled="!admin.can('CONTENT_TEXTS')" :value="patterns[org]" maxlength="80" required @input="draft = { ...draft, [org]: ($event.target as HTMLInputElement).value }" />
        <small>Beispiel: {{ example(patterns[org] ?? '') }}</small>
      </label>
    </section>
    <SaveBar :changed="changed" :busy="busy" @discard="discard" />
  </form>
</template>

<style scoped>
.stack { display: grid; gap: 1rem; }
td small { display: block; }
.code { width: 9rem; }
</style>
