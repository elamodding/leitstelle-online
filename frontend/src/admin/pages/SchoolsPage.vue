<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { schoolKeys, taughtAt } from '@/lib/courses'
import { formatMoment, formatNumber } from '@/lib/format'
import { trainingName } from '@/lib/staff'
import type { GlobalPlan, GlobalSchool } from '@/lib/types'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import AdminMap from '../components/AdminMap.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { useAdmin } from '../store'
import type { GlobalSchoolDraft, Position } from '../types'
import { useUnsaved } from '../unsaved'

const admin = useAdmin()
const STEPS = [15, 20, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720, 1440]
const MAX_MINUTES = 720
const schools = ref<GlobalSchool[]>()
const busy = ref(false)
/** Nummer der offenen Schule, `new` für eine neue. */
const editing = ref<number | 'new'>()
const form = ref<Omit<GlobalSchoolDraft, 'lat' | 'lon'>>()
const point = ref<Position>()
const saved = ref('')
const unsaved = computed(() => !!form.value && JSON.stringify([form.value, point.value]) !== saved.value)
useUnsaved(() => unsaved.value)
/** Gilt für neue Lehrgänge und auf Knopfdruck für alle. */
const preset = ref({ seats: 20, price: 25_000, firstMinute: 0, everyMinutes: 120 })

const types = computed(() => (admin.choices?.buildingTypes ?? []).filter((t) => t.capacity.classrooms))
const trainings = computed(() => [...(admin.choices?.trainings ?? [])].filter((t) => t.active).sort((a, b) => a.name.localeCompare(b.name, 'de')))
/** Alles, was eine Schule dieser Art mit allen Erweiterungen lehrt. */
const fitting = computed(() => {
  const type = types.value.find((t) => t.key === form.value?.type)
  const keys = type ? schoolKeys(type, type.extensions.map((e) => e.key)) : []
  return taughtAt(trainings.value, keys).filter((t) => !form.value?.plans.some((p) => p.training === t.key))
})
const others = computed(() => (schools.value ?? []).filter((s) => s.id !== editing.value))
const valid = computed(() => !!form.value?.type && !!form.value.name.trim() && !!point.value && form.value.plans.every((p) => p.training))

async function load() {
  schools.value = (await admin.attempt(adminApi.globalSchools)) ?? schools.value
}
onMounted(load)

function edit(school?: GlobalSchool) {
  if (unsaved.value && !window.confirm('Ungespeicherte Änderungen verwerfen?')) return
  editing.value = school?.id ?? 'new'
  form.value = school
    ? { type: admin.buildingType.get(school.typeId)?.key ?? '', name: school.name, active: school.active, plans: school.plans.map((p) => ({ ...p })) }
    : { type: types.value[0]?.key ?? '', name: '', active: true, plans: [] }
  point.value = school && { lat: school.lat, lon: school.lon }
  saved.value = JSON.stringify([form.value, point.value])
}
function close() {
  editing.value = undefined
  form.value = undefined
}
const planFor = (key: string): GlobalPlan => ({
  training: key, ...preset.value, durationMinutes: Math.min(MAX_MINUTES, admin.choices?.trainings.find((t) => t.key === key)?.durationMinutes ?? 60),
})
const addAll = () => form.value?.plans.push(...fitting.value.map((t) => planFor(t.key)))
const addOne = () => form.value?.plans.push(planFor(fitting.value[0]?.key ?? trainings.value[0]?.key ?? ''))
const applyAll = () => form.value?.plans.forEach((p) => Object.assign(p, preset.value))

