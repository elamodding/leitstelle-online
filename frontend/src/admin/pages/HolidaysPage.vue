<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import HolidayFigure from '@/components/HolidayFigure.vue'
import ChristmasTrim from '@/components/ChristmasTrim.vue'
import HolidayTrim from '@/components/HolidayTrim.vue'
import OrgIcon from '@/components/OrgIcon.vue'
import { formatNumber } from '@/lib/format'
import { LOOKS, spanText, type Falling } from '@/lib/holidays'
import { METRIC_NAME } from '@/lib/quests'
import type { HolidayKey, QuestMetric } from '@/lib/types'
import { adminApi } from '../api'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { useAdmin } from '../store'
import type { HolidayOverview, HolidayPlan, HolidayRow } from '../types'
import { trackProblem } from '../quests'
import { useUnsaved } from '../unsaved'
import TrackFields from './quests/TrackFields.vue'

const admin = useAdmin()
const MAX_QUESTS = 50
const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember']
const FALLING: Record<Falling, string> = { snow: 'Schneeflocken', fireworks: 'Feuerwerk', hearts: 'Herzen', petals: 'Blütenblätter', confetti: 'Konfetti', leaves: 'Herbstlaub' }
const metrics = (Object.keys(METRIC_NAME) as QuestMetric[]).filter((m) => m !== 'DAILIES' && m !== 'WEEKLIES')
const data = ref<HolidayOverview>()
const plans = reactive<Partial<Record<HolidayKey, HolidayPlan>>>({})
const busy = ref(false)
const copy = (plan: HolidayPlan): HolidayPlan => JSON.parse(JSON.stringify(plan))
const isChanged = (row: HolidayRow) => JSON.stringify(plans[row.key]) !== JSON.stringify(row.plan)
const unsaved = computed(() => !!data.value?.holidays.some(isChanged))
useUnsaved(() => unsaved.value)

/** Nur den gespeicherten Feiertag übernehmen, offene Änderungen an anderen bleiben stehen. */
function show(result: HolidayOverview | undefined, only?: HolidayKey) {
  if (!result) return
  data.value = result
  for (const row of result.holidays) if (!only || row.key === only) plans[row.key] = copy(row.plan)
}
onMounted(async () => show(await admin.attempt(adminApi.holidays)))

