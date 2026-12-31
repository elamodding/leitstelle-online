<script setup lang="ts">
import { computed, onMounted, ref, toRaw } from 'vue'
import { formatNumber } from '@/lib/format'
import { giftText } from '@/lib/rewards'
import { adminApi } from '../api'
import SaveBar from '../components/SaveBar.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { formatStamp } from '../dates'
import { useAdmin } from '../store'
import type { MilestoneOverview, MilestonePlan, MilestoneStage } from '../types'
import { useUnsaved } from '../unsaved'
import GiftFields from './boosters/GiftFields.vue'

const admin = useAdmin()
const MAX_BOOSTERS = 10
const MAX_STAGES = 40
const TRACKS = [
  { key: 'online', kind: 'ONLINE', title: 'Spieler gleichzeitig online', unit: 'Spieler gleichzeitig' },
  { key: 'players', kind: 'PLAYERS', title: 'Registrierungen', unit: 'Registrierungen' },
] as const
const data = ref<MilestoneOverview>()
const plan = ref<MilestonePlan>()
const busy = ref(false)
const unsaved = computed(() => !!plan.value && JSON.stringify(plan.value) !== JSON.stringify(data.value?.plan))
useUnsaved(() => unsaved.value)

function show(result: MilestoneOverview | undefined) {
  if (!result) return
  data.value = result
  plan.value = JSON.parse(JSON.stringify(result.plan))
}
onMounted(async () => show(await admin.attempt(adminApi.milestones)))

async function send(text: string, action: () => Promise<MilestoneOverview>) {
  busy.value = true
  const result = await admin.attempt(action)
  busy.value = false
  if (!result) return
  show(result)
  admin.notify(text)
}
const reachedOf = (kind: string, count: number) => data.value?.reached.find((r) => r.kind === kind && r.count === count)
/** Ab dem höchsten erreichten zählen kleinere Stufen nicht mehr. */
const best = (kind: string) => Math.max(0, ...(data.value?.reached.filter((r) => r.kind === kind).map((r) => r.count) ?? []))
function state(kind: string, count: number) {
  const reached = reachedOf(kind, count)
  if (reached) return reached.skipped ? 'übersprungen' : `erreicht am ${formatStamp(reached.reachedAt)}, ${formatNumber(reached.claims)}-mal abgeholt`
  return count < best(kind) ? 'schon überschritten' : ''
}
const reward = (s: MilestoneStage) => [s.credits ? `${formatNumber(s.credits)} Credits` : '', ...s.boosters.map(giftText)].filter(Boolean).join(' · ')
/** Eine Stufe behält ihre Kennung, sonst rutschte beim Entfernen eine andere in das offene Formular. Geordnet wird beim Speichern. */
const keys = new WeakMap<object, number>()
let next = 0
function keyOf(stage: MilestoneStage) {
  const raw = toRaw(stage)
  if (!keys.has(raw)) keys.set(raw, next++)
  return keys.get(raw)
}
function add(stages: MilestoneStage[]) {
  const last = stages.reduce((a, s) => (s.count > a.count ? s : a), { count: 5, credits: 5000, boosters: [] } as MilestoneStage)
  stages.push({ count: last.count * 2, credits: last.credits * 2, boosters: last.boosters.map((b) => ({ ...b })) })
}
const empty = computed(() => !!plan.value && TRACKS.some((t) => plan.value![t.key].stages.some((s) => !s.credits && !s.boosters.length)))
</script>