async function save() {
  if (!form.value || !point.value) return
  const id = editing.value === 'new' ? undefined : editing.value
  const draft = { ...form.value, ...point.value }
  busy.value = true
  const result = await admin.attempt(() => adminApi.saveGlobalSchool(id, draft))
  busy.value = false
  if (!result) return
  admin.notify(id === undefined ? 'Schule gebaut, die ersten Termine stehen' : 'Schule gespeichert')
  close()
  edit(result)
  void load()
}
async function demolish(school: GlobalSchool) {
  busy.value = true
  const done = await admin.run('Schule abgerissen', () => adminApi.deleteGlobalSchool(school.id))
  busy.value = false
  if (done && editing.value === school.id) close()
  void load()
}
const stepText = (m: number) => (m < 60 ? `${m} Minuten` : m === 60 ? '1 Stunde' : m === 1440 ? '1 Tag' : `${(m / 60).toLocaleString('de-DE')} Stunden`)
const clockOf = (m: number) => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`
function setClock(target: { firstMinute: number }, event: Event) {
  const [h, m] = (event.target as HTMLInputElement).value.split(':').map(Number)
  if (Number.isFinite(h) && Number.isFinite(m)) target.firstMinute = h! * 60 + m!
}
const now = Date.now()
const nextOf = (school: GlobalSchool) => school.courses.filter((c) => new Date(c.startsAt).getTime() > now)[0]
const learning = (school: GlobalSchool) => school.courses.reduce((sum, c) => sum + c.participants, 0)
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /><button v-if="admin.can('CONTENT_SCHOOLS')" class="btn btn-primary" :disabled="busy" @click="edit()">Schule bauen</button></div>
    <HelpNote>Diese Schulen gehören keinem Spieler, alle dürfen dort lernen. Ihre Lehrgänge beginnen von selbst nach deinem Zeitplan. Jeder Platz kostet den Preis, den du je Lehrgang festlegst. Termine ohne Teilnehmer fallen aus.</HelpNote>
    <EmptyNote v-if="schools && !schools.length && !form" icon="school" title="Noch keine Schule gebaut">Mit „Schule bauen“ wählst du Art und Bauplatz und legst fest, welche Lehrgänge dort laufen.</EmptyNote>
    <div v-if="schools?.length" class="scroll">
      <table class="table cards">
        <thead><tr><th>Schule</th><th>Art</th><th class="num">Lehrgänge</th><th>Nächster Beginn</th><th class="num">Teilnehmer</th><th /></tr></thead>
        <tbody>
          <tr v-for="s in schools" :key="s.id" :class="{ open: s.id === editing }">
            <td class="main">{{ s.name }}<small class="muted">{{ s.place }}</small></td>
            <td data-label="Art">{{ admin.buildingType.get(s.typeId)?.name }} <span v-if="!s.active" class="tag tag-bad">geschlossen</span></td>
            <td class="num" data-label="Lehrgänge">{{ s.plans.length }}</td>
            <td data-label="Nächster Beginn"><template v-if="nextOf(s)">{{ formatMoment(nextOf(s)!.startsAt, now) }}, {{ trainingName(nextOf(s)!.training, trainings) }}</template><template v-else>–</template></td>
            <td class="num" data-label="Teilnehmer">{{ formatNumber(learning(s)) }}</td>
            <td class="num buttons">
              <button class="btn btn-small" :disabled="busy" @click="edit(s)">{{ admin.can('CONTENT_SCHOOLS') ? 'Bearbeiten' : 'Ansehen' }}</button>
              <ConfirmButton v-if="admin.can('CONTENT_SCHOOLS')" small title="Schule abreißen" :text="`${s.name} endgültig abreißen? Das geht nur, wenn niemand mehr angemeldet ist.`" :disabled="busy" @confirm="demolish(s)">Abreißen</ConfirmButton>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <form v-if="form" class="edit" @submit.prevent="save">
      <RightBox right="CONTENT_SCHOOLS">
      <section class="box">
        <h2>{{ editing === 'new' ? 'Neue Schule' : form.name }}</h2>
        <div class="fields">
          <label class="field">Art
            <select v-model="form.type" class="input" required><option v-for="t in types" :key="t.key" :value="t.key">{{ t.name }}</option></select>
          </label>
          <label class="field">Name <input v-model="form.name" class="input" maxlength="60" required placeholder="Landesfeuerwehrschule" /></label>
          <label class="check full"><input v-model="form.active" type="checkbox" /> Geöffnet. Geschlossen nimmt sie niemanden mehr auf, laufende Lehrgänge enden normal</label>
        </div>
        <AdminMap :key="String(editing)" v-model="point" :start="point" :marks="others" />
      </section>
      <section class="box">
        <h2>Vorgabe für Lehrgänge</h2>
        <div class="fields">
          <label class="field">Plätze <input v-model.number="preset.seats" class="input" type="number" min="1" max="1000" /></label>
          <label class="field">Credits je Person <input v-model.number="preset.price" class="input" type="number" min="0" max="10000000" /></label>
          <label class="field">Erster Beginn am Tag <input :value="clockOf(preset.firstMinute)" class="input" type="time" @change="setClock(preset, $event)" /></label>
          <label class="field">Danach alle <select v-model.number="preset.everyMinutes" class="input"><option v-for="m in STEPS" :key="m" :value="m">{{ stepText(m) }}</option></select></label>
        </div>
        <div class="actions">
          <button type="button" class="btn" :disabled="!fitting.length" @click="addAll">{{ fitting.length ? `Alle passenden Lehrgänge hinzufügen (${fitting.length})` : 'Alle passenden Lehrgänge sind drin' }}</button>
          <button type="button" class="btn" @click="addOne">Einen Lehrgang hinzufügen</button>
          <button type="button" class="btn" :disabled="!form.plans.length" @click="applyAll">Vorgabe auf alle übernehmen</button>
        </div>
      </section>
      <section class="box">
        <h2>Zeitplan</h2>
        <p v-if="!form.plans.length" class="muted">Noch kein Lehrgang. Ohne Lehrgang kann hier niemand lernen.</p>
        <div v-for="(p, i) in form.plans" :key="i" class="plan">
          <label class="field name">Lehrgang <select v-model="p.training" class="input" required><option v-for="t in trainings" :key="t.key" :value="t.key">{{ t.name }}</option></select></label>
          <label class="field">Plätze <input v-model.number="p.seats" class="input" type="number" min="1" max="1000" required /></label>
          <label class="field">Credits je Person <input v-model.number="p.price" class="input" type="number" min="0" max="10000000" required /></label>
          <label class="field">Erster Beginn <input :value="clockOf(p.firstMinute)" class="input" type="time" required @change="setClock(p, $event)" /></label>
          <label class="field">Danach alle <select v-model.number="p.everyMinutes" class="input"><option v-for="m in STEPS" :key="m" :value="m">{{ stepText(m) }}</option></select></label>
          <label class="field">Dauer, Minuten <input v-model.number="p.durationMinutes" class="input" type="number" min="1" :max="MAX_MINUTES" required /></label>
          <button type="button" class="btn btn-small" :aria-label="`${trainingName(p.training, trainings)} entfernen`" @click="form.plans.splice(i, 1)">Entfernen</button>
        </div>
        <p class="muted">Jeder Tag beginnt mit dem ersten Beginn von vorn, davor startet nichts. Uhrzeiten gelten nach deutscher Zeit. Wer schon angemeldet ist, behält Termin und Preis.</p>
      </section>
      </RightBox>
      <div class="actions">
        <button v-if="admin.can('CONTENT_SCHOOLS')" class="btn btn-primary" :disabled="busy || !valid || !unsaved">{{ editing === 'new' ? 'Bauen' : 'Speichern' }}</button>
        <button type="button" class="btn" :disabled="busy" @click="close">{{ unsaved ? 'Verwerfen' : 'Schließen' }}</button>
        <span v-if="!point" class="muted">Klicke auf die Karte, um den Bauplatz zu wählen.</span>
      </div>
    </form>
  </section>
</template>

<style scoped>
.edit { display: grid; gap: 14px; }
small { display: block; }
tr.open { background: var(--surface-3); }
.buttons { white-space: nowrap; }
.buttons > * + * { margin-left: 6px; }
.plan { display: grid; grid-template-columns: minmax(180px, 2fr) repeat(5, minmax(90px, 1fr)) auto; gap: 8px; align-items: end; padding-top: 10px; border-top: 1px solid var(--line); }
@media (max-width: 1000px) {
  .plan { grid-template-columns: 1fr 1fr; }
  .plan .name { grid-column: 1 / -1; }
}
</style>