async function send(row: HolidayRow, text: string, action: () => Promise<HolidayOverview>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  show(result, row.key)
  admin.notify(text)
}
function setDay(plan: HolidayPlan, key: 'from' | 'to', month: number, day: number) {
  plan[key] = month * 100 + Math.max(0, Math.min(31, Math.trunc(day) || 0))
}
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <p v-if="data && !data.questsEnabled" role="alert">Missionen sind zurzeit abgeschaltet. Damit gibt es auch an Feiertagen keine Missionen und keine Figuren, nur die Gestaltung.</p>
    <HelpNote>Jeder Feiertag beginnt und endet von selbst um Mitternacht, jedes Jahr wieder. Überschneiden sich zwei, gilt der weiter oben. Der Winter steht deshalb ganz unten. Zeitraum und Gestaltung ändern sich sofort, Missionen, die ein Spieler schon hat, bleiben.</HelpNote>
    <details v-for="row in data?.holidays" :key="row.key" class="box">
      <summary>
        <HolidayFigure :holiday="row.key" :size="34" />
        <span class="title"><b>{{ row.name }}</b> <span class="muted">{{ spanText(row.start, row.end) }}</span></span>
        <span v-if="data?.active === row.key" class="state on">Läuft gerade</span>
        <span v-else-if="!row.plan.enabled" class="state">Aus</span>
      </summary>
      <form v-if="plans[row.key]" @submit.prevent="send(row, `${row.name} gespeichert`, () => adminApi.saveHoliday(row.key, plans[row.key]!))">
        <RightBox right="BOOSTERS_EDIT">
        <div v-if="plans[row.key]!.decoration" class="preview"><ChristmasTrim v-if="row.key === 'CHRISTMAS'" /><HolidayTrim v-else :holiday="row.key" /></div>
        <p v-if="row.stats" class="muted">Zurzeit: {{ formatNumber(row.stats.players) }} Spieler, {{ formatNumber(row.stats.done) }} von {{ formatNumber(row.stats.quests) }} Missionen geschafft, {{ formatNumber(row.stats.claimed) }} abgeholt</p>
        <div class="fields">
          <label class="full"><input v-model="plans[row.key]!.enabled" type="checkbox" /> Eingeschaltet</label>
          <template v-if="row.movable">
            <label class="field">Erster Tag, Tage ab Ostersonntag <input v-model.number="plans[row.key]!.from" class="input" type="number" min="-80" max="80" required /></label>
            <label class="field">Letzter Tag, Tage ab Ostersonntag <input v-model.number="plans[row.key]!.to" class="input" type="number" min="-80" max="80" required /></label>
            <p class="muted full">0 ist der Ostersonntag, -52 der Donnerstag vor Rosenmontag. Das Datum wird jedes Jahr neu berechnet.</p>
          </template>
          <template v-else>
            <fieldset v-for="end in (['from', 'to'] as const)" :key="end">
              <legend>{{ end === 'from' ? 'Erster Tag' : 'Letzter Tag' }}</legend>
              <input class="input day" type="number" min="1" max="31" required :value="plans[row.key]![end] % 100" aria-label="Tag" @input="setDay(plans[row.key]!, end, Math.floor(plans[row.key]![end] / 100), Number(($event.target as HTMLInputElement).value))" />
              <select class="input" :value="Math.floor(plans[row.key]![end] / 100)" aria-label="Monat" @change="setDay(plans[row.key]!, end, Number(($event.target as HTMLSelectElement).value), plans[row.key]![end] % 100)">
                <option v-for="(name, i) in MONTHS" :key="name" :value="i + 1">{{ name }}</option>
              </select>
            </fieldset>
          </template>
          <label class="full"><input v-model="plans[row.key]!.decoration" type="checkbox" /> Deko oben im Spiel</label>
          <label class="full"><input v-model="plans[row.key]!.falling" type="checkbox" /> {{ FALLING[LOOKS[row.key].falling] }} über der Seite</label>
          <label class="field">Sekunden zwischen zwei Figuren, 0 für keine <input v-model.number="plans[row.key]!.catchSeconds" class="input" type="number" min="0" max="3600" required /></label>
          <p class="muted full">Figur zum Anklicken: {{ LOOKS[row.key].figure[1] }}. Sie kommen nur, solange ein Spieler eine Mission dazu offen hat.</p>
        </div>
        <fieldset class="missions">
          <legend>Feiertagseinsätze</legend>
          <label class="field">Anteil an allen neuen Einsätzen in Prozent, 0 für keine <input v-model.number="plans[row.key]!.missionPercent" class="input" type="number" min="0" max="100" required /></label>
          <p class="muted">{{ row.missions.length ? `Zurzeit gibt es ${formatNumber(row.missions.length)} Einsätze für diesen Feiertag. Jeder Spieler bekommt nur, was sein Fuhrpark schafft.` : 'Für diesen Feiertag gibt es noch keine Einsätze.' }} Eigene legst du unter „Inhalte“ → „Einsätze“ an: Trage dort bei „Saison“ genau „{{ row.name }}“ ein.</p>
          <details v-if="row.missions.length"><summary>Einsätze ansehen</summary><ul><li v-for="m in row.missions" :key="m.key"><OrgIcon :org="m.org" :size="20" /> {{ m.keyword }}</li></ul></details>
        </fieldset>
        <TrackFields v-model="plans[row.key]!.quests" :metrics="metrics" :min="0" :max="MAX_QUESTS" :holiday="row.key" />
        <p class="muted">Jeder Spieler bekommt die ersten dieser Missionen, die er schaffen kann. Eine Mission für den Rettungsdienst braucht zum Beispiel ein eigenes Rettungsfahrzeug.</p>
        <div class="actions">
          <button class="btn btn-primary" :disabled="busy || !isChanged(row) || !!trackProblem(plans[row.key]!.quests, row.key)">Speichern</button>
          <button type="button" class="btn" :disabled="!isChanged(row)" @click="plans[row.key] = copy(row.plan)">Änderungen verwerfen</button>
          <ConfirmButton title="Zurücksetzen" :text="`${row.name} mit Zeitraum, Gestaltung und Missionen auf die Vorgabe des Spiels zurücksetzen?`" :disabled="busy || !row.changed" @confirm="send(row, `${row.name} zurückgesetzt`, () => adminApi.resetHoliday(row.key))">Auf Vorgabe zurücksetzen</ConfirmButton>
          <span v-if="trackProblem(plans[row.key]!.quests, row.key)" class="muted" role="status">{{ trackProblem(plans[row.key]!.quests, row.key) }}</span>
        </div>
        </RightBox>
      </form>
    </details>
  </section>
</template>

<style scoped>
summary { display: flex; align-items: center; gap: 12px; cursor: pointer; }
summary svg { flex: none; }
.title { flex: 1; }
.title b { font: 600 18px var(--font-head); }
.state { padding: 2px 9px; border: 1px solid var(--border); border-radius: var(--radius); color: var(--text-muted); font-size: 13px; }
.on { border-color: #69db7c; color: #69db7c; }
form { display: grid; gap: 14px; margin-top: 14px; }
.preview { position: relative; height: 4px; margin-bottom: 34px; background: #0b0b0b; border-bottom: 2px solid var(--brand-red); }
.preview :deep(.road) { display: none; }
fieldset { display: flex; gap: 6px; margin: 0; padding: 0; border: 0; }
legend { padding: 0 0 4px; color: var(--text-muted); font-size: 13px; }
.day { width: 74px; }
.missions { display: grid; gap: 8px; }
.missions legend { color: var(--text); font: 600 17px var(--font-head); }
.missions p { margin: 0; }
.missions ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 6px 14px; margin: 10px 0 0; padding: 0; list-style: none; }
.missions li { display: flex; align-items: center; gap: 8px; }
</style>