<template>
  <section class="page">
    <div class="page-head"><PageTitle /></div>
    <p v-if="data && !data.enabled" role="alert">Meilensteine sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen.</p>
    <HelpNote>Erreicht das Spiel zum ersten Mal eine dieser Zahlen, können alle Spieler die Belohnung unter „Belohnungen“ → „Boni“ abholen, und der Bot bedankt sich in den Ankündigungen auf Discord. Jede Stufe gilt nur einmal. Sind mehrere auf einmal erreicht, zählt die höchste.</HelpNote>
    <p v-if="data"><b>{{ formatNumber(data.online) }}</b> gerade online · <b>{{ formatNumber(data.players) }}</b> registriert</p>
    <form v-if="plan" @submit.prevent="send('Meilensteine gespeichert', () => adminApi.saveMilestones(plan!))">
      <RightBox right="BOOSTERS_EDIT">
      <section class="box">
        <div class="fields">
          <label class="field">Belohnung abholbar, Tage <input v-model.number="plan.days" class="input" type="number" min="1" max="60" required /></label>
          <label class="full"><input v-model="plan.discord" type="checkbox" /> Auf Discord in den Ankündigungen bedanken</label>
        </div>
      </section>
      <section v-for="t in TRACKS" :key="t.key" class="box">
        <h2>{{ t.title }}</h2>
        <div class="fields">
          <label class="field headline">Überschrift <input v-model="plan[t.key].title" class="input" maxlength="50" required /></label>
          <label class="field full">Text <textarea v-model="plan[t.key].text" class="input" rows="2" maxlength="450" required /></label>
        </div>
        <p class="muted">{anzahl} steht für die erreichte Zahl. Auf Discord beginnt die Überschrift mit „Danke!“.</p>
        <details v-for="(stage, i) in plan[t.key].stages" :key="keyOf(stage)">
          <summary><b>{{ formatNumber(stage.count || 0) }} {{ t.unit }}</b> <span class="muted">{{ reward(stage) || 'noch keine Belohnung' }}</span> <span v-if="state(t.kind, stage.count)" class="tag" :class="{ 'tag-good': reachedOf(t.kind, stage.count)?.skipped === false }">{{ state(t.kind, stage.count) }}</span></summary>
          <div class="stage">
            <div class="fields">
              <label class="field">Ab so vielen <input v-model.number="stage.count" class="input" type="number" min="2" max="1000000" required /></label>
              <label class="field">Credits für jeden <input v-model.number="stage.credits" class="input" type="number" min="0" max="100000000" required /></label>
            </div>
            <fieldset v-for="(_, b) in stage.boosters" :key="b">
              <legend>Booster {{ b + 1 }}</legend>
              <GiftFields v-model="stage.boosters[b]!" />
              <button type="button" class="btn btn-small" @click="stage.boosters.splice(b, 1)">Booster {{ b + 1 }} entfernen</button>
            </fieldset>
            <div class="actions">
              <button type="button" class="btn btn-small" :disabled="stage.boosters.length >= MAX_BOOSTERS" @click="stage.boosters.push({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })">Booster hinzufügen</button>
              <button type="button" class="btn btn-small" @click="plan[t.key].stages.splice(i, 1)">Stufe entfernen</button>
            </div>
          </div>
        </details>
        <div class="actions"><button type="button" class="btn" :disabled="plan[t.key].stages.length >= MAX_STAGES" @click="add(plan[t.key].stages)">Stufe hinzufügen</button></div>
      </section>
      <SaveBar :changed="unsaved" :busy="busy" :problem="empty ? 'Eine Stufe hat noch keine Belohnung.' : ''" @discard="show(data)">
        <ConfirmButton title="Zurücksetzen" text="Stufen, Belohnungen und Texte des Spiels wiederherstellen? Erreichte Meilensteine bleiben erreicht." :disabled="busy" @confirm="send('Meilensteine zurückgesetzt', adminApi.resetMilestones)">Auf Vorgabe zurücksetzen</ConfirmButton>
      </SaveBar>
      </RightBox>
    </form>
  </section>
</template>

<style scoped>
form { display: grid; gap: 14px; }
details { border-top: 1px solid var(--line); }
summary { padding: 10px 0; cursor: pointer; }
summary b { display: inline-block; min-width: 190px; }
.headline .input { width: min(100%, 460px); }
.stage { padding: 4px 0 16px 18px; }
fieldset { margin: 10px 0; padding: 8px 12px 12px; border: 1px solid var(--line); }
</style>
